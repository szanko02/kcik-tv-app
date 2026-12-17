package dev.xacnio.kciktv.shared.ui.tv

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Pure-Kotlin policy for Android TV QR pairing deep-link parsing, WebView login origin validation,
 * and Kick login API error message extraction.
 */
object TvLoginPolicy {

    data class TvLinkPayload(
        val uuid: String,
        val code: String
    )

    const val TV_KPSDK_READY_TIMEOUT_MS: Long = 15_000L
    const val TV_KPSDK_SETTLE_DELAY_MS: Long = 400L
    const val TV_LOGIN_ATTEMPT_TIMEOUT_MS: Long = 25_000L

    enum class EmailLoginPreflightDecision {
        READY,
        PAGE_NOT_READY,
        KPSDK_NOT_READY
    }

    enum class EmailLoginFailureKind {
        RATE_LIMITED_429,
        SECURITY_WARMUP_TIMEOUT,
        PAGE_NOT_READY,
        REQUEST_TIMEOUT,
        SERVER_OR_CREDENTIALS
    }

    private val SUPPORTED_WEB_HOSTS = setOf("kick.com", "www.kick.com", "m.kick.com")

    /**
     * Extracts `uuid` and `code` from either `http(s)://kick.com/tv/login?uuid=...&code=...`
     * (including `www.`/`m.` Kick hosts) or custom scheme `kciktv://tv-login?uuid=...&code=...`.
     * Returns `null` if the URI is malformed, from an untrusted host/path, or missing `uuid`/`code`.
     */
    fun parseTvLinkUri(uri: String?): TvLinkPayload? {
        val trimmed = uri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.contains('\\')) return null

        val parsed = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }

        if (parsed.rawUserInfo != null) return null
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return null
        val path = (parsed.path ?: "").trimEnd('/')

        val isAllowedRoute = when (scheme) {
            "https" -> {
                val portOk = parsed.port == -1 || parsed.port == 443
                portOk && host in SUPPORTED_WEB_HOSTS && path.equals("/tv/login", ignoreCase = true)
            }
            "http" -> {
                val portOk = parsed.port == -1 || parsed.port == 80
                portOk && host in SUPPORTED_WEB_HOSTS && path.equals("/tv/login", ignoreCase = true)
            }
            "kciktv" -> {
                val isTvLoginHost = host.equals("tv-login", ignoreCase = true) && path.isEmpty()
                val isTvSlashLogin = host.equals("tv", ignoreCase = true) && path.equals("/login", ignoreCase = true)
                isTvLoginHost || isTvSlashLogin
            }
            else -> false
        }
        if (!isAllowedRoute) return null

        val queryParams = parseQueryParams(parsed.rawQuery)
        val uuid = queryParams["uuid"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val code = queryParams["code"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return TvLinkPayload(uuid = uuid, code = code)
    }

    /**
     * Validates that a WebView URL belongs strictly to the `https://kick.com` origin
     * (HTTPS scheme, exact `kick.com` host, no userinfo, default/443 port).
     */
    fun isValidWebViewLoginOrigin(url: String?): Boolean {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (trimmed.contains('\\')) return false

        val parsed = try {
            URI(trimmed)
        } catch (_: Exception) {
            return false
        }

        if (parsed.rawUserInfo != null) return false
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return false
        val portOk = parsed.port == -1 || parsed.port == 443

        return scheme == "https" && host == "kick.com" && portOk
    }

    /**
     * Resolves the `Sec-Ch-Ua-Mobile` Client Hint (`"?1"` vs `"?0"`) to match whether the
     * WebView User-Agent advertises a mobile browser.
     */
    fun resolveSecChUaMobile(userAgent: String?): String =
        if (userAgent?.contains("Mobile", ignoreCase = true) == true) "?1" else "?0"

    /**
     * Case-insensitive HTTP header lookup returning the first non-blank trimmed value.
     */
    fun findHeaderIgnoreCase(headers: Map<String, String>?, name: String): String? {
        if (headers.isNullOrEmpty() || name.isBlank()) return null
        for ((key, value) in headers) {
            if (key.equals(name, ignoreCase = true)) {
                val trimmed = value.trim()
                if (trimmed.isNotEmpty()) return trimmed
            }
        }
        return null
    }

    /**
     * Kasada's `/fp` challenge endpoint normally responds with HTTP 429 during proof-of-work
     * initialization; ignore those subresource responses in WebView HTTP error hooks.
     */
    fun isIgnorableKpsdkHttpError(statusCode: Int, url: String?): Boolean {
        if (statusCode != 429 || url.isNullOrBlank()) return false
        return url.contains("/fp?", ignoreCase = true) ||
            url.contains("kpsdk", ignoreCase = true)
    }

    /**
     * Enforces origin, main-frame health, and KPSDK readiness before posting TV email credentials.
     */
    fun evaluateEmailLoginPreflight(
        currentUrl: String?,
        isKpsdkReady: Boolean,
        mainFrameLoadError: Boolean
    ): EmailLoginPreflightDecision {
        if (mainFrameLoadError || !isValidWebViewLoginOrigin(currentUrl)) {
            return EmailLoginPreflightDecision.PAGE_NOT_READY
        }
        if (!isKpsdkReady) {
            return EmailLoginPreflightDecision.KPSDK_NOT_READY
        }
        return EmailLoginPreflightDecision.READY
    }

    /**
     * Uses Chromium's direct WebView transport as primary on API < 26 when not behind SCOPE_ALL
     * proxy (matching mobile login's Conscrypt TLS 1.2 workaround).
     */
    fun shouldUseDirectWebViewLoginPrimary(sdkInt: Int, isScopeAllProxy: Boolean): Boolean =
        !isScopeAllProxy && sdkInt < 26

    /**
     * Decides whether a failed intercepted login attempt should retry once directly inside WebView.
     */
    fun shouldFallbackToDirectWebViewLogin(
        httpCode: Int?,
        hasKpsdkTokenHeader: Boolean,
        isScopeAllProxy: Boolean,
        alreadyUsedDirectTransport: Boolean
    ): Boolean =
        !isScopeAllProxy &&
            !alreadyUsedDirectTransport &&
            (!hasKpsdkTokenHeader || httpCode == 429)

    /**
     * Classifies a non-2xx TV email login HTTP status code into a user-facing failure kind.
     */
    fun classifyEmailLoginHttpFailure(httpCode: Int): EmailLoginFailureKind = when {
        httpCode == 429 -> EmailLoginFailureKind.RATE_LIMITED_429
        httpCode <= 0 -> EmailLoginFailureKind.PAGE_NOT_READY
        else -> EmailLoginFailureKind.SERVER_OR_CREDENTIALS
    }

    /**
     * Extracts a human-readable login error message from Kick API JSON responses,
     * supporting `message`, `error`, and `errors` (map/array/string), with an HTTP-code fallback.
     */
    fun extractLoginErrorMessage(httpCode: Int, responseBody: String?): String {
        val fallback = "Login failed ($httpCode)"
        val trimmed = responseBody?.trim()?.takeIf { it.isNotEmpty() } ?: return fallback

        return try {
            val root = JsonParser.parseString(trimmed)
            if (!root.isJsonObject) return fallback
            val obj = root.asJsonObject

            extractString(obj.get("message"))?.let { return it }

            val errorEl = obj.get("error")
            extractString(errorEl)?.let { return it }
            if (errorEl != null && errorEl.isJsonObject) {
                extractString(errorEl.asJsonObject.get("message"))?.let { return it }
            }

            extractFromErrorsElement(obj.get("errors"))?.let { return it }

            fallback
        } catch (_: Exception) {
            fallback
        }
    }

    private fun extractFromErrorsElement(errorsEl: JsonElement?): String? {
        if (errorsEl == null || errorsEl.isJsonNull) return null
        if (errorsEl.isJsonPrimitive) return extractString(errorsEl)
        if (errorsEl.isJsonArray) {
            for (item in errorsEl.asJsonArray) {
                extractString(item)?.let { return it }
            }
            return null
        }
        if (errorsEl.isJsonObject) {
            for ((_, value) in errorsEl.asJsonObject.entrySet()) {
                extractFromErrorsElement(value)?.let { return it }
            }
        }
        return null
    }

    private fun extractString(element: JsonElement?): String? {
        if (element == null || !element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        if (!primitive.isString) return null
        return primitive.asString.trim().takeIf { it.isNotEmpty() }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIndex = pair.indexOf('=')
            val rawKey = if (eqIndex >= 0) pair.substring(0, eqIndex) else pair
            val rawValue = if (eqIndex >= 0) pair.substring(eqIndex + 1) else ""
            val key = decodeQueryComponent(rawKey) ?: continue
            val value = decodeQueryComponent(rawValue) ?: continue
            if (key.isNotEmpty() && !result.containsKey(key)) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodeQueryComponent(raw: String): String? = try {
        URLDecoder.decode(raw, "UTF-8")
    } catch (_: Exception) {
        null
    }
}

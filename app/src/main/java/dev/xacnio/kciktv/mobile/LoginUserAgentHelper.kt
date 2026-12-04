package dev.xacnio.kciktv.mobile

data class LoginBrowserProfile(
    val userAgent: String,
    val chromeMajorVersion: Int,
    val secChUa: String,
)

/**
 * Pure JVM helper that derives a standard mobile Chrome User-Agent and matching
 * Sec-Ch-Ua header from the device's actual WebView default User-Agent.
 *
 * Stripping only the WebView markers (`; wv` and `Version/4.0 `) keeps the reported
 * Android/Chromium versions consistent with the real Chromium engine running on the
 * device (avoiding anti-bot 429 mismatches on Android 7 / older WebView builds).
 */
object LoginUserAgentHelper {

    const val FALLBACK_CHROME_MAJOR = 132
    const val FALLBACK_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.6834.163 Mobile Safari/537.36"

    private val WV_TOKEN_REGEX = Regex(";\\s*wv\\s*(?=[;)])", RegexOption.IGNORE_CASE)
    private val VERSION_4_0_REGEX = Regex("\\bVersion/4\\.0\\b\\s*", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
    private val CHROME_MAJOR_REGEX = Regex("\\b(?:Chrome|CriOS)/(\\d+)(?:\\.\\d+)*", RegexOption.IGNORE_CASE)

    fun sanitizeUserAgent(rawUserAgent: String?): String {
        val trimmed = rawUserAgent?.trim().orEmpty()
        if (trimmed.isEmpty()) return FALLBACK_USER_AGENT

        val sanitized = trimmed
            .replace(WV_TOKEN_REGEX, "")
            .replace(VERSION_4_0_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        return sanitized.ifEmpty { FALLBACK_USER_AGENT }
    }

    fun extractChromeMajorVersion(userAgent: String?): Int {
        if (userAgent.isNullOrBlank()) return FALLBACK_CHROME_MAJOR
        val match = CHROME_MAJOR_REGEX.find(userAgent) ?: return FALLBACK_CHROME_MAJOR
        val major = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return FALLBACK_CHROME_MAJOR
        return if (major > 0) major else FALLBACK_CHROME_MAJOR
    }

    fun buildSecChUa(chromeMajorVersion: Int): String {
        val major = if (chromeMajorVersion > 0) chromeMajorVersion else FALLBACK_CHROME_MAJOR
        return "\"Chromium\";v=\"$major\", \"Google Chrome\";v=\"$major\", \"Not_A Brand\";v=\"24\""
    }

    fun buildProfile(rawUserAgent: String?): LoginBrowserProfile {
        val sanitizedUa = sanitizeUserAgent(rawUserAgent)
        val major = extractChromeMajorVersion(sanitizedUa)
        val secChUa = buildSecChUa(major)
        return LoginBrowserProfile(
            userAgent = sanitizedUa,
            chromeMajorVersion = major,
            secChUa = secChUa,
        )
    }
}

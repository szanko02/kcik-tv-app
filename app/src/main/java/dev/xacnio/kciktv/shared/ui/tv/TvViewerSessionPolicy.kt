package dev.xacnio.kciktv.shared.ui.tv

import com.google.gson.JsonParser
import kotlin.random.Random

/**
 * Pure-Kotlin policy for Android TV viewer watch-time WebSocket session gating,
 * token response parsing, numeric channel ID resolution, and WebView fallback eligibility.
 */
object TvViewerSessionPolicy {

    const val VIEWER_TOKEN_URL = "https://websockets.kick.com/viewer/v1/token"
    const val VIEWER_CLIENT_TOKEN =
        "e1393935a959b4020a4491574f6490129f678acdaa92760471263db43487f823"
    const val ORIGIN_HEADER = "https://kick.com"
    const val REFERER_HEADER = "https://kick.com/"

    private const val REQUEST_ID_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val REQUEST_ID_RANDOM_LENGTH = 6

    sealed class SessionAction {
        data class Connect(
            val channelId: Long,
            val livestreamId: Long,
            val authToken: String?
        ) : SessionAction()

        data object Disconnect : SessionAction()
    }

    /**
     * Resolves whether the TV viewer watch-time WebSocket should be connected or disconnected
     * for the current player and lifecycle state.
     */
    fun resolveSessionAction(
        isActivityStarted: Boolean,
        isPipMode: Boolean,
        isBackgroundAudioEnabled: Boolean,
        isVodPlaybackActive: Boolean,
        isMatureWarningVisible: Boolean,
        isChannelLive: Boolean,
        channelId: Long?,
        livestreamId: Long?,
        authToken: String?
    ): SessionAction {
        val hasActivePlaybackSurface = isActivityStarted || isPipMode || isBackgroundAudioEnabled
        if (!hasActivePlaybackSurface) return SessionAction.Disconnect
        if (isVodPlaybackActive) return SessionAction.Disconnect
        if (isMatureWarningVisible) return SessionAction.Disconnect
        if (!isChannelLive) return SessionAction.Disconnect

        val validChannelId = channelId?.takeIf { it > 0L } ?: return SessionAction.Disconnect
        val validLivestreamId = livestreamId?.takeIf { it > 0L } ?: return SessionAction.Disconnect
        val normalizedAuthToken = authToken?.trim()?.takeIf { it.isNotEmpty() }

        return SessionAction.Connect(
            channelId = validChannelId,
            livestreamId = validLivestreamId,
            authToken = normalizedAuthToken
        )
    }

    /**
     * Parses a Kick viewer token response supporting both `{"data":{"token":"..."}}`
     * and top-level `{"token":"..."}` formats.
     */
    fun parseViewerTokenResponse(body: String?): String? {
        val trimmed = body?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            val root = JsonParser.parseString(trimmed)
            if (!root.isJsonObject) return null
            val obj = root.asJsonObject

            val dataEl = obj.get("data")
            val nestedToken = if (dataEl != null && dataEl.isJsonObject) {
                extractNonBlankString(dataEl.asJsonObject.get("token"))
            } else {
                null
            }
            nestedToken ?: extractNonBlankString(obj.get("token"))
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Resolves a positive numeric channel ID, preferring [chatInfoChannelId] over
     * string-based [channelItemId] (which may be a slug in Followed lists).
     */
    fun resolveNumericChannelId(chatInfoChannelId: Long?, channelItemId: String?): Long? {
        chatInfoChannelId?.takeIf { it > 0L }?.let { return it }
        return channelItemId?.trim()?.toLongOrNull()?.takeIf { it > 0L }
    }

    /**
     * Returns true when a direct OkHttp viewer token request fails with an anti-bot/rate-limit
     * status (403/429) while the user is logged in and WebView cookie/KPSDK fallback is viable.
     */
    fun shouldUseWebViewTokenFallback(httpStatusCode: Int?, isLoggedIn: Boolean): Boolean =
        isLoggedIn && (httpStatusCode == 403 || httpStatusCode == 429)

    /**
     * Generates a Kick viewer token `x-request-id` header value in `<ms>.<rand6>` format.
     */
    fun generateRequestId(
        nowMs: Long = System.currentTimeMillis(),
        random: Random = Random.Default
    ): String {
        val suffix = buildString(REQUEST_ID_RANDOM_LENGTH) {
            repeat(REQUEST_ID_RANDOM_LENGTH) {
                append(REQUEST_ID_CHARS[random.nextInt(REQUEST_ID_CHARS.length)])
            }
        }
        return "$nowMs.$suffix"
    }

    private fun extractNonBlankString(element: com.google.gson.JsonElement?): String? {
        if (element == null || !element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        if (!primitive.isString) return null
        return primitive.asString.trim().takeIf { it.isNotEmpty() }
    }
}

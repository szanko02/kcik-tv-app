package dev.xacnio.kciktv.shared.util

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

sealed class KickDeepLink {
    enum class ChannelTab { LIVE_OR_PROFILE, HOME, ABOUT, VIDEOS, CLIPS }

    data object Home : KickDeepLink()
    data object Following : KickDeepLink()
    data class Browse(val initialTab: Int = 0) : KickDeepLink()
    data class Category(val slug: String) : KickDeepLink()
    data class Search(val query: String) : KickDeepLink()
    data class Clip(val clipId: String, val channelSlug: String? = null) : KickDeepLink()
    data class Video(val videoId: String, val channelSlug: String? = null, val startTimeMs: Long = 0L) : KickDeepLink()
    data class Channel(val slug: String, val tab: ChannelTab = ChannelTab.LIVE_OR_PROFILE) : KickDeepLink()
    data class WebFallback(val url: String) : KickDeepLink()
}

object KickDeepLinkParser {
    const val EXTRA_DEEP_LINK_URL = "extra_deep_link_url"

    private const val CUSTOM_SCHEME = "kciktv"

    private val SUPPORTED_HOSTS = setOf(
        "kick.com",
        "www.kick.com",
        "m.kick.com",
        "player.kick.com"
    )

    private val CHANNEL_SLUG_REGEX = Regex("^[a-zA-Z0-9_-]{2,40}$")
    private val PLAIN_SECONDS_REGEX = Regex("^\\d+$")
    private val HMS_REGEX = Regex("^(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?$")
    private val KICK_URL_CANDIDATE_REGEX = Regex(
        "(?:https?://)?(?:(?:www|m)\\.)?kick\\.com/\\S+",
        RegexOption.IGNORE_CASE
    )

    private val RESERVED_FIRST_SEGMENTS = setOf(
        "login",
        "register",
        "signup",
        "sign-up",
        "auth",
        "oauth",
        "settings",
        "dashboard",
        "creator-dashboard",
        "transactions",
        "subscriptions",
        "wallet",
        "terms-of-service",
        "privacy-policy",
        "community-guidelines",
        "dmca-policy",
        "help",
        "support",
        "blog",
        "press",
        "careers",
        "api",
        "cdn-cgi",
        "embed",
        "inventory",
        "notifications",
        "messages",
        "account",
        "profile",
        "leaderboard",
        "partner",
        "affiliate",
        "download",
        "app",
        "status",
        "security",
        "cookies",
        "legal",
        "about",
        "contact",
        "faq"
    )

    fun parse(rawUrl: String?): KickDeepLink? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.equals("$CUSTOM_SCHEME://", ignoreCase = true) ||
            trimmed.equals("$CUSTOM_SCHEME:///", ignoreCase = true)
        ) {
            return KickDeepLink.Home
        }
        val uri = parseUri(trimmed) ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null

        val isCustomScheme = scheme == CUSTOM_SCHEME
        if (!isCustomScheme && scheme != "http" && scheme != "https") {
            return null
        }

        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')
        if (!isCustomScheme && (host == null || host !in SUPPORTED_HOSTS)) {
            return null
        }

        val queryParams = parseQueryParams(uri.rawQuery)
        val rawSegments = extractSegments(uri, isCustomScheme)
        val segments = if (isCustomScheme) {
            if (rawSegments.isEmpty()) {
                return KickDeepLink.Home
            }
            if (rawSegments.size == 1 && rawSegments[0].equals("home", ignoreCase = true)) {
                return KickDeepLink.Home
            }
            if (rawSegments[0].equals("channel", ignoreCase = true)) {
                if (rawSegments.size == 1) {
                    return null
                }
                rawSegments.drop(1)
            } else {
                rawSegments
            }
        } else {
            rawSegments
        }

        if (segments.isEmpty()) {
            val clipId = sanitizeClipId(queryParams["clip"])
            if (clipId != null) {
                return KickDeepLink.Clip(clipId = clipId, channelSlug = null)
            }
            return KickDeepLink.Home
        }

        fun fallbackOrNull(): KickDeepLink? =
            if (isCustomScheme) null else KickDeepLink.WebFallback(trimmed)

        val lower = segments.map { it.lowercase(Locale.ROOT) }
        val first = lower[0]

        // player.kick.com/{slug}
        if (!isCustomScheme && host == "player.kick.com") {
            if (segments.size == 1) {
                val slug = segments[0]
                return if (isValidChannelSlug(slug)) {
                    KickDeepLink.Channel(slug, KickDeepLink.ChannelTab.LIVE_OR_PROFILE)
                } else {
                    fallbackOrNull()
                }
            }
        }

        when (first) {
            "following" -> {
                if (segments.size == 1 ||
                    (segments.size == 2 && lower[1] in setOf("live", "categories", "channels"))
                ) {
                    return KickDeepLink.Following
                }
                return fallbackOrNull()
            }

            "browse" -> {
                return when {
                    segments.size == 1 -> KickDeepLink.Browse(0)
                    segments.size == 2 && lower[1] == "live" -> KickDeepLink.Browse(0)
                    segments.size == 2 && lower[1] == "categories" -> KickDeepLink.Browse(1)
                    segments.size == 2 && lower[1] == "clips" -> KickDeepLink.Browse(2)
                    else -> fallbackOrNull()
                }
            }

            "drops" -> {
                return if (segments.size == 1) KickDeepLink.Browse(0) else fallbackOrNull()
            }

            "category" -> {
                if (segments.size == 2 && segments[1].isNotBlank()) {
                    return KickDeepLink.Category(segments[1])
                }
                return fallbackOrNull()
            }

            "categories" -> {
                return when {
                    segments.size == 1 -> KickDeepLink.Browse(1)
                    segments.size == 2 && segments[1].isNotBlank() -> KickDeepLink.Category(segments[1])
                    segments.size == 3 && segments[2].isNotBlank() -> KickDeepLink.Category(segments[2])
                    else -> fallbackOrNull()
                }
            }

            "search" -> {
                val pathQuery = if (segments.size >= 2) {
                    segments.drop(1).joinToString("/").trim()
                } else {
                    ""
                }
                val query = pathQuery.ifEmpty {
                    (queryParams["query"] ?: queryParams["q"])?.trim().orEmpty()
                }
                return if (query.isNotEmpty()) {
                    KickDeepLink.Search(query)
                } else {
                    KickDeepLink.Browse(0)
                }
            }

            "clip" -> {
                if (segments.size == 2) {
                    val clipId = sanitizeClipId(segments[1])
                    if (clipId != null) {
                        return KickDeepLink.Clip(clipId = clipId, channelSlug = null)
                    }
                }
                return fallbackOrNull()
            }

            "clips" -> {
                return when {
                    segments.size == 1 -> {
                        val clipId = sanitizeClipId(queryParams["clip"])
                        if (clipId != null) {
                            KickDeepLink.Clip(clipId = clipId, channelSlug = null)
                        } else {
                            KickDeepLink.Browse(2)
                        }
                    }
                    segments.size == 2 -> {
                        val clipId = sanitizeClipId(segments[1])
                        if (clipId != null) {
                            KickDeepLink.Clip(clipId = clipId, channelSlug = null)
                        } else {
                            fallbackOrNull()
                        }
                    }
                    else -> fallbackOrNull()
                }
            }

            "video", "videos" -> {
                if (segments.size == 2 && segments[1].isNotBlank()) {
                    val startTimeMs = parseTimestampMs(queryParams["t"])
                    return KickDeepLink.Video(
                        videoId = segments[1],
                        channelSlug = null,
                        startTimeMs = startTimeMs
                    )
                }
                return fallbackOrNull()
            }

            "popout" -> {
                if (segments.size == 3 && lower[2] == "chat" && isValidChannelSlug(segments[1])) {
                    return KickDeepLink.Channel(segments[1], KickDeepLink.ChannelTab.LIVE_OR_PROFILE)
                }
                return fallbackOrNull()
            }
        }

        if (first in RESERVED_FIRST_SEGMENTS) {
            return fallbackOrNull()
        }

        val channelSlug = segments[0]
        if (!isValidChannelSlug(channelSlug)) {
            return fallbackOrNull()
        }

        if (segments.size == 1) {
            val clipId = sanitizeClipId(queryParams["clip"])
            if (clipId != null) {
                return KickDeepLink.Clip(clipId = clipId, channelSlug = channelSlug)
            }
            return KickDeepLink.Channel(channelSlug, KickDeepLink.ChannelTab.LIVE_OR_PROFILE)
        }

        if (segments.size == 2) {
            return when (lower[1]) {
                "home" -> KickDeepLink.Channel(channelSlug, KickDeepLink.ChannelTab.HOME)
                "about" -> KickDeepLink.Channel(channelSlug, KickDeepLink.ChannelTab.ABOUT)
                "videos" -> KickDeepLink.Channel(channelSlug, KickDeepLink.ChannelTab.VIDEOS)
                "clip" -> {
                    val clipId = sanitizeClipId(queryParams["clip"])
                    if (clipId != null) {
                        KickDeepLink.Clip(clipId = clipId, channelSlug = channelSlug)
                    } else {
                        fallbackOrNull()
                    }
                }
                "clips" -> {
                    val clipId = sanitizeClipId(queryParams["clip"])
                    if (clipId != null) {
                        KickDeepLink.Clip(clipId = clipId, channelSlug = channelSlug)
                    } else {
                        KickDeepLink.Channel(channelSlug, KickDeepLink.ChannelTab.CLIPS)
                    }
                }
                "chatroom" -> KickDeepLink.Channel(channelSlug, KickDeepLink.ChannelTab.LIVE_OR_PROFILE)
                else -> fallbackOrNull()
            }
        }

        if (segments.size == 3) {
            when (lower[1]) {
                "clip", "clips" -> {
                    val clipId = sanitizeClipId(segments[2])
                    if (clipId != null) {
                        return KickDeepLink.Clip(clipId = clipId, channelSlug = channelSlug)
                    }
                }
                "videos" -> {
                    if (segments[2].isNotBlank()) {
                        val startTimeMs = parseTimestampMs(queryParams["t"])
                        return KickDeepLink.Video(
                            videoId = segments[2],
                            channelSlug = channelSlug,
                            startTimeMs = startTimeMs
                        )
                    }
                }
            }
        }

        return fallbackOrNull()
    }

    fun parseTimestampMs(raw: String?): Long {
        val value = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return 0L

        if (PLAIN_SECONDS_REGEX.matches(value)) {
            val seconds = value.toLongOrNull() ?: return 0L
            return safeSecondsToMs(seconds)
        }

        if (value.contains(':')) {
            val parts = value.split(':')
            if (parts.size == 2) {
                val minutes = parts[0].toLongOrNull() ?: return 0L
                val seconds = parts[1].toLongOrNull() ?: return 0L
                if (minutes < 0L || seconds !in 0L..59L) return 0L
                return safeSecondsToMs(minutes * 60L + seconds)
            }
            if (parts.size == 3) {
                val hours = parts[0].toLongOrNull() ?: return 0L
                val minutes = parts[1].toLongOrNull() ?: return 0L
                val seconds = parts[2].toLongOrNull() ?: return 0L
                if (hours < 0L || minutes !in 0L..59L || seconds !in 0L..59L) return 0L
                return safeSecondsToMs(hours * 3600L + minutes * 60L + seconds)
            }
            return 0L
        }

        val hmsMatch = HMS_REGEX.matchEntire(value)
        if (hmsMatch != null) {
            val hStr = hmsMatch.groupValues[1]
            val mStr = hmsMatch.groupValues[2]
            val sStr = hmsMatch.groupValues[3]
            if (hStr.isEmpty() && mStr.isEmpty() && sStr.isEmpty()) return 0L
            val hours = if (hStr.isEmpty()) 0L else hStr.toLongOrNull() ?: return 0L
            val minutes = if (mStr.isEmpty()) 0L else mStr.toLongOrNull() ?: return 0L
            val seconds = if (sStr.isEmpty()) 0L else sStr.toLongOrNull() ?: return 0L
            return safeSecondsToMs(hours * 3600L + minutes * 60L + seconds)
        }

        return 0L
    }

    private fun safeSecondsToMs(seconds: Long): Long {
        if (seconds <= 0L) return 0L
        return if (seconds > Long.MAX_VALUE / 1000L) Long.MAX_VALUE else seconds * 1000L
    }

    fun extractClipIdFromText(text: String?): String? {
        if (text.isNullOrBlank() || !text.contains("kick.com", ignoreCase = true)) {
            return null
        }
        for (match in KICK_URL_CANDIDATE_REGEX.findAll(text)) {
            val matchStart = match.range.first
            if (matchStart > 0) {
                val prev = text[matchStart - 1]
                if (prev.isLetterOrDigit() || prev == '.' || prev == '-' || prev == '_') {
                    continue
                }
            }
            val token = match.value
                .trim()
                .trimEnd('.', ',', '!', '?', ')', ']', '}', ';', ':', '"', '\'')
            val candidateUrl = if (token.startsWith("http://", ignoreCase = true) ||
                token.startsWith("https://", ignoreCase = true)
            ) {
                token
            } else {
                "https://$token"
            }
            val parsed = parse(candidateUrl)
            if (parsed is KickDeepLink.Clip) {
                return parsed.clipId
            }
        }
        return null
    }

    private fun sanitizeClipId(raw: String?): String? {
        return raw?.trim()
            ?.trimEnd('.', ',', '!', '?', ')', ']', '}', ';', ':')
            ?.takeIf { it.isNotEmpty() }
    }

    private fun isValidChannelSlug(slug: String): Boolean {
        return slug.lowercase(Locale.ROOT) !in RESERVED_FIRST_SEGMENTS &&
            CHANNEL_SLUG_REGEX.matches(slug)
    }

    private fun parseUri(raw: String): URI? {
        return runCatching { URI(raw) }.getOrNull()
            ?: runCatching { URI(raw.replace(" ", "%20")) }.getOrNull()
    }

    private fun extractSegments(uri: URI, isCustomScheme: Boolean): List<String> {
        val segments = ArrayList<String>()
        if (isCustomScheme) {
            val hostPart = uri.rawAuthority?.takeIf { it.isNotBlank() } ?: uri.host?.takeIf { it.isNotBlank() }
            if (hostPart != null) {
                segments.add(decodePathSegment(hostPart))
            }
        }
        val rawPath = uri.rawPath.orEmpty()
        if (rawPath.isNotEmpty()) {
            for (part in rawPath.split('/')) {
                if (part.isNotEmpty()) {
                    segments.add(decodePathSegment(part))
                }
            }
        }
        return segments
    }

    private fun decodePathSegment(segment: String): String {
        return runCatching {
            URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
        }.getOrElse { segment }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val rawValue = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val key = decodeQueryComponent(rawKey)
            val value = decodeQueryComponent(rawValue)
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodeQueryComponent(component: String): String {
        return runCatching {
            URLDecoder.decode(component, "UTF-8")
        }.getOrElse { component }
    }
}

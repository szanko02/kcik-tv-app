/**
 * File: TvVodChatPolicy.kt
 *
 * Description: Pure-Kotlin (API 23+ safe, Android-free) policy and parsing helpers for
 * Android TV VOD chat replay: ID resolution, start-time waterfall, HLS manifest parsing,
 * UTC ISO formatting, replay environment gating, and tick-mode decisions.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.tv

import dev.xacnio.kciktv.shared.util.IsoTimeUtils
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TvVodChatPolicy {

    /** Lean message cap for TV / low-RAM RecyclerView chat lists. */
    const val TV_CHAT_MESSAGE_LIMIT = 200

    /** Bounded 5-second page window retained in VodChatReplayBuffer on TV (16 * 5s = 80s). */
    const val TV_VOD_MAX_PAGES = 16

    /** Maximum wall-clock duration for each HLS manifest probe HTTP call. */
    const val HLS_PROBE_TIMEOUT_MS = 5_000L

    /** Hard byte cap when reading .m3u8 master/variant playlists to avoid OOM on huge manifests. */
    const val HLS_MAX_MANIFEST_BYTES = 262_144

    /** Inter-page delay when chaining 5s replay history fetches up to TARGET_BUFFER_MS. */
    const val VOD_CHAIN_DELAY_MS = 100L

    private const val PROGRAM_DATE_TIME_PREFIX = "#EXT-X-PROGRAM-DATE-TIME:"
    private const val STREAM_INF_PREFIX = "#EXT-X-STREAM-INF:"
    private const val EXTINF_PREFIX = "#EXTINF:"

    private val NAIVE_TIMESTAMP_REGEX = Regex(
        """^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2}:\d{2}(?:\.\d+)?)$"""
    )
    private val SPACE_WITH_OFFSET_REGEX = Regex(
        """^(\d{4}-\d{2}-\d{2}) (\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:?\d{2}))$"""
    )

    private val utcIsoFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = createUtcIsoFormat()
    }

    enum class PlayerStateKind {
        IDLE,
        READY,
        BUFFERING,
        PLAYING,
        ENDED
    }

    enum class TickMode {
        /** Do not advance buffer or fetch (e.g. pending initial resume seek or player IDLE). */
        SKIP,
        /** Drain already-buffered messages if needed, but do not issue network fetches. */
        DRAIN_ONLY,
        /** Drain buffered messages and fetch ahead while playback is playing or buffering. */
        DRAIN_AND_FETCH
    }

    /**
     * Resolves the numeric Kick `channelId` required by `/api/v1/chat/{channelId}/history`.
     *
     * Priority:
     * 1. [videoChannelId] (`ListChannelVideo.channelId`, owned directly by the VOD)
     * 2. [nestedChannelId] (`ListChannelVideo.channel?.id`)
     * 3. [chatInfoChannelId] (authoritative numeric `channelId` from `getChatInfo(slug)`)
     * 4. [channelItemId] (`ChannelItem.id` parsed as positive Long; may be a slug in Followed lists)
     */
    fun resolveChannelId(
        videoChannelId: Long?,
        nestedChannelId: Long?,
        channelItemId: String?,
        chatInfoChannelId: Long?
    ): Long? {
        videoChannelId?.takeIf { it > 0L }?.let { return it }
        nestedChannelId?.takeIf { it > 0L }?.let { return it }
        chatInfoChannelId?.takeIf { it > 0L }?.let { return it }
        return channelItemId?.trim()?.toLongOrNull()?.takeIf { it > 0L }
    }

    /**
     * Resolves the VOD's absolute UTC start timestamp (epoch millis) using the accuracy waterfall:
     * 1. [hlsProgramDateTimeMs] from `#EXT-X-PROGRAM-DATE-TIME` (most accurate, eliminates ingest offset)
     * 2. [startTime] (`video.startTime`)
     * 3. [nestedCreatedAt] (`video.video?.createdAt`)
     * 4. [createdAt] (`video.createdAt`)
     */
    fun resolveVideoStartTimeMs(
        hlsProgramDateTimeMs: Long?,
        startTime: String?,
        nestedCreatedAt: String?,
        createdAt: String?
    ): Long? {
        hlsProgramDateTimeMs?.takeIf { it > 0L }?.let { return it }
        parseTimestampToEpochMillis(startTime)?.let { return it }
        parseTimestampToEpochMillis(nestedCreatedAt)?.let { return it }
        return parseTimestampToEpochMillis(createdAt)
    }

    /**
     * Extracts the first variant playlist URL from an HLS master `.m3u8` and resolves it
     * against [masterUrl]. Returns `null` if [masterM3u8] is already a media playlist
     * (`#EXTINF:` without `#EXT-X-STREAM-INF:`) or contains no valid http(s) variant URI.
     */
    fun extractHlsVariantUrl(masterM3u8: String, masterUrl: String): String? {
        val cleanedMaster = masterM3u8.removePrefix("\uFEFF")
        val trimmedMasterUrl = masterUrl.trim()
        if (cleanedMaster.isBlank() || trimmedMasterUrl.isEmpty()) return null

        val lines = cleanedMaster.lineSequence().map { it.trim() }.toList()
        val hasStreamInf = lines.any { it.startsWith(STREAM_INF_PREFIX, ignoreCase = true) }
        val hasExtInf = lines.any { it.startsWith(EXTINF_PREFIX, ignoreCase = true) }
        if (hasExtInf && !hasStreamInf) {
            return null
        }

        var candidate: String? = null
        if (hasStreamInf) {
            var expectingVariantUri = false
            for (line in lines) {
                if (line.isEmpty()) continue
                if (line.startsWith(STREAM_INF_PREFIX, ignoreCase = true)) {
                    expectingVariantUri = true
                    continue
                }
                if (expectingVariantUri && !line.startsWith("#")) {
                    candidate = line
                    break
                }
            }
        }
        if (candidate == null) {
            candidate = lines.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
        }
        val rawVariant = candidate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return resolveRelativeUrl(trimmedMasterUrl, rawVariant)
    }

    /**
     * Extracts the first `#EXT-X-PROGRAM-DATE-TIME:` timestamp from an HLS playlist as UTC epoch millis.
     */
    fun extractHlsProgramDateTimeMs(variantM3u8: String): Long? {
        val cleaned = variantM3u8.removePrefix("\uFEFF")
        if (cleaned.isBlank()) return null
        for (rawLine in cleaned.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith(PROGRAM_DATE_TIME_PREFIX, ignoreCase = true)) {
                val isoValue = line.substring(PROGRAM_DATE_TIME_PREFIX.length).trim()
                val parsed = parseTimestampToEpochMillis(isoValue)
                if (parsed != null) return parsed
            }
        }
        return null
    }

    /**
     * Formats [epochMs] into Kick's required UTC ISO-8601 millisecond timestamp (`yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`).
     * Safe on Android API 23+ and pure JVM (no `java.time.*`).
     */
    fun formatUtcIsoMillis(epochMs: Long): String {
        val sdf = utcIsoFormat.get() ?: createUtcIsoFormat()
        return sdf.format(Date(epochMs))
    }

    /**
     * Returns `true` only when VOD chat replay should actively resolve/fetch/tick.
     * Guarantees zero network or timer work when chat is hidden, in PiP, or backgrounded.
     */
    fun shouldRunReplay(
        isVodActive: Boolean,
        isChatVisible: Boolean,
        isPipMode: Boolean,
        isActivityStarted: Boolean
    ): Boolean = isVodActive && isChatVisible && !isPipMode && isActivityStarted

    /**
     * Determines how a 250ms sync tick should interact with `VodChatReplayBuffer`.
     *
     * - [TickMode.SKIP] when [hasPendingInitialSeek] is true or [playerState] is [PlayerStateKind.IDLE],
     *   preventing a false backward-seek reset to `00:00` before `pendingVodResumePos` is applied.
     * - [TickMode.DRAIN_AND_FETCH] when playing/buffering and not user-paused.
     * - [TickMode.DRAIN_ONLY] when paused, READY, or ENDED (halts network fetches).
     */
    fun resolveTickMode(
        hasPendingInitialSeek: Boolean,
        playerState: PlayerStateKind,
        isUserPaused: Boolean
    ): TickMode {
        if (hasPendingInitialSeek || playerState == PlayerStateKind.IDLE) {
            return TickMode.SKIP
        }
        if (isUserPaused) {
            return TickMode.DRAIN_ONLY
        }
        return when (playerState) {
            PlayerStateKind.PLAYING,
            PlayerStateKind.BUFFERING -> TickMode.DRAIN_AND_FETCH
            PlayerStateKind.READY,
            PlayerStateKind.ENDED -> TickMode.DRAIN_ONLY
            PlayerStateKind.IDLE -> TickMode.SKIP
        }
    }

    internal fun parseTimestampToEpochMillis(raw: String?): Long? {
        val trimmed = raw?.trim()
        if (trimmed.isNullOrEmpty() || trimmed.startsWith("0001")) return null

        val normalized = when {
            NAIVE_TIMESTAMP_REGEX.matches(trimmed) -> {
                val match = NAIVE_TIMESTAMP_REGEX.matchEntire(trimmed)!!
                "${match.groupValues[1]}T${match.groupValues[2]}Z"
            }
            SPACE_WITH_OFFSET_REGEX.matches(trimmed) -> {
                val match = SPACE_WITH_OFFSET_REGEX.matchEntire(trimmed)!!
                "${match.groupValues[1]}T${match.groupValues[2]}"
            }
            else -> trimmed
        }
        return IsoTimeUtils.parseIsoToEpochMillis(normalized)?.takeIf { it > 0L }
    }

    private fun resolveRelativeUrl(masterUrl: String, variantUri: String): String? {
        val resolved = try {
            URI(masterUrl).resolve(variantUri).toString()
        } catch (_: Exception) {
            when {
                variantUri.startsWith("http://", ignoreCase = true) ||
                    variantUri.startsWith("https://", ignoreCase = true) -> variantUri
                variantUri.startsWith("//") -> {
                    val scheme = masterUrl.substringBefore("://", "https")
                    "$scheme:$variantUri"
                }
                variantUri.startsWith("/") -> {
                    val schemeEnd = masterUrl.indexOf("://")
                    if (schemeEnd == -1) return null
                    val authorityEnd = masterUrl.indexOf('/', schemeEnd + 3)
                    val origin = if (authorityEnd == -1) masterUrl else masterUrl.substring(0, authorityEnd)
                    "$origin$variantUri"
                }
                else -> {
                    val withoutQuery = masterUrl.substringBefore('?').substringBefore('#')
                    val slashIdx = withoutQuery.lastIndexOf('/')
                    if (slashIdx == -1) return null
                    "${withoutQuery.substring(0, slashIdx)}/$variantUri"
                }
            }
        }
        return resolved.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        }
    }

    private fun createUtcIsoFormat(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
}

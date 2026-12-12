package dev.xacnio.kciktv.shared.ui.tv

import java.util.Locale

/**
 * Pure-Kotlin ABR, live-buffer, metered-hotspot, catch-up, and stall-watchdog policy for Android TV
 * (and shared metered-hotspot detection on Mobile).
 *
 * Designed around verified Amazon IVS Player 1.52.0 native behaviors:
 * - `setRebufferToLive(true)` maps to native `CatchUpMode::SkipAhead`, which closes/tears down the
 *   active HLS source on every buffer underrun instead of stepping ABR down smoothly in-place.
 *   Keeping `rebufferToLive = false` preserves IVS's in-place `switchBuffer()` / `RebufferFilter`
 *   downgrade and native `GrowBufferStrategy` 1.03x catch-up without stream teardown.
 * - `setInitialBufferDuration(ms)` takes milliseconds in `[100, 5000]`.
 * - Wi-Fi connected to a phone hotspot reports `TRANSPORT_WIFI` (causing IVS `NetworkLinkInfo` to
 *   assume ~105 Mbps Wi-Fi link speed), while Android marks it metered via `isActiveNetworkMetered`
 *   / `!NET_CAPABILITY_NOT_METERED`.
 */
object TvPlaybackAbrPolicy {

    const val NORMAL_INITIAL_BUFFER_MS = 2_000L
    const val HIGH_STABILITY_INITIAL_BUFFER_MS = 3_500L

    const val REBUFFER_WINDOW_MS = 45_000L
    const val HIGH_STABILITY_REBUFFER_THRESHOLD = 2

    const val CATCH_UP_RATE_NORMAL = 1.0f
    const val CATCH_UP_RATE_GENTLE = 1.04f
    const val MIN_BUFFER_TO_KEEP_CATCH_UP_MS = 2_000L
    const val MIN_BUFFER_TO_START_CATCH_UP_MS = 4_000L

    const val LOW_MODE_START_LATENCY_MS = 6_000L
    const val LOW_MODE_STOP_LATENCY_MS = 3_000L
    const val HIGH_MODE_START_LATENCY_MS = 3_500L
    const val HIGH_MODE_STOP_LATENCY_MS = 1_800L

    const val DEFAULT_MAX_STALL_TICKS = 12

    data class LiveBufferConfig(
        val rebufferToLive: Boolean,
        val liveLowLatencyEnabled: Boolean,
        val initialBufferDurationMs: Long,
        val resumeNetworkRecovery: Boolean
    )

    data class QualityCandidate(
        val name: String,
        val width: Int,
        val height: Int,
        val bitrate: Int,
        val framerate: Float
    )

    data class ManualQualityPreference(
        val name: String,
        val shortEdge: Int,
        val framerate: Float
    )

    fun qualityShortEdge(width: Int, height: Int): Int = minOf(width, height)

    fun qualityIdentityKey(candidate: QualityCandidate): String =
        "${candidate.name}|${candidate.width}x${candidate.height}|${candidate.bitrate}|${candidate.framerate}"

    /**
     * Formats the on-screen resolution badge using the short edge so vertical streams
     * (e.g. 720x1280) report "720P" instead of "1080P", and audio-only 0x0 tracks return null.
     */
    fun formatQualityBadge(width: Int, height: Int): String? {
        if (width <= 0 || height <= 0) return null
        val shortEdge = qualityShortEdge(width, height)
        return when {
            shortEdge >= 1080 -> "1080P"
            shortEdge >= 720 -> "720P"
            else -> "${shortEdge}P"
        }
    }

    /**
     * Selects the highest video rendition whose short edge is within [limitHeight], or the lowest
     * video rendition if all video renditions exceed [limitHeight]. Strictly excludes 0x0 audio-only tracks.
     */
    fun selectVideoAutoMaxQuality(
        candidates: List<QualityCandidate>,
        limitHeight: Int
    ): QualityCandidate? {
        if (limitHeight <= 0) return null
        val videoOnly = candidates.filter { it.width > 0 && it.height > 0 }
        if (videoOnly.isEmpty()) return null
        return videoOnly
            .filter { qualityShortEdge(it.width, it.height) in 1..limitHeight }
            .maxWithOrNull(compareBy<QualityCandidate> { qualityShortEdge(it.width, it.height) }.thenBy { it.bitrate })
            ?: videoOnly.minWithOrNull(compareBy<QualityCandidate> { qualityShortEdge(it.width, it.height) }.thenBy { it.bitrate })
    }

    /**
     * Resolves a user-selected manual quality preference against a newly loaded manifest's renditions.
     * Returns null if no matching video rendition exists so the caller can cleanly fall back to Auto.
     */
    fun resolveManualQuality(
        candidates: List<QualityCandidate>,
        preference: ManualQualityPreference
    ): QualityCandidate? {
        val videoOnly = candidates.filter { it.width > 0 && it.height > 0 }
        if (videoOnly.isEmpty()) return null
        val byName = videoOnly.filter { it.name.equals(preference.name, ignoreCase = true) }
        if (byName.isNotEmpty()) {
            return byName.minWithOrNull(
                compareBy<QualityCandidate> { kotlin.math.abs(it.framerate - preference.framerate) }
                    .thenByDescending { it.bitrate }
            )
        }
        if (preference.shortEdge > 0) {
            val byShortEdge = videoOnly.filter { qualityShortEdge(it.width, it.height) == preference.shortEdge }
            if (byShortEdge.isNotEmpty()) {
                return byShortEdge.minWithOrNull(
                    compareBy<QualityCandidate> { kotlin.math.abs(it.framerate - preference.framerate) }
                        .thenByDescending { it.bitrate }
                )
            }
        }
        return null
    }

    /**
     * Normalizes stored mobile quality limit strings into canonical mobile UI values
     * (`"none"`, `"720p"`, `"480p"`, `"360p"`, `"160p"`).
     */
    fun canonicalMobileQualityLimit(rawLimit: String?): String {
        val height = parseQualityLimitHeight(rawLimit) ?: return "none"
        return "${height}p"
    }

    /**
     * Returns true when the active network is cellular OR a metered Wi-Fi network (such as an
     * Android/iOS mobile hotspot marked `ANDROID_METERED` or user-configured metered Wi-Fi).
     */
    fun isMeteredMobileOrHotspot(
        hasCellularTransport: Boolean,
        isActiveNetworkMetered: Boolean,
        hasNotMeteredCapability: Boolean
    ): Boolean = hasCellularTransport || isActiveNetworkMetered || !hasNotMeteredCapability

    /**
     * Normalizes stored mobile quality limit strings across TV (`"720"`) and Mobile (`"720p"`).
     * Returns `null` when unlimited / `"none"` / invalid.
     */
    fun parseQualityLimitHeight(rawLimit: String?): Int? {
        val cleaned = rawLimit?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (cleaned.isEmpty() || cleaned == "none" || cleaned == "unlimited" || cleaned == "auto") {
            return null
        }
        val digits = cleaned.removeSuffix("p").trim()
        return digits.toIntOrNull()?.takeIf { it > 0 }
    }

    /**
     * Prunes rebuffer timestamps older than [windowMs] and returns the active count in the window.
     */
    fun pruneAndCountRecentRebuffers(
        timestampsMs: MutableList<Long>,
        nowElapsedMs: Long,
        windowMs: Long = REBUFFER_WINDOW_MS
    ): Int {
        val cutoff = nowElapsedMs - windowMs
        timestampsMs.removeAll { it < cutoff }
        return timestampsMs.size
    }

    /**
     * Enables High-Stability Live Buffer Mode immediately on metered Wi-Fi hotspots / cellular
     * networks, or adaptively when an unmarked 4G/LTE router experiences repeated rebuffers.
     */
    fun shouldUseHighStabilityBuffer(
        isMeteredHotspot: Boolean,
        recentRebufferCount: Int,
        rebufferThreshold: Int = HIGH_STABILITY_REBUFFER_THRESHOLD
    ): Boolean = isMeteredHotspot || recentRebufferCount >= rebufferThreshold

    /**
     * Computes IVS live player buffer & recovery parameters.
     * `rebufferToLive` is always `false` to prevent `CatchUpMode::SkipAhead` source teardown on
     * transient cellular jitter spikes.
     */
    fun resolveLiveBufferConfig(highStability: Boolean): LiveBufferConfig {
        return if (highStability) {
            LiveBufferConfig(
                rebufferToLive = false,
                liveLowLatencyEnabled = false,
                initialBufferDurationMs = HIGH_STABILITY_INITIAL_BUFFER_MS,
                resumeNetworkRecovery = true
            )
        } else {
            LiveBufferConfig(
                rebufferToLive = false,
                liveLowLatencyEnabled = true,
                initialBufferDurationMs = NORMAL_INITIAL_BUFFER_MS,
                resumeNetworkRecovery = true
            )
        }
    }

    /**
     * Computes a buffer-safe playback rate for live catch-up.
     * - Never speeds up in [highStability] mode (metered hotspot / jittery session) so ABR's
     *   `BandwidthFilter` (`(bandwidth - 56kbps) / playbackRate`) and buffer cushion stay stable.
     * - Immediately drops back to `1.0f` whenever [bufferHealthMs] falls below 2.0s.
     * - Only initiates gentle `1.04f` catch-up when [bufferHealthMs] is at least 4.0s.
     */
    fun computeCatchUpPlaybackRate(
        catchUpMode: String?,
        highStability: Boolean,
        liveLatencyMs: Long,
        bufferHealthMs: Long,
        currentRate: Float
    ): Float {
        val mode = catchUpMode?.trim()?.lowercase(Locale.ROOT) ?: "off"
        if (mode == "off" || mode.isEmpty() || highStability) return CATCH_UP_RATE_NORMAL
        if (bufferHealthMs < MIN_BUFFER_TO_KEEP_CATCH_UP_MS) return CATCH_UP_RATE_NORMAL
        if (liveLatencyMs <= 0L) return CATCH_UP_RATE_NORMAL

        val startThreshold = if (mode == "high") HIGH_MODE_START_LATENCY_MS else LOW_MODE_START_LATENCY_MS
        val stopThreshold = if (mode == "high") HIGH_MODE_STOP_LATENCY_MS else LOW_MODE_STOP_LATENCY_MS

        return when {
            liveLatencyMs > startThreshold && bufferHealthMs >= MIN_BUFFER_TO_START_CATCH_UP_MS ->
                CATCH_UP_RATE_GENTLE
            liveLatencyMs < stopThreshold ->
                CATCH_UP_RATE_NORMAL
            else ->
                if (currentRate > CATCH_UP_RATE_NORMAL) CATCH_UP_RATE_GENTLE else CATCH_UP_RATE_NORMAL
        }
    }

    /**
     * Returns true when a 1-second watchdog tick observes a genuine freeze while in `PLAYING`
     * (zero decoded frames, zero rendered frames, and zero playhead position advance).
     * Negative frame deltas (counter reset across stream reload) are treated as non-stalled.
     */
    fun isPlaybackFrozenTick(
        isPlayingState: Boolean,
        decodedFramesDelta: Int,
        renderedFramesDelta: Int,
        positionDeltaMs: Long
    ): Boolean {
        if (!isPlayingState) return false
        if (decodedFramesDelta < 0 || renderedFramesDelta < 0) return false
        val hasFrameProgress = decodedFramesDelta > 0 || renderedFramesDelta > 0
        val hasPositionProgress = positionDeltaMs > 0L
        return !hasFrameProgress && !hasPositionProgress
    }

    fun shouldTriggerStallRetry(
        isPlayingState: Boolean,
        decodedFramesDelta: Int,
        renderedFramesDelta: Int,
        positionDeltaMs: Long,
        consecutiveStallTicks: Int,
        maxStallTicks: Int = DEFAULT_MAX_STALL_TICKS
    ): Boolean {
        if (!isPlaybackFrozenTick(isPlayingState, decodedFramesDelta, renderedFramesDelta, positionDeltaMs)) {
            return false
        }
        return consecutiveStallTicks >= maxStallTicks
    }
}

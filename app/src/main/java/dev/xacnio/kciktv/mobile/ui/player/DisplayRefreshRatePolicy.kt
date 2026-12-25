/**
 * File: DisplayRefreshRatePolicy.kt
 *
 * Description: Pure-Kotlin policy for selecting display refresh rate modes and surface
 * frame-rate hints so high-refresh-rate panels (90/120/144Hz) stay smooth in chat and UI
 * while respecting TV devices, Picture-in-Picture, and Low Battery Mode caps.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

data class DisplayModeInfo(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRate: Float
)

enum class RefreshRateStrategy {
    KEEP_SYSTEM_DEFAULT,
    PREFER_HIGHEST,
    CAP_TO_CONTENT
}

data class RefreshRateTarget(
    val strategy: RefreshRateStrategy,
    val capRateHz: Float = 0f
)

data class WindowRefreshParams(
    val preferredDisplayModeId: Int,
    val preferredRefreshRate: Float,
    val surfaceFrameRateHz: Float
)

object DisplayRefreshRatePolicy {

    private const val RATE_TOLERANCE_HZ = 1f

    /**
     * Selects the highest refresh-rate display mode matching [currentWidth] x [currentHeight].
     * Modes with a different physical resolution or non-positive/non-finite refresh rate are ignored.
     * Returns null when [modes] is empty or no mode matches the current physical resolution.
     */
    fun selectHighestRefreshRateMode(
        modes: List<DisplayModeInfo>,
        currentWidth: Int,
        currentHeight: Int
    ): DisplayModeInfo? {
        if (modes.isEmpty() || currentWidth <= 0 || currentHeight <= 0) return null
        var best: DisplayModeInfo? = null
        for (mode in modes) {
            if (mode.physicalWidth != currentWidth || mode.physicalHeight != currentHeight) continue
            if (!mode.refreshRate.isFinite() || mode.refreshRate <= 0f) continue
            if (best == null || mode.refreshRate > best.refreshRate) {
                best = mode
            }
        }
        return best
    }

    /**
     * Selects the highest refresh-rate display mode matching [currentWidth] x [currentHeight]
     * that does not exceed [maxRefreshRate] (with a small tolerance for 59.94/60.02 Hz panels).
     * Falls back to the lowest available refresh rate at the current resolution if all modes
     * exceed [maxRefreshRate]. Returns null when no mode matches the current resolution.
     */
    fun selectCappedRefreshRateMode(
        modes: List<DisplayModeInfo>,
        currentWidth: Int,
        currentHeight: Int,
        maxRefreshRate: Float
    ): DisplayModeInfo? {
        if (modes.isEmpty() || currentWidth <= 0 || currentHeight <= 0) return null
        if (!maxRefreshRate.isFinite() || maxRefreshRate <= 0f) return null

        val ceiling = maxRefreshRate + RATE_TOLERANCE_HZ
        var bestWithinCap: DisplayModeInfo? = null
        var lowestMatchingRes: DisplayModeInfo? = null

        for (mode in modes) {
            if (mode.physicalWidth != currentWidth || mode.physicalHeight != currentHeight) continue
            if (!mode.refreshRate.isFinite() || mode.refreshRate <= 0f) continue
            if (lowestMatchingRes == null || mode.refreshRate < lowestMatchingRes.refreshRate) {
                lowestMatchingRes = mode
            }
            if (mode.refreshRate <= ceiling) {
                if (bestWithinCap == null || mode.refreshRate > bestWithinCap.refreshRate) {
                    bestWithinCap = mode
                }
            }
        }
        return bestWithinCap ?: lowestMatchingRes
    }

    /**
     * Content-matched refresh cap used when Low Battery Mode is actively saving power
     * during full-player video playback. Never drops below stream cadence for 50/60fps video.
     */
    fun refreshRateCapForFps(
        fps: Float,
        lowBatteryModeEnabled: Boolean,
        batterySaverLimitQuality: Boolean
    ): Float = when {
        fps >= 50f -> 60f
        fps >= 1f -> if (lowBatteryModeEnabled && batterySaverLimitQuality) 30f else 60f
        else -> 60f
    }

    /**
     * Resolves whether the activity should keep system defaults (TV / PiP), cap refresh rate
     * (Low Battery Mode full playback), or explicitly request the panel's highest refresh rate
     * (normal usage so video SurfaceView playback does not force chat/UI down to 60Hz).
     */
    fun resolveStrategy(
        isTv: Boolean,
        isInPipMode: Boolean,
        isVideoPlaying: Boolean,
        isMiniPlayer: Boolean,
        lowBatteryModeEnabled: Boolean,
        batterySaverLimitQuality: Boolean,
        streamFps: Float
    ): RefreshRateTarget {
        if (isTv || isInPipMode) {
            return RefreshRateTarget(RefreshRateStrategy.KEEP_SYSTEM_DEFAULT, 0f)
        }
        if (lowBatteryModeEnabled && isVideoPlaying && !isMiniPlayer) {
            val cap = refreshRateCapForFps(streamFps, lowBatteryModeEnabled = true, batterySaverLimitQuality)
            return RefreshRateTarget(RefreshRateStrategy.CAP_TO_CONTENT, cap)
        }
        return RefreshRateTarget(RefreshRateStrategy.PREFER_HIGHEST, 0f)
    }

    /**
     * Maps a [RefreshRateTarget] and display capabilities into concrete window + surface parameters.
     * Returns null when [RefreshRateStrategy.KEEP_SYSTEM_DEFAULT] is active (caller must not mutate
     * window attributes or surface frame rate).
     */
    fun resolveWindowRefreshParams(
        target: RefreshRateTarget,
        modes: List<DisplayModeInfo>,
        currentWidth: Int,
        currentHeight: Int
    ): WindowRefreshParams? {
        return when (target.strategy) {
            RefreshRateStrategy.KEEP_SYSTEM_DEFAULT -> null
            RefreshRateStrategy.PREFER_HIGHEST -> {
                val best = selectHighestRefreshRateMode(modes, currentWidth, currentHeight)
                if (best != null) {
                    WindowRefreshParams(
                        preferredDisplayModeId = best.modeId,
                        preferredRefreshRate = best.refreshRate,
                        surfaceFrameRateHz = 0f
                    )
                } else {
                    WindowRefreshParams(
                        preferredDisplayModeId = 0,
                        preferredRefreshRate = 0f,
                        surfaceFrameRateHz = 0f
                    )
                }
            }
            RefreshRateStrategy.CAP_TO_CONTENT -> {
                val cap = target.capRateHz.coerceAtLeast(0f)
                val capped = selectCappedRefreshRateMode(modes, currentWidth, currentHeight, cap)
                WindowRefreshParams(
                    preferredDisplayModeId = capped?.modeId ?: 0,
                    preferredRefreshRate = capped?.refreshRate ?: cap,
                    surfaceFrameRateHz = cap
                )
            }
        }
    }
}

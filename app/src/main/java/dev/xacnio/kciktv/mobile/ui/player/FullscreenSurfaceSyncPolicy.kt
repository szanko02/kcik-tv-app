package dev.xacnio.kciktv.mobile.ui.player

import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin layout transition & Amazon IVS `PlayerView` (`ivs-player-1.52.0`) surface-sync
 * policy for portrait/landscape fullscreen transitions.
 *
 * Prevents `TransitionManager` (`AutoTransition` / `ChangeBounds.setLeftTopRightBottom`) from
 * resetting `PlayerView` back to portrait bounds while IVS `PlayerView$2` computes hardcoded
 * `SurfaceView` pixel `LayoutParams`, and detects any post-layout `SurfaceView` dimension desync
 * without risking relayout loops.
 */
object FullscreenSurfaceSyncPolicy {
    const val DEFAULT_SURFACE_SYNC_TOLERANCE_PX = 2

    const val MODE_FIT = "FIT"
    const val MODE_FILL = "FILL"
    const val MODE_ZOOM = "ZOOM"

    /**
     * Determines whether `TransitionManager.beginDelayedTransition` should run when entering
     * fullscreen.
     *
     * Must ALWAYS return `false` when [fromConfigChange] is `true` (physical auto-rotation or
     * orientation sync): at `onConfigurationChanged` time `configuration.orientation` is already
     * `ORIENTATION_LANDSCAPE`, while `videoContainer` / `playerView` can still hold pre-rotation
     * portrait bounds. Running `AutoTransition` (`ChangeBounds`) during rotation animates
     * `View.setLeftTopRightBottom(...)` without triggering `PlayerView.onLayout(changed = true)`,
     * leaving IVS `SurfaceView` stuck at portrait pixel dimensions inside the landscape viewport.
     */
    fun shouldRunFullscreenLayoutTransition(
        animate: Boolean,
        fromConfigChange: Boolean,
        isTablet: Boolean,
        isCurrentlyLandscape: Boolean
    ): Boolean {
        return animate && !fromConfigChange && (isTablet || isCurrentlyLandscape)
    }

    /**
     * Computes the exact pixel `(width, height)` that `com.amazonaws.ivs.player.ResizeMode`
     * (`ivs-player-1.52.0`) writes onto its inner `SurfaceView.LayoutParams` for a given
     * `PlayerView` viewport `(parentWidth, parentHeight)` and stream `(videoWidth, videoHeight)`.
     *
     * Matches `ResizeMode$1` (`FIT`), `ResizeMode$2` (`FILL`), and `ResizeMode$3` (`ZOOM`)
     * float arithmetic in `ivs-player-1.52.0`.
     */
    fun computeExpectedIvsSurfaceSize(
        parentWidth: Int,
        parentHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
        resizeModeName: String?
    ): Pair<Int, Int>? {
        if (parentWidth <= 0 || parentHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return null
        }
        val normalized = resizeModeName?.trim()?.uppercase(Locale.ROOT) ?: MODE_FIT
        return when (normalized) {
            MODE_ZOOM -> parentWidth to parentHeight
            MODE_FILL -> {
                val ratio = videoHeight.toFloat() / videoWidth.toFloat()
                if (parentHeight.toFloat() < parentWidth.toFloat() * ratio) {
                    parentWidth to (parentWidth.toFloat() * ratio).toInt()
                } else {
                    (parentHeight.toFloat() / ratio).toInt() to parentHeight
                }
            }
            else -> {
                // FIT (default)
                val ratio = videoHeight.toFloat() / videoWidth.toFloat()
                if (parentHeight.toFloat() > parentWidth.toFloat() * ratio) {
                    parentWidth to (parentWidth.toFloat() * ratio).toInt()
                } else {
                    (parentHeight.toFloat() / ratio).toInt() to parentHeight
                }
            }
        }
    }

    /**
     * Returns `true` when `PlayerView` must re-apply `resizeMode` post-layout so its inner
     * `SurfaceView` matches the new `[newWidth] x [newHeight]` viewport.
     *
     * - Never forces relayout in PiP (`[isInPip] == true`), where `SurfaceView` uses
     *   `MATCH_PARENT x MATCH_PARENT` for single-frame BLAST sync.
     * - Forces relayout whenever `[newWidth] != [oldWidth] || [newHeight] != [oldHeight]`.
     * - Also forces relayout if concrete positive `[surfaceLpWidth]` / `[surfaceLpHeight]` deviate
     *   from [computeExpectedIvsSurfaceSize] by more than [tolerancePx] (e.g. a `1079x607` portrait
     *   surface stuck inside a `2400x1080` landscape `PlayerView`), and returns `false` as soon as
     *   `SurfaceView` matches so zero layout loops occur.
     */
    fun shouldForceSurfaceRelayout(
        isInPip: Boolean,
        oldWidth: Int,
        oldHeight: Int,
        newWidth: Int,
        newHeight: Int,
        surfaceLpWidth: Int,
        surfaceLpHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
        resizeModeName: String?,
        tolerancePx: Int = DEFAULT_SURFACE_SYNC_TOLERANCE_PX
    ): Boolean {
        if (isInPip) return false
        if (newWidth <= 0 || newHeight <= 0) return false

        val viewportChanged = newWidth != oldWidth || newHeight != oldHeight
        if (viewportChanged) return true

        val expected = computeExpectedIvsSurfaceSize(
            parentWidth = newWidth,
            parentHeight = newHeight,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            resizeModeName = resizeModeName
        ) ?: return false

        if (surfaceLpWidth <= 0 || surfaceLpHeight <= 0) {
            return false
        }

        val safeTolerance = tolerancePx.coerceAtLeast(0)
        val widthDelta = abs(surfaceLpWidth - expected.first)
        val heightDelta = abs(surfaceLpHeight - expected.second)
        return widthDelta > safeTolerance || heightDelta > safeTolerance
    }
}

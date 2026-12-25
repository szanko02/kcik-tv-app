/**
 * File: PlayerBrightnessVolumeGesturePolicy.kt
 *
 * Description: Pure-Kotlin policy for fullscreen and vertical-fullscreen/theatre
 * brightness (left 35%) and volume (right 35%) vertical swipe gestures.
 * Keeps the middle 30% clear to preserve fullscreen swipe-down exit gestures
 * and excludes top status-bar/cutout and bottom gesture-bar margins.
 */
package dev.xacnio.kciktv.mobile.ui.player

import kotlin.math.abs
import kotlin.math.roundToInt

object PlayerBrightnessVolumeGesturePolicy {

    enum class GestureZone {
        NONE,
        BRIGHTNESS,
        VOLUME
    }

    const val SIDE_ZONE_FRACTION = 0.35f
    const val TOP_EXCLUSION_MIN_DP = 48f
    const val BOTTOM_EXCLUSION_MIN_DP = 36f
    const val START_SLOP_DP = 10f
    const val VERTICAL_DOMINANCE_RATIO = 1.1f

    const val MIN_BRIGHTNESS = 0.01f
    const val MAX_BRIGHTNESS = 1.0f
    const val DEFAULT_BRIGHTNESS = 0.5f

    const val FULL_RANGE_HEIGHT_FRACTION = 0.7f
    const val MIN_FULL_RANGE_DP = 160f

    fun safeDensity(density: Float): Float {
        return if (density.isFinite() && density > 0f) density else 1f
    }

    fun computeTopExclusionPx(
        density: Float,
        statusBarTopInsetPx: Int = 0,
        cutoutTopInsetPx: Int = 0
    ): Float {
        val d = safeDensity(density)
        return maxOf(
            TOP_EXCLUSION_MIN_DP * d,
            statusBarTopInsetPx.coerceAtLeast(0).toFloat(),
            cutoutTopInsetPx.coerceAtLeast(0).toFloat()
        )
    }

    fun computeBottomExclusionPx(
        density: Float,
        navBarBottomInsetPx: Int = 0
    ): Float {
        val d = safeDensity(density)
        return maxOf(
            BOTTOM_EXCLUSION_MIN_DP * d,
            navBarBottomInsetPx.coerceAtLeast(0).toFloat()
        )
    }

    fun computeFullRangePx(
        containerHeightPx: Int,
        density: Float = 1f
    ): Float {
        val d = safeDensity(density)
        val heightScaled = containerHeightPx.coerceAtLeast(0).toFloat() * FULL_RANGE_HEIGHT_FRACTION
        return maxOf(MIN_FULL_RANGE_DP * d, heightScaled)
    }

    fun startSlopPx(density: Float): Float = START_SLOP_DP * safeDensity(density)

    fun isGestureModeEnabled(
        gesturesEnabled: Boolean,
        verticalGesturesEnabled: Boolean,
        isFullscreen: Boolean,
        isTheatreMode: Boolean,
        isVisualLandscape: Boolean,
        isInPip: Boolean = false,
        isMiniPlayer: Boolean = false,
        isZoomed: Boolean = false,
        isTouchOnSideChat: Boolean = false
    ): Boolean {
        if (isInPip || isMiniPlayer || isZoomed || isTouchOnSideChat) return false
        val isLandscapeFullscreen = isFullscreen && !isTheatreMode && isVisualLandscape
        val isVerticalFullscreenOrTheatre = isTheatreMode || (isFullscreen && !isVisualLandscape)
        return (isLandscapeFullscreen && gesturesEnabled) ||
            (isVerticalFullscreenOrTheatre && verticalGesturesEnabled)
    }

    fun resolveZone(
        startX: Float,
        startY: Float,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        statusBarTopInsetPx: Int = 0,
        cutoutTopInsetPx: Int = 0,
        navBarBottomInsetPx: Int = 0
    ): GestureZone {
        if (!startX.isFinite() || !startY.isFinite()) return GestureZone.NONE
        if (widthPx <= 0 || heightPx <= 0) return GestureZone.NONE
        val width = widthPx.toFloat()
        val height = heightPx.toFloat()
        if (startX < 0f || startX > width) return GestureZone.NONE

        val topExclusion = computeTopExclusionPx(density, statusBarTopInsetPx, cutoutTopInsetPx)
        val bottomExclusion = computeBottomExclusionPx(density, navBarBottomInsetPx)
        val maxValidY = height - bottomExclusion
        if (topExclusion >= maxValidY) return GestureZone.NONE
        if (startY < topExclusion || startY > maxValidY) return GestureZone.NONE

        val leftZoneEnd = width * SIDE_ZONE_FRACTION
        val rightZoneStart = width * (1f - SIDE_ZONE_FRACTION)
        return when {
            startX < leftZoneEnd -> GestureZone.BRIGHTNESS
            startX > rightZoneStart -> GestureZone.VOLUME
            else -> GestureZone.NONE
        }
    }

    fun resolveEligibleZone(
        startX: Float,
        startY: Float,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        gesturesEnabled: Boolean,
        verticalGesturesEnabled: Boolean,
        isFullscreen: Boolean,
        isTheatreMode: Boolean,
        isVisualLandscape: Boolean,
        statusBarTopInsetPx: Int = 0,
        cutoutTopInsetPx: Int = 0,
        navBarBottomInsetPx: Int = 0,
        isInPip: Boolean = false,
        isMiniPlayer: Boolean = false,
        isZoomed: Boolean = false,
        isTouchOnSideChat: Boolean = false
    ): GestureZone {
        if (!isGestureModeEnabled(
                gesturesEnabled = gesturesEnabled,
                verticalGesturesEnabled = verticalGesturesEnabled,
                isFullscreen = isFullscreen,
                isTheatreMode = isTheatreMode,
                isVisualLandscape = isVisualLandscape,
                isInPip = isInPip,
                isMiniPlayer = isMiniPlayer,
                isZoomed = isZoomed,
                isTouchOnSideChat = isTouchOnSideChat
            )
        ) {
            return GestureZone.NONE
        }
        return resolveZone(
            startX = startX,
            startY = startY,
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
            statusBarTopInsetPx = statusBarTopInsetPx,
            cutoutTopInsetPx = cutoutTopInsetPx,
            navBarBottomInsetPx = navBarBottomInsetPx
        )
    }

    fun isVerticalGesture(
        deltaX: Float,
        deltaY: Float,
        density: Float
    ): Boolean {
        if (!deltaX.isFinite() || !deltaY.isFinite()) return false
        if (abs(deltaY) < startSlopPx(density)) return false
        return abs(deltaY) > abs(deltaX) * VERTICAL_DOMINANCE_RATIO
    }

    fun resolveInitialBrightness(
        windowBrightness: Float,
        fallbackSystemBrightness: Float = DEFAULT_BRIGHTNESS
    ): Float {
        if (windowBrightness.isFinite() && windowBrightness >= 0f) {
            return windowBrightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        }
        return if (fallbackSystemBrightness.isFinite()) {
            fallbackSystemBrightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        } else {
            DEFAULT_BRIGHTNESS
        }
    }

    /**
     * Computes clamped window brightness `[0.01f, 1.0f]` from cumulative vertical drag [deltaY]
     * (`currentY - startY`, where negative delta means swiping up to increase brightness).
     */
    fun computeBrightness(
        startBrightness: Float,
        deltaY: Float,
        fullRangePx: Float
    ): Float {
        val base = if (startBrightness.isFinite()) {
            startBrightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        } else {
            DEFAULT_BRIGHTNESS
        }
        if (!deltaY.isFinite() || !fullRangePx.isFinite() || fullRangePx <= 0f) return base
        val fractionDelta = -deltaY / fullRangePx
        return (base + fractionDelta).coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
    }

    fun brightnessToPercent(brightness: Float): Int {
        if (!brightness.isFinite()) return 0
        return (brightness.coerceIn(0f, MAX_BRIGHTNESS) * 100f).roundToInt().coerceIn(0, 100)
    }

    /**
     * Computes clamped stream volume `[0, maxVolume]` from cumulative vertical drag [deltaY]
     * (`currentY - startY`, where negative delta means swiping up to increase volume).
     */
    fun computeVolume(
        startVolume: Int,
        maxVolume: Int,
        deltaY: Float,
        fullRangePx: Float
    ): Int {
        if (maxVolume <= 0) return 0
        val base = startVolume.coerceIn(0, maxVolume)
        if (!deltaY.isFinite() || !fullRangePx.isFinite() || fullRangePx <= 0f) return base
        val deltaSteps = ((-deltaY / fullRangePx) * maxVolume.toFloat()).roundToInt()
        return (base + deltaSteps).coerceIn(0, maxVolume)
    }

    fun volumeToPercent(volume: Int, maxVolume: Int): Int {
        if (maxVolume <= 0) return 0
        val clamped = volume.coerceIn(0, maxVolume)
        return ((clamped.toFloat() / maxVolume.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }
}

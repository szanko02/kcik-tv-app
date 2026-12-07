/**
 * File: FullscreenSwipeGesturePolicy.kt
 *
 * Description: Pure-Kotlin policy for fullscreen swipe-down exit gestures,
 * enforcing top system-bar/cutout guards, optional top-zone exclusion, and dp-scaled thresholds.
 */
package dev.xacnio.kciktv.mobile.ui.player

import java.util.Locale
import kotlin.math.abs

object FullscreenSwipeGesturePolicy {
    const val MODE_ALL = "all"
    const val MODE_IGNORE_TOP = "ignore_top"
    const val MODE_OFF = "off"

    const val SYSTEM_TOP_GUARD_MIN_DP = 48f
    const val IGNORE_TOP_MIN_DP = 120f
    const val IGNORE_TOP_SCREEN_FRACTION = 0.35f
    const val SCROLL_EXIT_THRESHOLD_DP = 56f
    const val FLING_EXIT_THRESHOLD_DP = 72f
    const val FLING_MIN_VELOCITY_PX_PER_SEC = 100f
    const val SCROLL_VERTICAL_DOMINANCE_RATIO = 1.1f

    fun normalizeMode(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.ROOT)) {
            MODE_IGNORE_TOP -> MODE_IGNORE_TOP
            MODE_OFF -> MODE_OFF
            MODE_ALL -> MODE_ALL
            else -> MODE_ALL
        }
    }

    fun safeDensity(density: Float): Float {
        return if (density.isFinite() && density > 0f) density else 1f
    }

    fun computeSystemTopGuardPx(
        density: Float,
        statusBarTopInsetPx: Int,
        cutoutTopInsetPx: Int
    ): Float {
        val d = safeDensity(density)
        return maxOf(
            SYSTEM_TOP_GUARD_MIN_DP * d,
            statusBarTopInsetPx.coerceAtLeast(0).toFloat(),
            cutoutTopInsetPx.coerceAtLeast(0).toFloat()
        )
    }

    fun computeTopExclusionPx(
        mode: String,
        density: Float,
        screenHeightPx: Int,
        statusBarTopInsetPx: Int,
        cutoutTopInsetPx: Int
    ): Float {
        val d = safeDensity(density)
        val systemGuard = computeSystemTopGuardPx(d, statusBarTopInsetPx, cutoutTopInsetPx)
        return when (normalizeMode(mode)) {
            MODE_OFF -> Float.POSITIVE_INFINITY
            MODE_IGNORE_TOP -> maxOf(
                IGNORE_TOP_MIN_DP * d,
                screenHeightPx.coerceAtLeast(0) * IGNORE_TOP_SCREEN_FRACTION,
                systemGuard
            )
            else -> systemGuard
        }
    }

    fun isWithinSystemTopGuard(
        startRawY: Float,
        density: Float,
        statusBarTopInsetPx: Int,
        cutoutTopInsetPx: Int
    ): Boolean {
        if (!startRawY.isFinite() || startRawY < 0f) return true
        return startRawY < computeSystemTopGuardPx(density, statusBarTopInsetPx, cutoutTopInsetPx)
    }

    fun canStartSwipeDownExit(
        mode: String,
        startRawY: Float,
        density: Float,
        screenHeightPx: Int,
        statusBarTopInsetPx: Int,
        cutoutTopInsetPx: Int,
        isFullscreen: Boolean,
        isTheatreMode: Boolean,
        isTouchOnSideChat: Boolean,
        isZoomed: Boolean
    ): Boolean {
        if (!isFullscreen || isTheatreMode || isTouchOnSideChat || isZoomed) return false
        if (!startRawY.isFinite() || startRawY < 0f) return false
        val normalized = normalizeMode(mode)
        if (normalized == MODE_OFF) return false
        val topExclusionPx = computeTopExclusionPx(
            mode = normalized,
            density = density,
            screenHeightPx = screenHeightPx,
            statusBarTopInsetPx = statusBarTopInsetPx,
            cutoutTopInsetPx = cutoutTopInsetPx
        )
        return startRawY >= topExclusionPx
    }

    fun scrollExitThresholdPx(density: Float): Float =
        SCROLL_EXIT_THRESHOLD_DP * safeDensity(density)

    fun flingExitThresholdPx(density: Float): Float =
        FLING_EXIT_THRESHOLD_DP * safeDensity(density)

    fun shouldExitOnScroll(
        mode: String,
        startRawY: Float,
        deltaX: Float,
        deltaY: Float,
        density: Float,
        screenHeightPx: Int,
        statusBarTopInsetPx: Int,
        cutoutTopInsetPx: Int,
        isFullscreen: Boolean,
        isTheatreMode: Boolean,
        isTouchOnSideChat: Boolean,
        isZoomed: Boolean
    ): Boolean {
        if (!deltaX.isFinite() || !deltaY.isFinite()) return false
        if (deltaY < scrollExitThresholdPx(density)) return false
        if (abs(deltaY) <= abs(deltaX) * SCROLL_VERTICAL_DOMINANCE_RATIO) return false
        return canStartSwipeDownExit(
            mode = mode,
            startRawY = startRawY,
            density = density,
            screenHeightPx = screenHeightPx,
            statusBarTopInsetPx = statusBarTopInsetPx,
            cutoutTopInsetPx = cutoutTopInsetPx,
            isFullscreen = isFullscreen,
            isTheatreMode = isTheatreMode,
            isTouchOnSideChat = isTouchOnSideChat,
            isZoomed = isZoomed
        )
    }

    fun shouldExitOnFling(
        mode: String,
        startRawY: Float,
        deltaX: Float,
        deltaY: Float,
        velocityY: Float,
        density: Float,
        screenHeightPx: Int,
        statusBarTopInsetPx: Int,
        cutoutTopInsetPx: Int,
        isFullscreen: Boolean,
        isTheatreMode: Boolean,
        isTouchOnSideChat: Boolean,
        isZoomed: Boolean
    ): Boolean {
        if (!deltaX.isFinite() || !deltaY.isFinite() || !velocityY.isFinite()) return false
        if (deltaY < flingExitThresholdPx(density)) return false
        if (abs(deltaY) <= abs(deltaX)) return false
        if (abs(velocityY) <= FLING_MIN_VELOCITY_PX_PER_SEC) return false
        return canStartSwipeDownExit(
            mode = mode,
            startRawY = startRawY,
            density = density,
            screenHeightPx = screenHeightPx,
            statusBarTopInsetPx = statusBarTopInsetPx,
            cutoutTopInsetPx = cutoutTopInsetPx,
            isFullscreen = isFullscreen,
            isTheatreMode = isTheatreMode,
            isTouchOnSideChat = isTouchOnSideChat,
            isZoomed = isZoomed
        )
    }
}

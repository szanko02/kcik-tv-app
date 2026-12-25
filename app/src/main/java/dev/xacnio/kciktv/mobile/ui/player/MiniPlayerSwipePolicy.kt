/**
 * File: MiniPlayerSwipePolicy.kt
 *
 * Description: Pure-Kotlin policy for in-app mini-player swipe-to-close gestures
 * (edge overhang release, outward horizontal fling dismissal, overdrag bounds, and alpha fade)
 * as well as the disable-mini-player (NO_MINI_PLAYER) minimize decision.
 */
package dev.xacnio.kciktv.mobile.ui.player

import kotlin.math.max
import kotlin.math.min

object MiniPlayerSwipePolicy {

    /**
     * Fraction of the mini-player width that must extend past the left or right screen edge
     * on release to dismiss the mini-player (when swipe-to-close is enabled).
     */
    const val DISMISS_EDGE_OVERHANG_FRACTION = 0.35f

    /**
     * Minimum outward horizontal fling velocity (in dp/sec) that dismisses the mini-player
     * even if the overhang threshold has not yet been crossed.
     */
    const val DISMISS_FLING_VELOCITY_DP_PER_SEC = 750f

    /**
     * Maximum extra drag distance beyond the screen edge (fraction of mini-player width)
     * allowed while dragging with swipe-to-close enabled.
     */
    const val SWIPE_OVERDRAG_LIMIT_FRACTION = 0.85f

    /**
     * Minimum alpha retained during overdrag before release animation fades out completely.
     */
    const val MIN_DRAG_ALPHA = 0.25f

    enum class DismissDirection {
        LEFT,
        RIGHT
    }

    sealed class ReleaseAction {
        data class Snap(val targetTranslationX: Float) : ReleaseAction()
        data class Dismiss(val direction: DismissDirection, val exitTranslationX: Float) : ReleaseAction()
    }

    enum class MinimizeAction {
        ENTER_MINI_PLAYER,
        CLOSE_PLAYER
    }

    fun safeDensity(density: Float): Float {
        return if (density.isFinite() && density > 0f) density else 1f
    }

    fun dismissFlingVelocityPxPerSec(density: Float): Float =
        DISMISS_FLING_VELOCITY_DP_PER_SEC * safeDensity(density)

    /**
     * Computes the leftmost resting anchor translationX (always <= 0f).
     * The rightmost resting anchor is always 0f (mini-player anchored to parent end with marginHorizontal).
     */
    fun computeMaxScrollLeft(
        parentWidthPx: Int,
        miniWidthPx: Int,
        marginHorizontalPx: Float
    ): Float {
        if (parentWidthPx <= 0 || miniWidthPx <= 0) return 0f
        val safeMargin = if (marginHorizontalPx.isFinite()) marginHorizontalPx.coerceAtLeast(0f) else 0f
        val availableShift = parentWidthPx - miniWidthPx - 2f * safeMargin
        return min(0f, -availableShift)
    }

    /**
     * Computes the translationX that places the mini-player completely past the right screen edge.
     */
    fun computeRightExitTranslationX(miniWidthPx: Int, marginHorizontalPx: Float): Float {
        val safeWidth = miniWidthPx.coerceAtLeast(0).toFloat()
        val safeMargin = if (marginHorizontalPx.isFinite()) marginHorizontalPx.coerceAtLeast(0f) else 0f
        return safeMargin + safeWidth
    }

    /**
     * Computes the translationX that places the mini-player completely past the left screen edge.
     */
    fun computeLeftExitTranslationX(
        parentWidthPx: Int,
        miniWidthPx: Int,
        marginHorizontalPx: Float
    ): Float {
        val maxScrollLeft = computeMaxScrollLeft(parentWidthPx, miniWidthPx, marginHorizontalPx)
        val safeWidth = miniWidthPx.coerceAtLeast(0).toFloat()
        val safeMargin = if (marginHorizontalPx.isFinite()) marginHorizontalPx.coerceAtLeast(0f) else 0f
        return maxScrollLeft - safeMargin - safeWidth
    }

    /**
     * Clamps horizontal drag translationX.
     * - When swipe-to-close is disabled, clamps strictly within [maxScrollLeft, 0f].
     * - When enabled, allows dragging beyond either screen edge up to SWIPE_OVERDRAG_LIMIT_FRACTION
     *   of the mini-player width past the screen edge.
     */
    fun computeBoundedTranslationX(
        rawTranslationX: Float,
        parentWidthPx: Int,
        miniWidthPx: Int,
        marginHorizontalPx: Float,
        swipeToCloseEnabled: Boolean
    ): Float {
        if (!rawTranslationX.isFinite() || parentWidthPx <= 0 || miniWidthPx <= 0) return 0f
        val maxScrollLeft = computeMaxScrollLeft(parentWidthPx, miniWidthPx, marginHorizontalPx)
        if (!swipeToCloseEnabled) {
            return rawTranslationX.coerceIn(maxScrollLeft, 0f)
        }
        val safeMargin = if (marginHorizontalPx.isFinite()) marginHorizontalPx.coerceAtLeast(0f) else 0f
        val overdragPastEdge = miniWidthPx * SWIPE_OVERDRAG_LIMIT_FRACTION
        val minBound = maxScrollLeft - safeMargin - overdragPastEdge
        val maxBound = safeMargin + overdragPastEdge
        return rawTranslationX.coerceIn(minBound, maxBound)
    }

    /**
     * Computes the nearest resting horizontal anchor (left edge or right edge).
     */
    fun computeSnapTargetX(
        translationX: Float,
        parentWidthPx: Int,
        miniWidthPx: Int,
        marginHorizontalPx: Float
    ): Float {
        val maxScrollLeft = computeMaxScrollLeft(parentWidthPx, miniWidthPx, marginHorizontalPx)
        val safeX = if (translationX.isFinite()) translationX else 0f
        return if (safeX < maxScrollLeft / 2f) maxScrollLeft else 0f
    }

    /**
     * Computes the visual alpha of the mini-player during drag.
     * Stays fully opaque inside resting bounds and fades smoothly down to [MIN_DRAG_ALPHA]
     * as it slides beyond the physical screen edge.
     */
    fun computeDragAlpha(
        translationX: Float,
        parentWidthPx: Int,
        miniWidthPx: Int,
        marginHorizontalPx: Float,
        swipeToCloseEnabled: Boolean
    ): Float {
        if (!swipeToCloseEnabled || !translationX.isFinite() || parentWidthPx <= 0 || miniWidthPx <= 0) {
            return 1f
        }
        val maxScrollLeft = computeMaxScrollLeft(parentWidthPx, miniWidthPx, marginHorizontalPx)
        val safeMargin = if (marginHorizontalPx.isFinite()) marginHorizontalPx.coerceAtLeast(0f) else 0f
        val overhangPx = max(
            translationX - safeMargin,
            (maxScrollLeft - safeMargin) - translationX
        ).coerceAtLeast(0f)
        if (overhangPx <= 0f) return 1f
        val fraction = (overhangPx / miniWidthPx.toFloat()).coerceIn(0f, 1f)
        return (1f - fraction * (1f - MIN_DRAG_ALPHA)).coerceIn(MIN_DRAG_ALPHA, 1f)
    }

    /**
     * Decides whether releasing a mini-player drag should dismiss it off-screen or snap it back.
     * Always snaps when swipe-to-close is disabled, gesture was cancelled, or layout size is invalid.
     */
    fun evaluateRelease(
        translationX: Float,
        velocityX: Float,
        parentWidthPx: Int,
        miniWidthPx: Int,
        marginHorizontalPx: Float,
        density: Float,
        swipeToCloseEnabled: Boolean,
        isCancelled: Boolean = false
    ): ReleaseAction {
        val snapTarget = computeSnapTargetX(translationX, parentWidthPx, miniWidthPx, marginHorizontalPx)
        if (!swipeToCloseEnabled || isCancelled || parentWidthPx <= 0 || miniWidthPx <= 0) {
            return ReleaseAction.Snap(snapTarget)
        }

        val safeX = if (translationX.isFinite()) translationX else 0f
        val safeVx = if (velocityX.isFinite()) velocityX else 0f
        val safeMargin = if (marginHorizontalPx.isFinite()) marginHorizontalPx.coerceAtLeast(0f) else 0f
        val maxScrollLeft = computeMaxScrollLeft(parentWidthPx, miniWidthPx, safeMargin)
        val overhangThreshold = miniWidthPx * DISMISS_EDGE_OVERHANG_FRACTION
        val velocityThreshold = dismissFlingVelocityPxPerSec(density)
        val midpoint = maxScrollLeft / 2f

        val rightOverhangThreshold = safeMargin + overhangThreshold
        val leftOverhangThreshold = maxScrollLeft - safeMargin - overhangThreshold

        val dismissRightByPosition = safeX >= rightOverhangThreshold
        val dismissLeftByPosition = safeX <= leftOverhangThreshold
        // Fast outward fling only dismisses when released on that side of the screen midpoint,
        // so flinging left from the right edge (or right from the left edge) cleanly snaps across.
        val dismissRightByFling = safeVx >= velocityThreshold && safeX >= midpoint
        val dismissLeftByFling = safeVx <= -velocityThreshold && safeX <= midpoint

        return when {
            dismissRightByPosition || dismissRightByFling -> ReleaseAction.Dismiss(
                direction = DismissDirection.RIGHT,
                exitTranslationX = computeRightExitTranslationX(miniWidthPx, safeMargin)
            )
            dismissLeftByPosition || dismissLeftByFling -> ReleaseAction.Dismiss(
                direction = DismissDirection.LEFT,
                exitTranslationX = computeLeftExitTranslationX(parentWidthPx, miniWidthPx, safeMargin)
            )
            else -> ReleaseAction.Snap(snapTarget)
        }
    }

    /**
     * Convenience predicate matching evaluateRelease(...) is ReleaseAction.Dismiss.
     */
    fun shouldDismiss(
        translationX: Float,
        velocityX: Float,
        parentWidthPx: Int,
        miniWidthPx: Int,
        marginHorizontalPx: Float,
        density: Float,
        swipeToCloseEnabled: Boolean,
        isCancelled: Boolean = false
    ): Boolean = evaluateRelease(
        translationX = translationX,
        velocityX = velocityX,
        parentWidthPx = parentWidthPx,
        miniWidthPx = miniWidthPx,
        marginHorizontalPx = marginHorizontalPx,
        density = density,
        swipeToCloseEnabled = swipeToCloseEnabled,
        isCancelled = isCancelled
    ) is ReleaseAction.Dismiss

    /**
     * Decides whether minimizing the main player should enter the in-app mini-player
     * or close playback completely (for NO_MINI_PLAYER, offline streams, or active feeds).
     */
    fun resolveMinimizeAction(
        noMiniPlayerEnabled: Boolean,
        isStreamActive: Boolean,
        isFeedActive: Boolean = false
    ): MinimizeAction {
        return if (noMiniPlayerEnabled || !isStreamActive || isFeedActive) {
            MinimizeAction.CLOSE_PLAYER
        } else {
            MinimizeAction.ENTER_MINI_PLAYER
        }
    }

    fun canEnterMiniPlayer(
        noMiniPlayerEnabled: Boolean,
        isStreamActive: Boolean,
        isFeedActive: Boolean = false
    ): Boolean = resolveMinimizeAction(
        noMiniPlayerEnabled = noMiniPlayerEnabled,
        isStreamActive = isStreamActive,
        isFeedActive = isFeedActive
    ) == MinimizeAction.ENTER_MINI_PLAYER
}

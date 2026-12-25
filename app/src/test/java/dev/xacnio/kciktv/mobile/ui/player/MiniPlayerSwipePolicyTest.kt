package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerSwipePolicyTest {

    // 3x density phone: 1080px wide, 200dp (600px) mini player, 16dp (48px) horizontal margins
    // Resting right = 0f, resting left = -(1080 - 600 - 96) = -384f, midpoint = -192f
    private val parentWidth = 1080
    private val miniWidth = 600
    private val margin = 48f
    private val density = 3f
    private val maxScrollLeft = -384f

    @Test
    fun computeMaxScrollLeft_handlesNormalOversizedAndInvalidDimensions() {
        assertEquals(maxScrollLeft, MiniPlayerSwipePolicy.computeMaxScrollLeft(parentWidth, miniWidth, margin), 0.01f)
        // Mini-player wider than remaining space clamps cleanly to 0f (no inverted range)
        assertEquals(0f, MiniPlayerSwipePolicy.computeMaxScrollLeft(500, 600, 48f), 0.01f)
        assertEquals(0f, MiniPlayerSwipePolicy.computeMaxScrollLeft(0, miniWidth, margin), 0.01f)
        assertEquals(0f, MiniPlayerSwipePolicy.computeMaxScrollLeft(parentWidth, -10, margin), 0.01f)
        assertEquals(
            -(parentWidth - miniWidth).toFloat(),
            MiniPlayerSwipePolicy.computeMaxScrollLeft(parentWidth, miniWidth, -20f),
            0.01f
        )
    }

    @Test
    fun computeBoundedTranslationX_clampsStrictlyWhenSwipeToCloseDisabled() {
        assertEquals(
            0f,
            MiniPlayerSwipePolicy.computeBoundedTranslationX(250f, parentWidth, miniWidth, margin, swipeToCloseEnabled = false),
            0.01f
        )
        assertEquals(
            maxScrollLeft,
            MiniPlayerSwipePolicy.computeBoundedTranslationX(-700f, parentWidth, miniWidth, margin, swipeToCloseEnabled = false),
            0.01f
        )
        assertEquals(
            -120f,
            MiniPlayerSwipePolicy.computeBoundedTranslationX(-120f, parentWidth, miniWidth, margin, swipeToCloseEnabled = false),
            0.01f
        )
    }

    @Test
    fun computeBoundedTranslationX_allowsOverdragBeyondEdgesWhenEnabled() {
        val overdrag = miniWidth * MiniPlayerSwipePolicy.SWIPE_OVERDRAG_LIMIT_FRACTION // 510px
        val expectedMax = margin + overdrag // 558f
        val expectedMin = maxScrollLeft - margin - overdrag // -942f

        assertEquals(
            250f,
            MiniPlayerSwipePolicy.computeBoundedTranslationX(250f, parentWidth, miniWidth, margin, swipeToCloseEnabled = true),
            0.01f
        )
        assertEquals(
            expectedMax,
            MiniPlayerSwipePolicy.computeBoundedTranslationX(999f, parentWidth, miniWidth, margin, swipeToCloseEnabled = true),
            0.01f
        )
        assertEquals(
            expectedMin,
            MiniPlayerSwipePolicy.computeBoundedTranslationX(-1500f, parentWidth, miniWidth, margin, swipeToCloseEnabled = true),
            0.01f
        )
        assertEquals(
            0f,
            MiniPlayerSwipePolicy.computeBoundedTranslationX(Float.NaN, parentWidth, miniWidth, margin, swipeToCloseEnabled = true),
            0.01f
        )
    }

    @Test
    fun computeDragAlpha_opaqueInsideScreenFadesPastEdgeDownToMinAlpha() {
        assertEquals(1f, MiniPlayerSwipePolicy.computeDragAlpha(200f, parentWidth, miniWidth, margin, swipeToCloseEnabled = false), 0.01f)
        assertEquals(1f, MiniPlayerSwipePolicy.computeDragAlpha(0f, parentWidth, miniWidth, margin, swipeToCloseEnabled = true), 0.01f)
        // Still inside margin (physical right edge is at +48f)
        assertEquals(1f, MiniPlayerSwipePolicy.computeDragAlpha(48f, parentWidth, miniWidth, margin, swipeToCloseEnabled = true), 0.01f)
        // Half a mini-width past the right edge: midpoint between 1.0 and MIN_DRAG_ALPHA (0.25) = 0.625
        val halfPastRight = margin + miniWidth * 0.5f
        assertEquals(0.625f, MiniPlayerSwipePolicy.computeDragAlpha(halfPastRight, parentWidth, miniWidth, margin, swipeToCloseEnabled = true), 0.01f)
        // Past the left edge by a full mini-width or more clamps to MIN_DRAG_ALPHA
        val farPastLeft = maxScrollLeft - margin - miniWidth * 1.5f
        assertEquals(
            MiniPlayerSwipePolicy.MIN_DRAG_ALPHA,
            MiniPlayerSwipePolicy.computeDragAlpha(farPastLeft, parentWidth, miniWidth, margin, swipeToCloseEnabled = true),
            0.01f
        )
    }

    @Test
    fun evaluateRelease_alwaysSnapsWhenDisabledOrCancelled() {
        val disabledAction = MiniPlayerSwipePolicy.evaluateRelease(
            translationX = 400f,
            velocityX = 5000f,
            parentWidthPx = parentWidth,
            miniWidthPx = miniWidth,
            marginHorizontalPx = margin,
            density = density,
            swipeToCloseEnabled = false
        )
        assertEquals(MiniPlayerSwipePolicy.ReleaseAction.Snap(0f), disabledAction)

        val cancelledAction = MiniPlayerSwipePolicy.evaluateRelease(
            translationX = maxScrollLeft - 400f,
            velocityX = -5000f,
            parentWidthPx = parentWidth,
            miniWidthPx = miniWidth,
            marginHorizontalPx = margin,
            density = density,
            swipeToCloseEnabled = true,
            isCancelled = true
        )
        assertEquals(MiniPlayerSwipePolicy.ReleaseAction.Snap(maxScrollLeft), cancelledAction)
    }

    @Test
    fun evaluateRelease_dismissesOnRightAndLeftEdgeOverhangAt35Percent() {
        val overhang = miniWidth * MiniPlayerSwipePolicy.DISMISS_EDGE_OVERHANG_FRACTION // 210px
        val rightThreshold = margin + overhang // 258f
        val leftThreshold = maxScrollLeft - margin - overhang // -642f

        // Just under threshold snaps back
        assertFalse(
            MiniPlayerSwipePolicy.shouldDismiss(
                translationX = rightThreshold - 1f,
                velocityX = 0f,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
        assertFalse(
            MiniPlayerSwipePolicy.shouldDismiss(
                translationX = leftThreshold + 1f,
                velocityX = 0f,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )

        // At exact threshold dismisses cleanly off-screen
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Dismiss(
                direction = MiniPlayerSwipePolicy.DismissDirection.RIGHT,
                exitTranslationX = margin + miniWidth
            ),
            MiniPlayerSwipePolicy.evaluateRelease(
                translationX = rightThreshold,
                velocityX = 0f,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Dismiss(
                direction = MiniPlayerSwipePolicy.DismissDirection.LEFT,
                exitTranslationX = maxScrollLeft - margin - miniWidth
            ),
            MiniPlayerSwipePolicy.evaluateRelease(
                translationX = leftThreshold,
                velocityX = 0f,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
    }

    @Test
    fun evaluateRelease_dismissesOnOutwardFlingOnlyFromMatchingSideOfMidpoint() {
        val thresholdVx = MiniPlayerSwipePolicy.dismissFlingVelocityPxPerSec(density) // 2250 px/s

        // Fling slightly below threshold snaps
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Snap(0f),
            MiniPlayerSwipePolicy.evaluateRelease(
                translationX = 0f,
                velocityX = thresholdVx - 1f,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
        // Fast fling right from right resting anchor dismisses right
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Dismiss(
                direction = MiniPlayerSwipePolicy.DismissDirection.RIGHT,
                exitTranslationX = margin + miniWidth
            ),
            MiniPlayerSwipePolicy.evaluateRelease(
                translationX = 0f,
                velocityX = thresholdVx,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
        // Fast fling left from left resting anchor dismisses left
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Dismiss(
                direction = MiniPlayerSwipePolicy.DismissDirection.LEFT,
                exitTranslationX = maxScrollLeft - margin - miniWidth
            ),
            MiniPlayerSwipePolicy.evaluateRelease(
                translationX = maxScrollLeft,
                velocityX = -thresholdVx,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
        // Fast fling left from RIGHT edge snaps toward right/left without accidentally closing
        assertFalse(
            MiniPlayerSwipePolicy.shouldDismiss(
                translationX = 0f,
                velocityX = -thresholdVx * 2f,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
        // Fast fling right from LEFT edge snaps without accidentally closing
        assertFalse(
            MiniPlayerSwipePolicy.shouldDismiss(
                translationX = maxScrollLeft,
                velocityX = thresholdVx * 2f,
                parentWidthPx = parentWidth,
                miniWidthPx = miniWidth,
                marginHorizontalPx = margin,
                density = density,
                swipeToCloseEnabled = true
            )
        )
    }

    @Test
    fun evaluateRelease_fullWidthMiniPlayerAllowsBothFlingDirectionsAndHandlesInvalidInputs() {
        val narrowParent = 500
        val vThreshold = MiniPlayerSwipePolicy.dismissFlingVelocityPxPerSec(1f)
        assertEquals(
            MiniPlayerSwipePolicy.DismissDirection.RIGHT,
            (MiniPlayerSwipePolicy.evaluateRelease(0f, vThreshold, narrowParent, miniWidth, margin, 0f, true)
                as MiniPlayerSwipePolicy.ReleaseAction.Dismiss).direction
        )
        assertEquals(
            MiniPlayerSwipePolicy.DismissDirection.LEFT,
            (MiniPlayerSwipePolicy.evaluateRelease(0f, -vThreshold, narrowParent, miniWidth, margin, Float.NaN, true)
                as MiniPlayerSwipePolicy.ReleaseAction.Dismiss).direction
        )
        // Invalid floats or zero widths never crash or falsely dismiss
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Snap(0f),
            MiniPlayerSwipePolicy.evaluateRelease(Float.POSITIVE_INFINITY, Float.NaN, parentWidth, miniWidth, margin, density, true)
        )
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Snap(0f),
            MiniPlayerSwipePolicy.evaluateRelease(500f, 5000f, 0, miniWidth, margin, density, true)
        )
        assertEquals(
            MiniPlayerSwipePolicy.ReleaseAction.Snap(0f),
            MiniPlayerSwipePolicy.evaluateRelease(500f, 5000f, parentWidth, 0, margin, density, true)
        )
    }

    @Test
    fun resolveMinimizeAction_respectsNoMiniPlayerOfflineAndFeedFlags() {
        assertEquals(
            MiniPlayerSwipePolicy.MinimizeAction.ENTER_MINI_PLAYER,
            MiniPlayerSwipePolicy.resolveMinimizeAction(noMiniPlayerEnabled = false, isStreamActive = true, isFeedActive = false)
        )
        assertTrue(MiniPlayerSwipePolicy.canEnterMiniPlayer(noMiniPlayerEnabled = false, isStreamActive = true))

        assertEquals(
            MiniPlayerSwipePolicy.MinimizeAction.CLOSE_PLAYER,
            MiniPlayerSwipePolicy.resolveMinimizeAction(noMiniPlayerEnabled = true, isStreamActive = true, isFeedActive = false)
        )
        assertFalse(MiniPlayerSwipePolicy.canEnterMiniPlayer(noMiniPlayerEnabled = true, isStreamActive = true))

        assertEquals(
            MiniPlayerSwipePolicy.MinimizeAction.CLOSE_PLAYER,
            MiniPlayerSwipePolicy.resolveMinimizeAction(noMiniPlayerEnabled = false, isStreamActive = false, isFeedActive = false)
        )
        assertEquals(
            MiniPlayerSwipePolicy.MinimizeAction.CLOSE_PLAYER,
            MiniPlayerSwipePolicy.resolveMinimizeAction(noMiniPlayerEnabled = false, isStreamActive = true, isFeedActive = true)
        )
    }
}

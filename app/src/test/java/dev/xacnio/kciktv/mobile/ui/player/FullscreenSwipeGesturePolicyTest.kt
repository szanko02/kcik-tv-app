package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenSwipeGesturePolicyTest {

    @Test
    fun normalizeMode_handlesKnownValuesCaseInsensitiveAndFallsBackToAll() {
        assertEquals(FullscreenSwipeGesturePolicy.MODE_ALL, FullscreenSwipeGesturePolicy.normalizeMode("all"))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_ALL, FullscreenSwipeGesturePolicy.normalizeMode(" ALL "))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP, FullscreenSwipeGesturePolicy.normalizeMode("ignore_top"))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP, FullscreenSwipeGesturePolicy.normalizeMode("IGNORE_TOP"))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_OFF, FullscreenSwipeGesturePolicy.normalizeMode("off"))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_OFF, FullscreenSwipeGesturePolicy.normalizeMode(" Off "))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_ALL, FullscreenSwipeGesturePolicy.normalizeMode(null))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_ALL, FullscreenSwipeGesturePolicy.normalizeMode(""))
        assertEquals(FullscreenSwipeGesturePolicy.MODE_ALL, FullscreenSwipeGesturePolicy.normalizeMode("unknown"))
    }

    @Test
    fun computeSystemTopGuardPx_usesMaxOf48dpStatusBarAndCutout() {
        // 3x density -> 48dp = 144px; larger than 90px status bar & 0 cutout
        assertEquals(
            144f,
            FullscreenSwipeGesturePolicy.computeSystemTopGuardPx(
                density = 3f,
                statusBarTopInsetPx = 90,
                cutoutTopInsetPx = 0
            ),
            0.01f
        )
        // Taller cutout (165px) overrides 48dp (144px)
        assertEquals(
            165f,
            FullscreenSwipeGesturePolicy.computeSystemTopGuardPx(
                density = 3f,
                statusBarTopInsetPx = 90,
                cutoutTopInsetPx = 165
            ),
            0.01f
        )
        // Invalid density / negative insets fall back safely
        assertEquals(
            48f,
            FullscreenSwipeGesturePolicy.computeSystemTopGuardPx(
                density = 0f,
                statusBarTopInsetPx = -10,
                cutoutTopInsetPx = -5
            ),
            0.01f
        )
    }

    @Test
    fun computeTopExclusionPx_ignoreTopUsesMaxOf120dpAnd35PercentHeight() {
        // density = 3f -> 120dp = 360px. screenHeight = 1080 -> 35% = 378px (> 360px)
        assertEquals(
            378f,
            FullscreenSwipeGesturePolicy.computeTopExclusionPx(
                mode = FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 90,
                cutoutTopInsetPx = 0
            ),
            0.01f
        )
        // Short landscape window: screenHeight = 800 -> 35% = 280px, 120dp@3x = 360px (> 280px)
        assertEquals(
            360f,
            FullscreenSwipeGesturePolicy.computeTopExclusionPx(
                mode = FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP,
                density = 3f,
                screenHeightPx = 800,
                statusBarTopInsetPx = 90,
                cutoutTopInsetPx = 0
            ),
            0.01f
        )
        // screenHeight <= 0 still safely enforces 120dp
        assertEquals(
            360f,
            FullscreenSwipeGesturePolicy.computeTopExclusionPx(
                mode = FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP,
                density = 3f,
                screenHeightPx = 0,
                statusBarTopInsetPx = 0,
                cutoutTopInsetPx = 0
            ),
            0.01f
        )
    }

    @Test
    fun shouldExitOnScroll_enforcesSystemTopGuardInAllMode() {
        // density = 3f -> systemTopGuard = 144px, scrollThreshold = 56dp = 168px
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnScroll(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 143f,
                deltaX = 0f,
                deltaY = 200f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        assertTrue(
            FullscreenSwipeGesturePolicy.shouldExitOnScroll(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 144f,
                deltaX = 0f,
                deltaY = 168f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
    }

    @Test
    fun shouldExitOnScroll_requiresDpScaled56dpThresholdNotRaw50px() {
        // At 3x density, 100px is only ~33dp (< 56dp = 168px), so must NOT exit
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnScroll(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 300f,
                deltaX = 0f,
                deltaY = 100f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
    }

    @Test
    fun shouldExitOnScrollAndFling_respectIgnoreTop35PercentExclusion() {
        // screenHeight = 1080, density = 3f -> ignoreTop = 378px
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnScroll(
                mode = FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP,
                startRawY = 350f,
                deltaX = 0f,
                deltaY = 220f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnFling(
                mode = FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP,
                startRawY = 350f,
                deltaX = 0f,
                deltaY = 250f,
                velocityY = 1200f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        assertTrue(
            FullscreenSwipeGesturePolicy.shouldExitOnFling(
                mode = FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP,
                startRawY = 378f,
                deltaX = 0f,
                deltaY = 216f, // 72dp * 3
                velocityY = 1200f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
    }

    @Test
    fun shouldExitOnScrollAndFling_disabledInOffModeAndBlockedStates() {
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnScroll(
                mode = FullscreenSwipeGesturePolicy.MODE_OFF,
                startRawY = 500f,
                deltaX = 0f,
                deltaY = 300f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnFling(
                mode = FullscreenSwipeGesturePolicy.MODE_OFF,
                startRawY = 500f,
                deltaX = 0f,
                deltaY = 300f,
                velocityY = 1500f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        // Theatre mode blocked
        assertFalse(
            FullscreenSwipeGesturePolicy.canStartSwipeDownExit(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 500f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = true,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        // Side chat touch blocked
        assertFalse(
            FullscreenSwipeGesturePolicy.canStartSwipeDownExit(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 500f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = true,
                isZoomed = false
            )
        )
        // Zoomed blocked
        assertFalse(
            FullscreenSwipeGesturePolicy.canStartSwipeDownExit(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 500f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = true
            )
        )
        // Negative rawY blocked
        assertFalse(
            FullscreenSwipeGesturePolicy.canStartSwipeDownExit(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = -1f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
    }

    @Test
    fun shouldExitOnFling_requires72dpAndMinVelocityAndVerticalDominance() {
        // 71dp (< 72dp = 216px) fails
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnFling(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 300f,
                deltaX = 0f,
                deltaY = 215f,
                velocityY = 1000f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        // Low velocity fails
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnFling(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 300f,
                deltaX = 0f,
                deltaY = 250f,
                velocityY = 90f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
        // Horizontal dominance fails
        assertFalse(
            FullscreenSwipeGesturePolicy.shouldExitOnFling(
                mode = FullscreenSwipeGesturePolicy.MODE_ALL,
                startRawY = 300f,
                deltaX = 300f,
                deltaY = 250f,
                velocityY = 1000f,
                density = 3f,
                screenHeightPx = 1080,
                statusBarTopInsetPx = 80,
                cutoutTopInsetPx = 0,
                isFullscreen = true,
                isTheatreMode = false,
                isTouchOnSideChat = false,
                isZoomed = false
            )
        )
    }
}

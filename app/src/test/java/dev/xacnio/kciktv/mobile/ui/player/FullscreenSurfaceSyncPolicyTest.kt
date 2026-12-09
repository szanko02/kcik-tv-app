package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenSurfaceSyncPolicyTest {

    @Test
    fun shouldRunFullscreenLayoutTransition_neverRunsOnConfigChangeAutoRotate() {
        // Phone physical Portrait -> Landscape auto-rotate: configuration.orientation is already
        // ORIENTATION_LANDSCAPE when onConfigurationChanged posts enterFullscreen(fromConfigChange = true).
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = true,
                fromConfigChange = true,
                isTablet = false,
                isCurrentlyLandscape = true
            )
        )
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = true,
                fromConfigChange = true,
                isTablet = true,
                isCurrentlyLandscape = true
            )
        )
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = true,
                fromConfigChange = true,
                isTablet = false,
                isCurrentlyLandscape = false
            )
        )
    }

    @Test
    fun shouldRunFullscreenLayoutTransition_neverRunsWhenPhonePortraitButtonTapped() {
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = true,
                fromConfigChange = false,
                isTablet = false,
                isCurrentlyLandscape = false
            )
        )
    }

    @Test
    fun shouldRunFullscreenLayoutTransition_runsOnlyForManualInPlaceTabletOrLandscapeTransitions() {
        // Tablet manual fullscreen toggle
        assertTrue(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = true,
                fromConfigChange = false,
                isTablet = true,
                isCurrentlyLandscape = false
            )
        )
        assertTrue(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = true,
                fromConfigChange = false,
                isTablet = true,
                isCurrentlyLandscape = true
            )
        )
        // Phone already in landscape (e.g. multi-window or split) manually entering fullscreen
        assertTrue(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = true,
                fromConfigChange = false,
                isTablet = false,
                isCurrentlyLandscape = true
            )
        )
        // PiP expand explicitly disables animation
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldRunFullscreenLayoutTransition(
                animate = false,
                fromConfigChange = false,
                isTablet = true,
                isCurrentlyLandscape = true
            )
        )
    }

    @Test
    fun computeExpectedIvsSurfaceSize_matchesIvs152BytecodeForFitFillZoom() {
        // Portrait 16:9 box (1080x607) playing 1920x1080 stream in FIT -> 1079x607
        assertEquals(
            1079 to 607,
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 1080,
                parentHeight = 607,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )

        // Fullscreen landscape (2400x1080) playing 1920x1080 stream:
        // FIT -> pillarboxed 1920x1080 (100% height)
        assertEquals(
            1920 to 1080,
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 2400,
                parentHeight = 1080,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )
        // FILL (IVS aspect-preserving center-crop) -> 2400x1350
        assertEquals(
            2400 to 1350,
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 2400,
                parentHeight = 1080,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FILL"
            )
        )
        // ZOOM (IVS viewport fill) -> 2400x1080
        assertEquals(
            2400 to 1080,
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 2400,
                parentHeight = 1080,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "ZOOM"
            )
        )

        // Vertical 9:16 stream (1080x1920) in landscape 2400x1080 FIT -> 607x1080
        assertEquals(
            607 to 1080,
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 2400,
                parentHeight = 1080,
                videoWidth = 1080,
                videoHeight = 1920,
                resizeModeName = "fit"
            )
        )

        // Ultrawide 21:9 stream (2560x1080) in 1920x1080 FIT -> letterboxed 1920x810
        assertEquals(
            1920 to 810,
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 1920,
                parentHeight = 1080,
                videoWidth = 2560,
                videoHeight = 1080,
                resizeModeName = null
            )
        )

        // Invalid non-positive dimensions return null
        assertNull(
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 0,
                parentHeight = 1080,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )
        assertNull(
            FullscreenSurfaceSyncPolicy.computeExpectedIvsSurfaceSize(
                parentWidth = 2400,
                parentHeight = 1080,
                videoWidth = 0,
                videoHeight = 0,
                resizeModeName = "FIT"
            )
        )
    }

    @Test
    fun shouldForceSurfaceRelayout_detectsStuckPortraitSurfaceInLandscapeViewportAndStopsOnceSynced() {
        // 1. Viewport bounds change from Portrait (1080x607) -> Landscape (2400x1080): must sync
        assertTrue(
            FullscreenSurfaceSyncPolicy.shouldForceSurfaceRelayout(
                isInPip = false,
                oldWidth = 1080,
                oldHeight = 607,
                newWidth = 2400,
                newHeight = 1080,
                surfaceLpWidth = 1079,
                surfaceLpHeight = 607,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )

        // 2. Exact user bug scenario: PlayerView is already 2400x1080 (old == new),
        //    but inner SurfaceView is stuck at portrait 1079x607 -> must force relayout!
        assertTrue(
            FullscreenSurfaceSyncPolicy.shouldForceSurfaceRelayout(
                isInPip = false,
                oldWidth = 2400,
                oldHeight = 1080,
                newWidth = 2400,
                newHeight = 1080,
                surfaceLpWidth = 1079,
                surfaceLpHeight = 607,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )

        // 3. Once SurfaceView is synced to 1920x1080 (or within <=2px rounding tolerance)
        //    and viewport is unchanged (2400x1080 -> 2400x1080) -> returns false (zero layout loop!)
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldForceSurfaceRelayout(
                isInPip = false,
                oldWidth = 2400,
                oldHeight = 1080,
                newWidth = 2400,
                newHeight = 1080,
                surfaceLpWidth = 1920,
                surfaceLpHeight = 1080,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldForceSurfaceRelayout(
                isInPip = false,
                oldWidth = 2400,
                oldHeight = 1080,
                newWidth = 2400,
                newHeight = 1080,
                surfaceLpWidth = 1919,
                surfaceLpHeight = 1080,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )

        // 4. MATCH_PARENT (-1) before first video frame with unchanged viewport -> false
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldForceSurfaceRelayout(
                isInPip = false,
                oldWidth = 2400,
                oldHeight = 1080,
                newWidth = 2400,
                newHeight = 1080,
                surfaceLpWidth = -1,
                surfaceLpHeight = -1,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )

        // 5. PiP mode ALWAYS returns false so PiP MATCH_PARENT BLAST sync is never touched
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldForceSurfaceRelayout(
                isInPip = true,
                oldWidth = 2400,
                oldHeight = 1080,
                newWidth = 440,
                newHeight = 248,
                surfaceLpWidth = -1,
                surfaceLpHeight = -1,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )

        // 6. Non-positive viewport dimensions return false
        assertFalse(
            FullscreenSurfaceSyncPolicy.shouldForceSurfaceRelayout(
                isInPip = false,
                oldWidth = 1080,
                oldHeight = 607,
                newWidth = 0,
                newHeight = 0,
                surfaceLpWidth = 1079,
                surfaceLpHeight = 607,
                videoWidth = 1920,
                videoHeight = 1080,
                resizeModeName = "FIT"
            )
        )
    }
}

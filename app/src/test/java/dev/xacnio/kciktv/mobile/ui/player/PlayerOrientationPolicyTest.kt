package dev.xacnio.kciktv.mobile.ui.player

import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.MODE_FULL_SENSOR
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.MODE_LANDSCAPE_FLIP
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.MODE_OFF
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.ORIENTATION_LANDSCAPE
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.ORIENTATION_PORTRAIT
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.ORIENTATION_SENSOR
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.ORIENTATION_SENSOR_LANDSCAPE
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.ORIENTATION_UNSPECIFIED
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.ORIENTATION_USER
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy.OrientationLockMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOrientationPolicyTest {

    @Test
    fun normalizeMode_handlesValidInvalidAndMixedCaseValues() {
        assertEquals(MODE_OFF, PlayerOrientationPolicy.normalizeMode("off"))
        assertEquals(MODE_OFF, PlayerOrientationPolicy.normalizeMode(" OFF "))
        assertEquals(MODE_LANDSCAPE_FLIP, PlayerOrientationPolicy.normalizeMode("landscape_flip"))
        assertEquals(MODE_FULL_SENSOR, PlayerOrientationPolicy.normalizeMode("full_sensor"))
        assertEquals(MODE_FULL_SENSOR, PlayerOrientationPolicy.normalizeMode("FULL_SENSOR"))
        assertEquals(MODE_LANDSCAPE_FLIP, PlayerOrientationPolicy.normalizeMode(null))
        assertEquals(MODE_LANDSCAPE_FLIP, PlayerOrientationPolicy.normalizeMode(""))
        assertEquals(MODE_LANDSCAPE_FLIP, PlayerOrientationPolicy.normalizeMode("unknown"))
    }

    @Test
    fun isAutoRotateEffective_respectsSystemAndFullSensorVisibility() {
        assertTrue(PlayerOrientationPolicy.isAutoRotateEffective(MODE_OFF, systemAutoRotate = true, isPlayerVisible = false))
        assertTrue(PlayerOrientationPolicy.isAutoRotateEffective(MODE_LANDSCAPE_FLIP, systemAutoRotate = true, isPlayerVisible = true))
        assertFalse(PlayerOrientationPolicy.isAutoRotateEffective(MODE_OFF, systemAutoRotate = false, isPlayerVisible = true))
        assertFalse(PlayerOrientationPolicy.isAutoRotateEffective(MODE_LANDSCAPE_FLIP, systemAutoRotate = false, isPlayerVisible = true))
        assertFalse(PlayerOrientationPolicy.isAutoRotateEffective(MODE_FULL_SENSOR, systemAutoRotate = false, isPlayerVisible = false))
        assertTrue(PlayerOrientationPolicy.isAutoRotateEffective(MODE_FULL_SENSOR, systemAutoRotate = false, isPlayerVisible = true))
    }

    @Test
    fun resolveRequestedOrientation_tvAlwaysUnspecified() {
        val modes = listOf(MODE_OFF, MODE_LANDSCAPE_FLIP, MODE_FULL_SENSOR)
        val locks = OrientationLockMode.values()
        for (mode in modes) {
            for (lock in locks) {
                for (autoRotate in listOf(false, true)) {
                    for (fullscreen in listOf(false, true)) {
                        assertEquals(
                            ORIENTATION_UNSPECIFIED,
                            PlayerOrientationPolicy.resolveRequestedOrientation(
                                mode = mode,
                                systemAutoRotate = autoRotate,
                                isFullscreen = fullscreen,
                                isTheatreMode = false,
                                isPlayerVisible = true,
                                isTablet = false,
                                isTv = true,
                                lockMode = lock
                            )
                        )
                    }
                }
            }
        }
    }

    @Test
    fun resolveRequestedOrientation_followSystem_systemAutoRotateOn() {
        // MODE_OFF + system auto-rotate ON -> USER in both portrait & fullscreen
        assertEquals(
            ORIENTATION_USER,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_OFF,
                systemAutoRotate = true,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
        assertEquals(
            ORIENTATION_USER,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_OFF,
                systemAutoRotate = true,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // MODE_LANDSCAPE_FLIP + system auto-rotate ON -> USER in both portrait & fullscreen
        assertEquals(
            ORIENTATION_USER,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_LANDSCAPE_FLIP,
                systemAutoRotate = true,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
        assertEquals(
            ORIENTATION_USER,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_LANDSCAPE_FLIP,
                systemAutoRotate = true,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // MODE_FULL_SENSOR + player visible -> SENSOR; when player hidden -> USER
        assertEquals(
            ORIENTATION_SENSOR,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_FULL_SENSOR,
                systemAutoRotate = true,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
        assertEquals(
            ORIENTATION_USER,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_FULL_SENSOR,
                systemAutoRotate = true,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = false,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
    }

    @Test
    fun resolveRequestedOrientation_followSystem_systemAutoRotateOff_phoneAndTablet() {
        // MODE_OFF, portrait -> phone PORTRAIT, tablet UNSPECIFIED
        assertEquals(
            ORIENTATION_PORTRAIT,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_OFF,
                systemAutoRotate = false,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
        assertEquals(
            ORIENTATION_UNSPECIFIED,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_OFF,
                systemAutoRotate = false,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = true,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // MODE_OFF, fullscreen (non-theatre) -> LANDSCAPE
        assertEquals(
            ORIENTATION_LANDSCAPE,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_OFF,
                systemAutoRotate = false,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // MODE_LANDSCAPE_FLIP, portrait -> phone PORTRAIT, tablet UNSPECIFIED
        assertEquals(
            ORIENTATION_PORTRAIT,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_LANDSCAPE_FLIP,
                systemAutoRotate = false,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
        assertEquals(
            ORIENTATION_UNSPECIFIED,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_LANDSCAPE_FLIP,
                systemAutoRotate = false,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = true,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // MODE_LANDSCAPE_FLIP, fullscreen (non-theatre) -> SENSOR_LANDSCAPE
        assertEquals(
            ORIENTATION_SENSOR_LANDSCAPE,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_LANDSCAPE_FLIP,
                systemAutoRotate = false,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // Theatre mode should not force landscape even if isFullscreen is true
        assertEquals(
            ORIENTATION_UNSPECIFIED,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_LANDSCAPE_FLIP,
                systemAutoRotate = false,
                isFullscreen = true,
                isTheatreMode = true,
                isPlayerVisible = true,
                isTablet = true,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // MODE_FULL_SENSOR with systemAutoRotate OFF & player visible -> SENSOR in portrait & fullscreen
        assertEquals(
            ORIENTATION_SENSOR,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_FULL_SENSOR,
                systemAutoRotate = false,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
        assertEquals(
            ORIENTATION_SENSOR,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_FULL_SENSOR,
                systemAutoRotate = false,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )

        // MODE_FULL_SENSOR with systemAutoRotate OFF & player hidden -> PORTRAIT on phone / UNSPECIFIED on tablet
        assertEquals(
            ORIENTATION_PORTRAIT,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_FULL_SENSOR,
                systemAutoRotate = false,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = false,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
        assertEquals(
            ORIENTATION_UNSPECIFIED,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_FULL_SENSOR,
                systemAutoRotate = false,
                isFullscreen = false,
                isTheatreMode = false,
                isPlayerVisible = false,
                isTablet = true,
                isTv = false,
                lockMode = OrientationLockMode.FOLLOW_SYSTEM
            )
        )
    }

    @Test
    fun resolveRequestedOrientation_manualLockModes() {
        // MANUAL_LANDSCAPE_UNTIL_ALIGNED
        assertEquals(
            ORIENTATION_LANDSCAPE,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_OFF,
                systemAutoRotate = false,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED
            )
        )
        assertEquals(
            ORIENTATION_SENSOR_LANDSCAPE,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_OFF,
                systemAutoRotate = true,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED
            )
        )
        assertEquals(
            ORIENTATION_SENSOR_LANDSCAPE,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_LANDSCAPE_FLIP,
                systemAutoRotate = false,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED
            )
        )
        assertEquals(
            ORIENTATION_SENSOR_LANDSCAPE,
            PlayerOrientationPolicy.resolveRequestedOrientation(
                mode = MODE_FULL_SENSOR,
                systemAutoRotate = false,
                isFullscreen = true,
                isTheatreMode = false,
                isPlayerVisible = true,
                isTablet = false,
                isTv = false,
                lockMode = OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED
            )
        )

        // MANUAL_PORTRAIT_UNTIL_ALIGNED
        for (mode in listOf(MODE_OFF, MODE_LANDSCAPE_FLIP, MODE_FULL_SENSOR)) {
            for (autoRotate in listOf(false, true)) {
                assertEquals(
                    ORIENTATION_PORTRAIT,
                    PlayerOrientationPolicy.resolveRequestedOrientation(
                        mode = mode,
                        systemAutoRotate = autoRotate,
                        isFullscreen = false,
                        isTheatreMode = false,
                        isPlayerVisible = true,
                        isTablet = false,
                        isTv = false,
                        lockMode = OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED
                    )
                )
            }
        }
    }

    @Test
    fun angleHelpers_hysteresisBandsAndUnknownAngles() {
        // Unknown / negative
        assertFalse(PlayerOrientationPolicy.isLandscapeAngle(-1))
        assertFalse(PlayerOrientationPolicy.isPortraitAngle(-1))
        assertFalse(PlayerOrientationPolicy.isLandscapeAngle(-45))
        assertFalse(PlayerOrientationPolicy.isPortraitAngle(-45))

        // Portrait bands: 0..30 and 330..359
        assertTrue(PlayerOrientationPolicy.isPortraitAngle(0))
        assertTrue(PlayerOrientationPolicy.isPortraitAngle(30))
        assertFalse(PlayerOrientationPolicy.isPortraitAngle(31))
        assertFalse(PlayerOrientationPolicy.isPortraitAngle(329))
        assertTrue(PlayerOrientationPolicy.isPortraitAngle(330))
        assertTrue(PlayerOrientationPolicy.isPortraitAngle(359))
        assertFalse(PlayerOrientationPolicy.isPortraitAngle(360))

        // Landscape bands: 60..120 and 240..300
        assertFalse(PlayerOrientationPolicy.isLandscapeAngle(59))
        assertTrue(PlayerOrientationPolicy.isLandscapeAngle(60))
        assertTrue(PlayerOrientationPolicy.isLandscapeAngle(90))
        assertTrue(PlayerOrientationPolicy.isLandscapeAngle(120))
        assertFalse(PlayerOrientationPolicy.isLandscapeAngle(121))
        assertFalse(PlayerOrientationPolicy.isLandscapeAngle(239))
        assertTrue(PlayerOrientationPolicy.isLandscapeAngle(240))
        assertTrue(PlayerOrientationPolicy.isLandscapeAngle(270))
        assertTrue(PlayerOrientationPolicy.isLandscapeAngle(300))
        assertFalse(PlayerOrientationPolicy.isLandscapeAngle(301))

        // Deadzones (e.g., 45, 180, 200, 315) are neither portrait nor landscape
        for (deadzoneAngle in listOf(45, 150, 180, 210, 315)) {
            assertFalse(PlayerOrientationPolicy.isPortraitAngle(deadzoneAngle))
            assertFalse(PlayerOrientationPolicy.isLandscapeAngle(deadzoneAngle))
        }
    }

    @Test
    fun shouldUnlock_matchesLockModeAndIgnoresUnknown() {
        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.FOLLOW_SYSTEM, 0))
        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.FOLLOW_SYSTEM, 90))

        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED, -1))
        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED, 0))
        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED, 45))
        assertTrue(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED, 90))
        assertTrue(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED, 270))

        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED, -1))
        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED, 90))
        assertFalse(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED, 315))
        assertTrue(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED, 0))
        assertTrue(PlayerOrientationPolicy.shouldUnlock(OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED, 350))
    }
}

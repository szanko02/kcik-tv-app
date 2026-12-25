package dev.xacnio.kciktv.mobile.ui.player

import dev.xacnio.kciktv.mobile.ui.player.PlayerBrightnessVolumeGesturePolicy.GestureZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerBrightnessVolumeGesturePolicyTest {

    @Test
    fun resolveZone_splitsLeft35BrightnessMiddle30NoneRight35Volume() {
        // width = 1000, height = 1000, density = 1f -> top=48, bottom=36, valid Y in [48, 964]
        assertEquals(
            GestureZone.BRIGHTNESS,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(0f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.BRIGHTNESS,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(349.9f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(350f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(500f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(650f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.VOLUME,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(650.1f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.VOLUME,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(1000f, 500f, 1000, 1000, 1f)
        )
    }

    @Test
    fun resolveZone_excludesTopAndBottomMarginsAndInsets() {
        // density = 3f -> min top = 144px, min bottom = 108px
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(
                startX = 100f, startY = 143f, widthPx = 1920, heightPx = 1080, density = 3f
            )
        )
        assertEquals(
            GestureZone.BRIGHTNESS,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(
                startX = 100f, startY = 144f, widthPx = 1920, heightPx = 1080, density = 3f
            )
        )
        // Larger cutout overrides 48dp minimum (180 > 144)
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(
                startX = 100f,
                startY = 179f,
                widthPx = 1920,
                heightPx = 1080,
                density = 3f,
                statusBarTopInsetPx = 90,
                cutoutTopInsetPx = 180
            )
        )
        assertEquals(
            GestureZone.BRIGHTNESS,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(
                startX = 100f,
                startY = 180f,
                widthPx = 1920,
                heightPx = 1080,
                density = 3f,
                statusBarTopInsetPx = 90,
                cutoutTopInsetPx = 180
            )
        )
        // Bottom margin: 1080 - 108 = 972
        assertEquals(
            GestureZone.VOLUME,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(
                startX = 1800f, startY = 972f, widthPx = 1920, heightPx = 1080, density = 3f
            )
        )
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(
                startX = 1800f, startY = 973f, widthPx = 1920, heightPx = 1080, density = 3f
            )
        )
        // Larger navBarBottomInsetPx (150 > 108) -> 1080 - 150 = 930
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(
                startX = 1800f,
                startY = 931f,
                widthPx = 1920,
                heightPx = 1080,
                density = 3f,
                navBarBottomInsetPx = 150
            )
        )
    }

    @Test
    fun resolveZone_rejectsDegenerateOrOutOfBoundsInputs() {
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(Float.NaN, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(-1f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(1001f, 500f, 1000, 1000, 1f)
        )
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(100f, 500f, 0, 1000, 1f)
        )
        // Height <= top + bottom exclusions
        assertEquals(
            GestureZone.NONE,
            PlayerBrightnessVolumeGesturePolicy.resolveZone(100f, 48f, 1000, 84, 1f)
        )
    }

    @Test
    fun isGestureModeEnabled_respectsLandscapeFullscreenAndVerticalTheatreFlags() {
        // Landscape fullscreen governed by gesturesEnabled
        assertTrue(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = true,
                verticalGesturesEnabled = false,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = true
            )
        )
        assertFalse(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = false,
                verticalGesturesEnabled = true,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = true
            )
        )
        // Theatre mode governed by verticalGesturesEnabled
        assertTrue(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = false,
                verticalGesturesEnabled = true,
                isFullscreen = false,
                isTheatreMode = true,
                isVisualLandscape = false
            )
        )
        // Portrait fullscreen governed by verticalGesturesEnabled
        assertTrue(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = false,
                verticalGesturesEnabled = true,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = false
            )
        )
        assertFalse(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = true,
                verticalGesturesEnabled = false,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = false
            )
        )
        // Embedded portrait always disabled
        assertFalse(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = true,
                verticalGesturesEnabled = true,
                isFullscreen = false,
                isTheatreMode = false,
                isVisualLandscape = false
            )
        )
        // PiP, mini-player, zoomed, side chat always disabled
        assertFalse(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = true,
                verticalGesturesEnabled = true,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = true,
                isInPip = true
            )
        )
        assertFalse(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = true,
                verticalGesturesEnabled = true,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = true,
                isMiniPlayer = true
            )
        )
        assertFalse(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = true,
                verticalGesturesEnabled = true,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = true,
                isZoomed = true
            )
        )
        assertFalse(
            PlayerBrightnessVolumeGesturePolicy.isGestureModeEnabled(
                gesturesEnabled = true,
                verticalGesturesEnabled = true,
                isFullscreen = true,
                isTheatreMode = false,
                isVisualLandscape = true,
                isTouchOnSideChat = true
            )
        )
    }

    @Test
    fun isVerticalGesture_checksSlopAndDominanceRatio() {
        // density = 2f -> slop = 20px
        assertFalse(PlayerBrightnessVolumeGesturePolicy.isVerticalGesture(0f, -19f, 2f))
        assertTrue(PlayerBrightnessVolumeGesturePolicy.isVerticalGesture(0f, -20f, 2f))
        assertFalse(PlayerBrightnessVolumeGesturePolicy.isVerticalGesture(30f, -33f, 2f))
        assertTrue(PlayerBrightnessVolumeGesturePolicy.isVerticalGesture(30f, -34f, 2f))
        assertFalse(PlayerBrightnessVolumeGesturePolicy.isVerticalGesture(Float.NaN, -50f, 2f))
    }

    @Test
    fun brightnessMath_clampsAndComputesPercentage() {
        // Swipe up (negative deltaY) increases brightness
        assertEquals(0.75f, PlayerBrightnessVolumeGesturePolicy.computeBrightness(0.5f, -175f, 700f), 0.0001f)
        // Swipe down (positive deltaY) decreases brightness
        assertEquals(0.25f, PlayerBrightnessVolumeGesturePolicy.computeBrightness(0.5f, 175f, 700f), 0.0001f)
        // Clamps to [0.01f, 1.0f]
        assertEquals(1.0f, PlayerBrightnessVolumeGesturePolicy.computeBrightness(0.8f, -500f, 700f), 0.0001f)
        assertEquals(0.01f, PlayerBrightnessVolumeGesturePolicy.computeBrightness(0.2f, 500f, 700f), 0.0001f)
        // Invalid range leaves clamped start value untouched
        assertEquals(0.01f, PlayerBrightnessVolumeGesturePolicy.computeBrightness(0f, -200f, 0f), 0.0001f)
        assertEquals(0.5f, PlayerBrightnessVolumeGesturePolicy.computeBrightness(Float.NaN, -200f, 0f), 0.0001f)
        // Initial brightness fallback when window override is unset (< 0)
        assertEquals(0.35f, PlayerBrightnessVolumeGesturePolicy.resolveInitialBrightness(-1f, 0.35f), 0.0001f)
        assertEquals(0.72f, PlayerBrightnessVolumeGesturePolicy.resolveInitialBrightness(0.72f, 0.35f), 0.0001f)
        assertEquals(0.01f, PlayerBrightnessVolumeGesturePolicy.resolveInitialBrightness(0f, 0.35f), 0.0001f)
        // Percentage 0..100
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.brightnessToPercent(0f))
        assertEquals(1, PlayerBrightnessVolumeGesturePolicy.brightnessToPercent(0.01f))
        assertEquals(50, PlayerBrightnessVolumeGesturePolicy.brightnessToPercent(0.5f))
        assertEquals(100, PlayerBrightnessVolumeGesturePolicy.brightnessToPercent(1.0f))
        assertEquals(100, PlayerBrightnessVolumeGesturePolicy.brightnessToPercent(1.5f))
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.brightnessToPercent(Float.NaN))
    }

    @Test
    fun volumeMath_clampsAndComputesPercentage() {
        // Swipe up (negative deltaY) increases volume; maxVolume = 15
        assertEquals(10, PlayerBrightnessVolumeGesturePolicy.computeVolume(5, 15, -200f, 600f))
        // Swipe down (positive deltaY) decreases volume
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.computeVolume(5, 15, 200f, 600f))
        // Clamps to [0, maxVolume]
        assertEquals(15, PlayerBrightnessVolumeGesturePolicy.computeVolume(12, 15, -600f, 600f))
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.computeVolume(3, 15, 600f, 600f))
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.computeVolume(5, 0, -200f, 600f))
        // Invalid delta leaves clamped start volume untouched
        assertEquals(15, PlayerBrightnessVolumeGesturePolicy.computeVolume(20, 15, Float.NaN, 600f))
        // Percentage 0..100
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.volumeToPercent(0, 15))
        assertEquals(50, PlayerBrightnessVolumeGesturePolicy.volumeToPercent(5, 10))
        assertEquals(100, PlayerBrightnessVolumeGesturePolicy.volumeToPercent(15, 15))
        assertEquals(100, PlayerBrightnessVolumeGesturePolicy.volumeToPercent(20, 15))
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.volumeToPercent(-3, 15))
        assertEquals(0, PlayerBrightnessVolumeGesturePolicy.volumeToPercent(5, 0))
    }
}

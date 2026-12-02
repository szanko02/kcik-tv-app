package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoZoomStateTest {

    @Test
    fun initialState_isIdentityAndNotZoomed() {
        val state = VideoZoomState()
        assertEquals(VideoZoomState.MIN_SCALE, state.scale, EPSILON)
        assertEquals(0f, state.translationX, EPSILON)
        assertEquals(0f, state.translationY, EPSILON)
        assertFalse(state.isZoomed)
    }

    @Test
    fun applyPinch_scalesUpAndClampsAtMaxScale5x() {
        val state = VideoZoomState()

        state.applyPinch(2.5f, 500f, 250f, 1000f, 500f)
        assertEquals(2.5f, state.scale, EPSILON)
        assertTrue(state.isZoomed)

        state.applyPinch(4.0f, 500f, 250f, 1000f, 500f)
        assertEquals(VideoZoomState.MAX_SCALE, state.scale, EPSILON)
        assertEquals(5.0f, state.scale, EPSILON)

        state.applyPinch(0.1f, 500f, 250f, 1000f, 500f)
        assertEquals(VideoZoomState.MIN_SCALE, state.scale, EPSILON)
        assertEquals(0f, state.translationX, EPSILON)
        assertEquals(0f, state.translationY, EPSILON)
        assertFalse(state.isZoomed)
    }

    @Test
    fun applyPinch_anchorsFocalPointAroundNonCenterPoint() {
        val state = VideoZoomState()
        val width = 1000f
        val height = 500f
        val focusX = 750f // +250 from center (500)
        val focusY = 125f // -125 from center (250)

        state.applyPinch(2.0f, focusX, focusY, width, height)

        // Screen point = cx + (u * scale) + tx. For u = +250 at scale 2.0 to remain at +250, tx = -250.
        // For u = -125 at scale 2.0 to remain at -125, ty = +125.
        assertEquals(2.0f, state.scale, EPSILON)
        assertEquals(-250f, state.translationX, EPSILON)
        assertEquals(125f, state.translationY, EPSILON)

        // Zooming again around the same focal point keeps that point stationary.
        state.applyPinch(1.5f, focusX, focusY, width, height)
        assertEquals(3.0f, state.scale, EPSILON)
        assertEquals(-500f, state.translationX, EPSILON)
        assertEquals(250f, state.translationY, EPSILON)
    }

    @Test
    fun applyPinch_ignoresNonFiniteAndNonPositiveInputs() {
        val state = VideoZoomState()
        state.applyPinch(2.0f, 500f, 250f, 1000f, 500f)

        state.applyPinch(Float.NaN, 500f, 250f, 1000f, 500f)
        state.applyPinch(Float.POSITIVE_INFINITY, 500f, 250f, 1000f, 500f)
        state.applyPinch(0f, 500f, 250f, 1000f, 500f)
        state.applyPinch(-1.5f, 500f, 250f, 1000f, 500f)
        state.applyPinch(1.5f, Float.NaN, 250f, 1000f, 500f)
        state.applyPinch(1.5f, 500f, Float.NEGATIVE_INFINITY, 1000f, 500f)

        assertEquals(2.0f, state.scale, EPSILON)
        assertEquals(0f, state.translationX, EPSILON)
        assertEquals(0f, state.translationY, EPSILON)
    }

    @Test
    fun applyPan_clampsTranslationsToMaxBoundsWhenZoomed() {
        val state = VideoZoomState()
        val width = 1000f
        val height = 500f

        state.applyPinch(3.0f, 500f, 250f, width, height)
        // maxTx = 1000 * (3 - 1) / 2 = 1000; maxTy = 500 * (3 - 1) / 2 = 500
        state.applyPan(2500f, -1200f, width, height)
        assertEquals(1000f, state.translationX, EPSILON)
        assertEquals(-500f, state.translationY, EPSILON)

        state.applyPan(-5000f, 3000f, width, height)
        assertEquals(-1000f, state.translationX, EPSILON)
        assertEquals(500f, state.translationY, EPSILON)
    }

    @Test
    fun applyPan_isIgnoredAndZeroedWhenNotZoomed() {
        val state = VideoZoomState()
        state.applyPinch(1.005f, 700f, 300f, 1000f, 500f)
        assertFalse(state.isZoomed)

        state.applyPan(100f, -100f, 1000f, 500f)
        assertEquals(0f, state.translationX, EPSILON)
        assertEquals(0f, state.translationY, EPSILON)
    }

    @Test
    fun snapIfNearIdentity_resetsBelowThresholdAndKeepsAtOrAboveThreshold() {
        val state = VideoZoomState()

        state.applyPinch(1.04f, 800f, 400f, 1000f, 500f)
        assertTrue(state.snapIfNearIdentity())
        assertEquals(VideoZoomState.MIN_SCALE, state.scale, EPSILON)
        assertEquals(0f, state.translationX, EPSILON)
        assertEquals(0f, state.translationY, EPSILON)
        assertFalse(state.isZoomed)

        state.applyPinch(1.06f, 800f, 400f, 1000f, 500f)
        assertFalse(state.snapIfNearIdentity())
        assertEquals(1.06f, state.scale, EPSILON)
        assertTrue(state.isZoomed)
    }

    @Test
    fun reset_restoresScaleAndZeroesTranslations() {
        val state = VideoZoomState()
        state.applyPinch(3.5f, 800f, 400f, 1000f, 500f)
        state.applyPan(120f, -80f, 1000f, 500f)

        state.reset()
        assertEquals(VideoZoomState.MIN_SCALE, state.scale, EPSILON)
        assertEquals(0f, state.translationX, EPSILON)
        assertEquals(0f, state.translationY, EPSILON)
        assertFalse(state.isZoomed)
    }

    private companion object {
        const val EPSILON = 1e-4f
    }
}

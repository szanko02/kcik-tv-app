package dev.xacnio.kciktv.mobile.ui.player

import kotlin.math.max

/**
 * Pure JVM state and math model for continuous free pinch-to-zoom and pan over the video surface.
 *
 * Translations are expressed relative to the centered view pivot (`width / 2f`, `height / 2f`),
 * matching Android `View.scaleX`/`scaleY` + `View.translationX`/`translationY` semantics.
 */
class VideoZoomState {

    var scale: Float = MIN_SCALE
        private set

    var translationX: Float = 0f
        private set

    var translationY: Float = 0f
        private set

    val isZoomed: Boolean
        get() = scale > ZOOMED_EPSILON

    fun applyPinch(
        scaleFactor: Float,
        focusX: Float,
        focusY: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ) {
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return
        if (!focusX.isFinite() || !focusY.isFinite()) return
        if (!viewportWidth.isFinite() || !viewportHeight.isFinite()) return
        if (!scale.isFinite() || scale <= 0f) {
            reset()
        }

        val newScale = (scale * scaleFactor).coerceIn(MIN_SCALE, MAX_SCALE)
        if (viewportWidth > 0f && viewportHeight > 0f) {
            val cx = viewportWidth / 2f
            val cy = viewportHeight / 2f
            val ratio = newScale / scale
            translationX = (focusX - cx) - (focusX - cx - translationX) * ratio
            translationY = (focusY - cy) - (focusY - cy - translationY) * ratio
            scale = newScale
            clampTranslations(viewportWidth, viewportHeight)
        } else {
            scale = newScale
            translationX = 0f
            translationY = 0f
        }
    }

    fun applyPan(
        dx: Float,
        dy: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ) {
        if (!dx.isFinite() || !dy.isFinite()) return
        if (!viewportWidth.isFinite() || !viewportHeight.isFinite()) return

        if (!isZoomed) {
            translationX = 0f
            translationY = 0f
            return
        }

        translationX += dx
        translationY += dy
        clampTranslations(viewportWidth, viewportHeight)
    }

    fun clampTranslations(viewportWidth: Float, viewportHeight: Float) {
        if (!viewportWidth.isFinite() || !viewportHeight.isFinite() || !scale.isFinite()) {
            reset()
            return
        }
        val maxTx = max(0f, (viewportWidth * (scale - 1f)) / 2f)
        val maxTy = max(0f, (viewportHeight * (scale - 1f)) / 2f)
        translationX = if (translationX.isFinite()) translationX.coerceIn(-maxTx, maxTx) else 0f
        translationY = if (translationY.isFinite()) translationY.coerceIn(-maxTy, maxTy) else 0f
    }

    fun snapIfNearIdentity(): Boolean {
        if (scale < SNAP_RESET_THRESHOLD) {
            reset()
            return true
        }
        return false
    }

    fun reset() {
        scale = MIN_SCALE
        translationX = 0f
        translationY = 0f
    }

    companion object {
        const val MIN_SCALE = 1.0f
        const val MAX_SCALE = 5.0f
        const val SNAP_RESET_THRESHOLD = 1.05f
        const val ZOOMED_EPSILON = 1.01f
    }
}

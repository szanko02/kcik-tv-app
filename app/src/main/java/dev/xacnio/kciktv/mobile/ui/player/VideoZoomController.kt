/**
 * File: VideoZoomController.kt
 *
 * Description: Controls continuous free pinch-to-zoom and pan over the mobile video player view.
 * Transforms only `binding.playerView` while clipping to `binding.videoContainer` so HUD overlays
 * remain fixed in screen coordinates, and displays a sleek auto-fading zoom indicator pill.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.databinding.ActivityMobilePlayerBinding
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import java.util.Locale
import kotlin.math.roundToInt

class VideoZoomController(
    private val activity: MobilePlayerActivity,
    private val binding: ActivityMobilePlayerBinding,
    private val prefs: AppPreferences
) {

    private val state = VideoZoomState()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var zoomPill: TextView? = null
    private var pillBackground: GradientDrawable? = null

    private var lastFocusX = 0f
    private var lastFocusY = 0f
    private var hasLastFocus = false

    private val pillFadeOutRunnable = Runnable {
        val pill = zoomPill ?: return@Runnable
        pill.animate().cancel()
        pill.animate()
            .alpha(0f)
            .setDuration(PILL_FADE_OUT_MS)
            .withEndAction {
                pill.visibility = View.GONE
            }
            .start()
    }

    val isZoomed: Boolean
        get() = state.isZoomed

    init {
        ensureContainerClipping()
    }

    fun isFreeZoomAvailable(): Boolean {
        if (!prefs.videoPinchToZoomEnabled) return false
        val isMiniPlayer = try {
            activity.miniPlayerManager.isMiniPlayerMode
        } catch (_: UninitializedPropertyAccessException) {
            false
        }
        if (isMiniPlayer) return false
        val isInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode
        if (isInPip) return false
        return true
    }

    fun onScaleBegin(): Boolean {
        if (!isFreeZoomAvailable()) return false
        ensureContainerClipping()
        binding.playerView.animate().cancel()
        hasLastFocus = false
        applyTransform()
        return true
    }

    fun onScale(detector: ScaleGestureDetector): Boolean {
        if (!isFreeZoomAvailable()) return false
        val w = viewportWidth()
        val h = viewportHeight()
        if (w <= 0f || h <= 0f) return false

        val focusX = detector.focusX
        val focusY = detector.focusY
        val scaleFactor = detector.scaleFactor

        val pinchFocusX = if (hasLastFocus) lastFocusX else focusX
        val pinchFocusY = if (hasLastFocus) lastFocusY else focusY
        val panDx = if (hasLastFocus) focusX - lastFocusX else 0f
        val panDy = if (hasLastFocus) focusY - lastFocusY else 0f

        lastFocusX = focusX
        lastFocusY = focusY
        hasLastFocus = true

        if (scaleFactor.isFinite() && scaleFactor > 0f) {
            state.applyPinch(scaleFactor, pinchFocusX, pinchFocusY, w, h)
        }
        if (panDx.isFinite() && panDy.isFinite() && (panDx != 0f || panDy != 0f)) {
            state.applyPan(panDx, panDy, w, h)
        }

        applyTransform()
        updateZoomPill(showResetHint = state.isZoomed, autoFade = false)
        return true
    }

    fun onScaleEnd() {
        hasLastFocus = false
        if (state.snapIfNearIdentity()) {
            animatePlayerViewToIdentity()
            updateZoomPill(showResetHint = false, autoFade = true, customText = "1.0x")
        } else if (state.isZoomed) {
            applyTransform()
            updateZoomPill(showResetHint = true, autoFade = true)
        } else {
            applyTransform()
            schedulePillFadeOut()
        }
    }

    fun onPan(dx: Float, dy: Float): Boolean {
        if (!state.isZoomed) return false
        val w = viewportWidth()
        val h = viewportHeight()
        if (w <= 0f || h <= 0f) return false

        binding.playerView.animate().cancel()
        state.applyPan(dx, dy, w, h)
        applyTransform()
        if (zoomPill?.visibility == View.VISIBLE) {
            schedulePillFadeOut()
        }
        return true
    }

    fun onDoubleTap(): Boolean {
        if (!state.isZoomed) return false
        resetZoom(animate = true)
        return true
    }

    fun resetZoom(animate: Boolean = false) {
        hasLastFocus = false
        cancelPillAnimations()

        val playerView = binding.playerView
        playerView.animate().cancel()
        val wasTransformed = state.isZoomed ||
            playerView.scaleX != 1f ||
            playerView.scaleY != 1f ||
            playerView.translationX != 0f ||
            playerView.translationY != 0f
        state.reset()

        if (animate && wasTransformed) {
            animatePlayerViewToIdentity()
        } else {
            playerView.scaleX = 1f
            playerView.scaleY = 1f
            playerView.translationX = 0f
            playerView.translationY = 0f
        }
        hidePillImmediately()
    }

    private fun ensureContainerClipping() {
        val container = binding.videoContainer
        container.clipChildren = true
        container.outlineProvider = ViewOutlineProvider.BOUNDS
        container.clipToOutline = true
    }

    private fun viewportWidth(): Float {
        val w = binding.playerView.width.takeIf { it > 0 } ?: binding.videoContainer.width
        return w.toFloat()
    }

    private fun viewportHeight(): Float {
        val h = binding.playerView.height.takeIf { it > 0 } ?: binding.videoContainer.height
        return h.toFloat()
    }

    private fun applyTransform() {
        ensureContainerClipping()
        val playerView = binding.playerView
        val w = playerView.width
        val h = playerView.height
        if (w > 0 && h > 0) {
            playerView.pivotX = w / 2f
            playerView.pivotY = h / 2f
        }
        playerView.scaleX = state.scale
        playerView.scaleY = state.scale
        playerView.translationX = state.translationX
        playerView.translationY = state.translationY
    }

    private fun animatePlayerViewToIdentity() {
        val playerView = binding.playerView
        val w = playerView.width
        val h = playerView.height
        if (w > 0 && h > 0) {
            playerView.pivotX = w / 2f
            playerView.pivotY = h / 2f
        }
        playerView.animate().cancel()
        playerView.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationX(0f)
            .translationY(0f)
            .setDuration(RESET_ANIM_DURATION_MS)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun getOrCreateZoomPill(): TextView {
        zoomPill?.let { existing ->
            if (existing.parent == null) {
                binding.videoContainer.addView(existing)
            }
            return existing
        }

        val density = activity.resources.displayMetrics.density
        val palette = ThemeEngine.resolve(activity, prefs)
        val strokePx = (1f * density).roundToInt().coerceAtLeast(1)
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(Color.parseColor("#CC000000"))
            setStroke(strokePx, palette.accent)
        }
        pillBackground = bg

        val padH = (12f * density).roundToInt()
        val padV = (6f * density).roundToInt()
        val topMarginPx = (14f * density).roundToInt()

        val pill = TextView(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = topMarginPx
            }
            setPadding(padH, padV, padH, padV)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(palette.accent)
            background = bg
            elevation = 16f * density
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            alpha = 0f
            setOnClickListener {
                resetZoom(animate = true)
            }
        }

        binding.videoContainer.addView(pill)
        zoomPill = pill
        return pill
    }

    private fun updateZoomPill(
        showResetHint: Boolean,
        autoFade: Boolean,
        customText: String? = null
    ) {
        val pill = getOrCreateZoomPill()
        val density = activity.resources.displayMetrics.density
        val palette = ThemeEngine.resolve(activity, prefs)
        val strokePx = (1f * density).roundToInt().coerceAtLeast(1)
        pillBackground?.setStroke(strokePx, palette.accent)
        pill.setTextColor(palette.accent)

        val scaleLabel = String.format(Locale.US, "%.1fx", state.scale)
        pill.text = customText ?: if (showResetHint) {
            "$scaleLabel • ${activity.getString(R.string.video_zoom_reset)}"
        } else {
            scaleLabel
        }

        mainHandler.removeCallbacks(pillFadeOutRunnable)
        pill.animate().cancel()
        if (pill.visibility != View.VISIBLE) {
            pill.visibility = View.VISIBLE
        }
        pill.alpha = 1f
        pill.bringToFront()

        if (autoFade) {
            schedulePillFadeOut()
        }
    }

    private fun schedulePillFadeOut() {
        mainHandler.removeCallbacks(pillFadeOutRunnable)
        mainHandler.postDelayed(pillFadeOutRunnable, PILL_AUTO_FADE_DELAY_MS)
    }

    private fun cancelPillAnimations() {
        mainHandler.removeCallbacks(pillFadeOutRunnable)
        zoomPill?.animate()?.cancel()
    }

    private fun hidePillImmediately() {
        zoomPill?.let { pill ->
            pill.animate().cancel()
            pill.alpha = 0f
            pill.visibility = View.GONE
        }
    }

    fun cleanup() {
        cancelPillAnimations()
        mainHandler.removeCallbacksAndMessages(null)
        binding.playerView.animate().cancel()
        zoomPill?.let { pill ->
            (pill.parent as? ViewGroup)?.removeView(pill)
        }
        zoomPill = null
        pillBackground = null
    }

    companion object {
        private const val RESET_ANIM_DURATION_MS = 180L
        private const val PILL_AUTO_FADE_DELAY_MS = 1400L
        private const val PILL_FADE_OUT_MS = 200L
    }
}

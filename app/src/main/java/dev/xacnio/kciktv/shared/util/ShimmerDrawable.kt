/**
 * File: ShimmerDrawable.kt
 *
 * Description: Implementation of Shimmer Drawable functionality.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.util

import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

class ShimmerDrawable(
    private val isCircle: Boolean = true,
    private val animate: Boolean = !defaultAnimationDisabled
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var offset = 0f
    private val rectF = RectF()
    private val shaderMatrix = Matrix()
    private var cachedShader: LinearGradient? = null
    private var cachedWidth = 0f
    private var cachedHeight = 0f
    private var animator: ValueAnimator? = null

    private fun ensureAnimator(): ValueAnimator {
        animator?.let { return it }
        return ValueAnimator.ofFloat(-1f, 1f).apply {
            duration = 1500
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                if (!animate || callback == null || !isVisible) {
                    it.cancel()
                    return@addUpdateListener
                }
                offset = it.animatedValue as Float
                invalidateSelf()
            }
            animator = this
        }
    }

    private fun startIfAttached() {
        if (!animate || !isVisible || callback == null) return
        val anim = ensureAnimator()
        if (!anim.isStarted) {
            anim.start()
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        cachedShader = null
        cachedWidth = 0f
        cachedHeight = 0f
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (visible && animate && callback != null) {
            startIfAttached()
        } else {
            animator?.cancel()
        }
        return changed
    }

    override fun draw(canvas: Canvas) {
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        if (width <= 0f || height <= 0f) return

        if (animate && callback != null && isVisible) {
            startIfAttached()
            var shader = cachedShader
            if (shader == null || cachedWidth != width || cachedHeight != height) {
                shader = LinearGradient(
                    0f, 0f, width, height,
                    SHIMMER_COLORS, SHIMMER_POSITIONS, Shader.TileMode.CLAMP
                )
                cachedShader = shader
                cachedWidth = width
                cachedHeight = height
            }
            shaderMatrix.setTranslate(offset * width * 1.5f, 0f)
            shader.setLocalMatrix(shaderMatrix)
            paint.shader = shader
        } else {
            animator?.cancel()
            paint.shader = null
            paint.color = STATIC_PLACEHOLDER_COLOR
        }

        if (isCircle) {
            val radius = minOf(width, height) / 2f
            canvas.drawCircle(width / 2f, height / 2f, radius, paint)
        } else {
            rectF.set(0f, 0f, width, height)
            val cornerRadius = 8f * canvas.density // 8dp rounded corners
            canvas.drawRoundRect(rectF, cornerRadius, cornerRadius, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    fun stop() {
        animator?.cancel()
    }

    companion object {
        @Volatile
        var defaultAnimationDisabled: Boolean = false

        private val STATIC_PLACEHOLDER_COLOR = Color.parseColor("#2a2a2a")
        private val SHIMMER_COLORS = intArrayOf(
            Color.parseColor("#2a2a2a"),
            Color.parseColor("#3a3a3a"),
            Color.parseColor("#4a4a4a"),
            Color.parseColor("#3a3a3a"),
            Color.parseColor("#2a2a2a")
        )
        private val SHIMMER_POSITIONS = floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f)
    }
}

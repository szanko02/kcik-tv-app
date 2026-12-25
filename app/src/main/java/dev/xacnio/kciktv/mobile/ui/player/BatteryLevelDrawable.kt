/**
 * File: BatteryLevelDrawable.kt
 *
 * Description: Custom crisp miniature horizontal battery icon drawable with proportional
 * charge fill bar, low-battery / charging color cues, and subtle shadow for readability over video.
 *
 * Author: Xacnio
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

enum class BatteryColorState {
    NORMAL,
    LOW,
    CHARGING
}

object BatteryFillPolicy {
    const val LOW_BATTERY_THRESHOLD = 15
    const val COLOR_NORMAL = 0xFFFFFFFF.toInt()
    const val COLOR_LOW = 0xFFFF5252.toInt()
    const val COLOR_CHARGING = 0xFF53FC18.toInt()

    fun clampLevel(level: Int): Int = level.coerceIn(0, 100)

    fun computeFillFraction(level: Int): Float = clampLevel(level) / 100f

    fun resolveColorState(level: Int, isCharging: Boolean): BatteryColorState {
        if (isCharging) return BatteryColorState.CHARGING
        return if (clampLevel(level) <= LOW_BATTERY_THRESHOLD) {
            BatteryColorState.LOW
        } else {
            BatteryColorState.NORMAL
        }
    }

    fun resolveFillColor(level: Int, isCharging: Boolean): Int =
        resolveFillColor(resolveColorState(level, isCharging))

    fun resolveFillColor(state: BatteryColorState): Int = when (state) {
        BatteryColorState.NORMAL -> COLOR_NORMAL
        BatteryColorState.LOW -> COLOR_LOW
        BatteryColorState.CHARGING -> COLOR_CHARGING
    }

    fun formatPercentText(level: Int): String = "${clampLevel(level)}%"
}

class BatteryLevelDrawable(density: Float) : Drawable() {

    constructor(context: Context) : this(context.resources.displayMetrics.density)

    private val safeDensity = density.coerceAtLeast(1f)
    private val intrinsicW = (WIDTH_DP * safeDensity).roundToInt().coerceAtLeast(18)
    private val intrinsicH = (HEIGHT_DP * safeDensity).roundToInt().coerceAtLeast(10)

    private var level: Int = 100
    private var isCharging: Boolean = false
    private var drawableAlpha: Int = 255

    private val shadowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = SHADOW_COLOR
    }
    private val shadowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = SHADOW_COLOR
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = OUTLINE_NORMAL_COLOR
    }
    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = OUTLINE_NORMAL_COLOR
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = BatteryFillPolicy.COLOR_NORMAL
    }
    private val boltShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = BOLT_SHADOW_COLOR
    }
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = BatteryFillPolicy.COLOR_NORMAL
    }

    private val bodyRect = RectF()
    private val shadowBodyRect = RectF()
    private val capRect = RectF()
    private val shadowCapRect = RectF()
    private val fillRect = RectF()
    private val boltPath = Path()

    init {
        setBounds(0, 0, intrinsicW, intrinsicH)
    }

    fun update(level: Int, isCharging: Boolean): Boolean {
        val clamped = BatteryFillPolicy.clampLevel(level)
        if (this.level == clamped && this.isCharging == isCharging) {
            return false
        }
        this.level = clamped
        this.isCharging = isCharging
        invalidateSelf()
        return true
    }

    override fun getIntrinsicWidth(): Int = intrinsicW

    override fun getIntrinsicHeight(): Int = intrinsicH

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return

        val strokeWidth = (1.25f * safeDensity).coerceAtLeast(1.5f)
        val halfStroke = strokeWidth / 2f
        val shadowDy = (0.75f * safeDensity).coerceAtLeast(1f)
        val capWidth = (1.8f * safeDensity).coerceAtLeast(2f)
        val capGap = (0.7f * safeDensity).coerceAtLeast(1f)

        val bodyLeft = b.left + halfStroke
        val bodyTop = b.top + halfStroke
        val bodyRight = (b.right - capWidth - capGap - halfStroke).coerceAtLeast(bodyLeft + strokeWidth)
        val bodyBottom = (b.bottom - shadowDy - halfStroke).coerceAtLeast(bodyTop + strokeWidth)
        val bodyHeight = bodyBottom - bodyTop
        val bodyCorner = (2.0f * safeDensity).coerceAtMost(bodyHeight / 2f)

        val capHeight = (bodyHeight * 0.44f).coerceAtLeast(3f * safeDensity).coerceAtMost(bodyHeight)
        val capCenterY = (bodyTop + bodyBottom) / 2f
        val capLeft = (bodyRight + halfStroke + capGap).coerceAtMost(b.right.toFloat())
        val capRight = b.right.toFloat()
        val capTop = capCenterY - capHeight / 2f
        val capBottom = capCenterY + capHeight / 2f
        val capCorner = (1.0f * safeDensity).coerceAtMost(capWidth / 2f)

        bodyRect.set(bodyLeft, bodyTop, bodyRight, bodyBottom)
        shadowBodyRect.set(bodyLeft, bodyTop + shadowDy, bodyRight, bodyBottom + shadowDy)
        capRect.set(capLeft, capTop, capRight, capBottom)
        shadowCapRect.set(capLeft, capTop + shadowDy, capRight, capBottom + shadowDy)

        val colorState = BatteryFillPolicy.resolveColorState(level, isCharging)
        val outlineColor = if (colorState == BatteryColorState.LOW) {
            BatteryFillPolicy.COLOR_LOW
        } else {
            OUTLINE_NORMAL_COLOR
        }
        val fillColor = BatteryFillPolicy.resolveFillColor(colorState)

        shadowStrokePaint.strokeWidth = strokeWidth
        shadowStrokePaint.alpha = scaleAlpha(0x99)
        shadowFillPaint.alpha = scaleAlpha(0x99)
        outlinePaint.strokeWidth = strokeWidth
        outlinePaint.color = outlineColor
        outlinePaint.alpha = scaleAlpha(if (colorState == BatteryColorState.LOW) 0xFF else 0xF2)
        capPaint.color = outlineColor
        capPaint.alpha = scaleAlpha(if (colorState == BatteryColorState.LOW) 0xFF else 0xF2)
        fillPaint.color = fillColor
        fillPaint.alpha = drawableAlpha

        // Subtle drop shadow under body outline & terminal cap for bright video backgrounds
        canvas.drawRoundRect(shadowBodyRect, bodyCorner, bodyCorner, shadowStrokePaint)
        canvas.drawRoundRect(shadowCapRect, capCorner, capCorner, shadowFillPaint)

        // Proportional inner charge bar
        val innerInset = halfStroke + (1.1f * safeDensity).coerceAtLeast(1f)
        val innerLeft = bodyLeft + innerInset
        val innerTop = bodyTop + innerInset
        val innerRight = bodyRight - innerInset
        val innerBottom = bodyBottom - innerInset
        val innerWidth = (innerRight - innerLeft).coerceAtLeast(0f)
        val innerHeight = (innerBottom - innerTop).coerceAtLeast(0f)
        val fillFraction = BatteryFillPolicy.computeFillFraction(level)

        if (fillFraction > 0f && innerWidth > 0f && innerHeight > 0f) {
            val minSliver = (1.0f * safeDensity).coerceAtMost(innerWidth)
            val fillWidth = (innerWidth * fillFraction).coerceAtLeast(minSliver)
            val fillCorner = (1.0f * safeDensity).coerceAtMost(innerHeight / 2f)
            fillRect.set(innerLeft, innerTop, innerLeft + fillWidth, innerBottom)
            canvas.drawRoundRect(fillRect, fillCorner, fillCorner, fillPaint)
        }

        // Crisp battery body stroke & right positive terminal cap
        canvas.drawRoundRect(bodyRect, bodyCorner, bodyCorner, outlinePaint)
        canvas.drawRoundRect(capRect, capCorner, capCorner, capPaint)

        // Crisp miniature charging bolt centered over the battery body
        if (isCharging && bodyHeight > 0f) {
            val cx = (bodyLeft + bodyRight) / 2f
            val cy = (bodyTop + bodyBottom) / 2f
            val boltHalfH = bodyHeight * 0.42f
            val boltHalfW = bodyHeight * 0.25f

            boltPath.reset()
            boltPath.moveTo(cx + boltHalfW * 0.25f, cy - boltHalfH)
            boltPath.lineTo(cx - boltHalfW, cy + boltHalfH * 0.08f)
            boltPath.lineTo(cx - boltHalfW * 0.05f, cy + boltHalfH * 0.08f)
            boltPath.lineTo(cx - boltHalfW * 0.25f, cy + boltHalfH)
            boltPath.lineTo(cx + boltHalfW, cy - boltHalfH * 0.08f)
            boltPath.lineTo(cx + boltHalfW * 0.05f, cy - boltHalfH * 0.08f)
            boltPath.close()

            boltShadowPaint.strokeWidth = (1.1f * safeDensity).coerceAtLeast(1f)
            boltShadowPaint.alpha = scaleAlpha(0xCC)
            boltPaint.alpha = drawableAlpha
            canvas.drawPath(boltPath, boltShadowPaint)
            canvas.drawPath(boltPath, boltPaint)
        }
    }

    private fun scaleAlpha(baseAlpha: Int): Int = ((baseAlpha * drawableAlpha) / 255).coerceIn(0, 255)

    override fun setAlpha(alpha: Int) {
        val clamped = alpha.coerceIn(0, 255)
        if (drawableAlpha != clamped) {
            drawableAlpha = clamped
            invalidateSelf()
        }
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        outlinePaint.colorFilter = colorFilter
        capPaint.colorFilter = colorFilter
        fillPaint.colorFilter = colorFilter
        boltPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val WIDTH_DP = 20f
        private const val HEIGHT_DP = 11f
        private const val OUTLINE_NORMAL_COLOR = 0xF2FFFFFF.toInt()
        private const val SHADOW_COLOR = 0x99000000.toInt()
        private const val BOLT_SHADOW_COLOR = 0xCC000000.toInt()
    }
}

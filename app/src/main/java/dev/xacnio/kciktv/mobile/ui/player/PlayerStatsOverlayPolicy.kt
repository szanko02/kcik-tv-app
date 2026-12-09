package dev.xacnio.kciktv.mobile.ui.player

import java.util.Locale
import kotlin.math.abs

/**
 * Pure layout, bounds-clamping, Z-order, suppression, and metric-formatting policy
 * for the floating Mobile Player Statistics ("Stats for nerds") overlay.
 */
object PlayerStatsOverlayPolicy {

    const val DEFAULT_EDGE_MARGIN_DP = 8
    const val MIN_CARD_WIDTH_DP = 176
    const val MAX_CARD_WIDTH_DP = 236
    const val REFRESH_INTERVAL_MS = 1000L
    const val PLACEHOLDER = "--"

    enum class LayoutMode {
        PORTRAIT,
        LANDSCAPE_FULLSCREEN,
        THEATRE
    }

    enum class HostSuppressionReason {
        MINI_PLAYER,
        DRAG_TO_MINI,
        PIP,
        ACTIVITY_STOPPED
    }

    data class SafeBounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    data class ClampedPosition(
        val x: Float,
        val y: Float,
        val normX: Float,
        val normY: Float
    )

    data class RawStatsSample(
        val qualityWidth: Int,
        val qualityHeight: Int,
        val isAutoQualityMode: Boolean,
        val frameRate: Int,
        val videoBitRateBps: Long,
        val averageBitRateBps: Long = 0L,
        val isLiveMode: Boolean,
        val isDvrMode: Boolean,
        val liveLatencyMs: Long,
        val isLiveLowLatency: Boolean,
        val bufferedPositionMs: Long,
        val positionMs: Long,
        val bandwidthEstimateBps: Long,
        val decodedFrames: Long,
        val droppedFrames: Long,
        val playerStateName: String,
        val playbackRate: Float
    )

    data class FormattedStats(
        val resolution: String,
        val fps: String,
        val bitrate: String,
        val showLatency: Boolean,
        val latency: String,
        val buffer: String,
        val network: String,
        val droppedFrames: String,
        val state: String
    )

    /**
     * Elevation in pixels placed strictly above video, HUD controls, theatreTopBar (160px),
     * sideChatContainer (180dp), sideChatDividerHandle (190dp), and sideChatWidthBadge (195dp),
     * while remaining strictly below modal sheets (VideoSettingsDialogManager scrim >= max(1150px, 230dp),
     * ChatSettingsSheetManager scrim >= max(1200px, 240dp)) across all screen densities.
     */
    fun computeElevationPx(density: Float): Float {
        val safeDensity = density.coerceAtLeast(1f)
        return maxOf(210f, 205f * safeDensity)
    }

    fun shouldBeVisible(
        isUserEnabled: Boolean,
        activeSuppressions: Set<HostSuppressionReason>
    ): Boolean = isUserEnabled && activeSuppressions.isEmpty()

    /**
     * Computes the safe draggable rectangle inside `playerScreenContainer` coordinates.
     *
     * - Portrait: top aligns with `maxOf(paddingTop, videoTopPx) + marginPx`; bottom extends
     *   through the padded container so users can park the card below the ~220dp video if desired
     *   and large font scales never clip.
     * - Landscape Fullscreen: respects display cutout insets when `drawUnderCutout` is enabled,
     *   and stops cleanly at `videoRightPx - marginPx` when docked side chat (`SIDE_BY_SIDE`) is active.
     * - Theatre (`Fit` & `Fill`): starts below `maxOf(theatreTopBarBottomPx, cutoutTop, paddingTop) + marginPx`.
     */
    fun computeSafeBounds(
        mode: LayoutMode,
        containerWidth: Int,
        containerHeight: Int,
        containerPaddingLeft: Int,
        containerPaddingTop: Int,
        containerPaddingRight: Int,
        containerPaddingBottom: Int,
        marginPx: Int,
        videoTopPx: Int = 0,
        videoRightPx: Int = containerWidth,
        isDockedSideChatActive: Boolean = false,
        drawUnderCutout: Boolean = false,
        cutoutLeft: Int = 0,
        cutoutTop: Int = 0,
        cutoutRight: Int = 0,
        cutoutBottom: Int = 0,
        theatreTopBarBottomPx: Int = 0
    ): SafeBounds {
        val safeW = containerWidth.coerceAtLeast(0)
        val safeH = containerHeight.coerceAtLeast(0)
        val margin = marginPx.coerceAtLeast(0)

        val left: Int
        val top: Int
        val right: Int
        val bottom: Int

        when (mode) {
            LayoutMode.PORTRAIT -> {
                left = containerPaddingLeft + margin
                top = maxOf(containerPaddingTop, videoTopPx) + margin
                right = safeW - containerPaddingRight - margin
                bottom = safeH - containerPaddingBottom - margin
            }
            LayoutMode.LANDSCAPE_FULLSCREEN -> {
                val leftCutout = if (drawUnderCutout) cutoutLeft.coerceAtLeast(0) else 0
                val topCutout = if (drawUnderCutout) cutoutTop.coerceAtLeast(0) else 0
                val rightCutout = if (drawUnderCutout) cutoutRight.coerceAtLeast(0) else 0
                val bottomCutout = if (drawUnderCutout) cutoutBottom.coerceAtLeast(0) else 0

                left = maxOf(containerPaddingLeft, leftCutout) + margin
                top = maxOf(containerPaddingTop, topCutout) + margin
                right = if (isDockedSideChatActive && videoRightPx > 0) {
                    minOf(videoRightPx, safeW) - margin
                } else {
                    safeW - maxOf(containerPaddingRight, rightCutout) - margin
                }
                bottom = safeH - maxOf(containerPaddingBottom, bottomCutout) - margin
            }
            LayoutMode.THEATRE -> {
                left = containerPaddingLeft + margin
                top = maxOf(theatreTopBarBottomPx, cutoutTop.coerceAtLeast(0), containerPaddingTop) + margin
                right = safeW - containerPaddingRight - margin
                bottom = safeH - containerPaddingBottom - margin
            }
        }

        val clampedLeft = left.coerceIn(0, safeW)
        val clampedTop = top.coerceIn(0, safeH)
        val clampedRight = right.coerceIn(clampedLeft, safeW)
        val clampedBottom = bottom.coerceIn(clampedTop, safeH)
        return SafeBounds(
            left = clampedLeft,
            top = clampedTop,
            right = clampedRight,
            bottom = clampedBottom
        )
    }

    /**
     * Clamps a visual `(rawX, rawY)` top-left coordinate inside `bounds` and derives
     * normalized `[0f, 1f]` fractions for persistence across layout/orientation changes.
     */
    fun clampPosition(
        rawX: Float,
        rawY: Float,
        cardWidth: Int,
        cardHeight: Int,
        bounds: SafeBounds
    ): ClampedPosition {
        val minX = bounds.left.toFloat()
        val maxX = (bounds.right - cardWidth.coerceAtLeast(0)).toFloat().coerceAtLeast(minX)
        val minY = bounds.top.toFloat()
        val maxY = (bounds.bottom - cardHeight.coerceAtLeast(0)).toFloat().coerceAtLeast(minY)

        val x = rawX.coerceIn(minX, maxX)
        val y = rawY.coerceIn(minY, maxY)
        val spanX = maxX - minX
        val spanY = maxY - minY
        val normX = if (spanX > 0f) ((x - minX) / spanX).coerceIn(0f, 1f) else 0f
        val normY = if (spanY > 0f) ((y - minY) / spanY).coerceIn(0f, 1f) else 0f

        return ClampedPosition(x = x, y = y, normX = normX, normY = normY)
    }

    /**
     * Maps normalized `[0f, 1f]` coordinates back to concrete visual `(x, y)` coordinates
     * within `bounds` (used on initial spawn `(0f, 0f)` and on rotation / resize / side-chat toggle).
     */
    fun positionFromNormalized(
        normX: Float,
        normY: Float,
        cardWidth: Int,
        cardHeight: Int,
        bounds: SafeBounds
    ): ClampedPosition {
        val minX = bounds.left.toFloat()
        val maxX = (bounds.right - cardWidth.coerceAtLeast(0)).toFloat().coerceAtLeast(minX)
        val minY = bounds.top.toFloat()
        val maxY = (bounds.bottom - cardHeight.coerceAtLeast(0)).toFloat().coerceAtLeast(minY)

        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        val x = minX + nx * (maxX - minX)
        val y = minY + ny * (maxY - minY)
        return ClampedPosition(x = x, y = y, normX = nx, normY = ny)
    }

    fun formatStats(
        sample: RawStatsSample,
        autoSuffix: String,
        lowLatencySuffix: String
    ): FormattedStats {
        val resolution = if (sample.qualityWidth > 0 && sample.qualityHeight > 0) {
            val base = "${sample.qualityWidth}x${sample.qualityHeight}"
            if (sample.isAutoQualityMode) "$base ($autoSuffix)" else base
        } else {
            PLACEHOLDER
        }

        val fps = if (sample.frameRate > 0) "${sample.frameRate} fps" else PLACEHOLDER

        val effectiveBitrate = if (sample.videoBitRateBps > 0L) {
            sample.videoBitRateBps
        } else {
            sample.averageBitRateBps
        }
        val bitrate = if (effectiveBitrate > 0L) {
            String.format(Locale.US, "%.2f Mbps", effectiveBitrate / 1_000_000.0)
        } else {
            PLACEHOLDER
        }

        val showLatency = sample.isLiveMode && !sample.isDvrMode
        val latency = if (sample.liveLatencyMs >= 0L) {
            val base = String.format(Locale.US, "%.2fs", sample.liveLatencyMs / 1000.0)
            if (sample.isLiveLowLatency) "$base ($lowLatencySuffix)" else base
        } else {
            PLACEHOLDER
        }

        val bufferMs = (sample.bufferedPositionMs - sample.positionMs).coerceAtLeast(0L)
        val buffer = String.format(Locale.US, "%.2fs", bufferMs / 1000.0)

        val network = if (sample.bandwidthEstimateBps > 0L) {
            String.format(Locale.US, "%.1f Mbps", sample.bandwidthEstimateBps / 1_000_000.0)
        } else {
            PLACEHOLDER
        }

        val decoded = sample.decodedFrames.coerceAtLeast(0L)
        val dropped = sample.droppedFrames.coerceAtLeast(0L)
        val total = decoded + dropped
        val dropPct = if (decoded > 0L && total > 0L) {
            String.format(Locale.US, "%.2f%%", (dropped.toDouble() / total.toDouble()) * 100.0)
        } else {
            "0.00%"
        }
        val droppedFrames = "$dropped / $decoded ($dropPct)"

        val stateName = sample.playerStateName.ifBlank { PLACEHOLDER }
        val state = if (abs(sample.playbackRate - 1.0f) > 0.01f) {
            "$stateName • ${sample.playbackRate}x"
        } else {
            stateName
        }

        return FormattedStats(
            resolution = resolution,
            fps = fps,
            bitrate = bitrate,
            showLatency = showLatency,
            latency = latency,
            buffer = buffer,
            network = network,
            droppedFrames = droppedFrames,
            state = state
        )
    }
}

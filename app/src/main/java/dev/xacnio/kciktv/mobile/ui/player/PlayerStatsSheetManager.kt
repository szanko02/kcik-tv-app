/**
 * File: PlayerStatsSheetManager.kt
 *
 * Description: Manages the ReTwitch-style compact draggable floating "Player Statistics"
 * ("Stats for nerds") overlay mounted directly on `playerScreenContainer`.
 * Displays real-time Amazon IVS Player metrics (1s cadence), stays visible when HUD controls
 * auto-hide, isolates touch/drag gestures from PlayerGestureManager, clamps to safe bounds
 * across Portrait, Landscape (Overlay & Docked Side Chat), and Theatre (Fit & Fill) modes,
 * and auto-suppresses during MiniPlayer, Drag-to-MiniPlayer, PiP, and backgrounding.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.annotation.SuppressLint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import kotlin.math.hypot
import kotlin.math.roundToInt

class PlayerStatsSheetManager(private val activity: MobilePlayerActivity) {

    private val statsHandler = Handler(Looper.getMainLooper())
    private val activeSuppressions = mutableSetOf<PlayerStatsOverlayPolicy.HostSuppressionReason>()

    private var userEnabled: Boolean = false
    private var isTickerRunning: Boolean = false

    private var overlayView: View? = null
    private var statResolution: TextView? = null
    private var statFps: TextView? = null
    private var statBitrate: TextView? = null
    private var statLatencyRow: View? = null
    private var statLatency: TextView? = null
    private var statBuffer: TextView? = null
    private var statNetwork: TextView? = null
    private var statDroppedFrames: TextView? = null
    private var statPlayerState: TextView? = null

    private var normX: Float = 0f
    private var normY: Float = 0f
    private var isDraggingCard: Boolean = false

    private var containerLayoutListener: View.OnLayoutChangeListener? = null
    private var videoLayoutListener: View.OnLayoutChangeListener? = null
    private var cardLayoutListener: View.OnLayoutChangeListener? = null

    val isUserEnabled: Boolean
        get() = userEnabled

    fun isShowing(): Boolean =
        overlayView?.let { it.parent != null && it.visibility == View.VISIBLE } == true

    fun togglePlayerStatsOverlay() {
        if (userEnabled) {
            dismissPlayerStatsOverlay()
        } else {
            showPlayerStatsOverlay()
        }
    }

    /** Backwards-compatible alias for opening the floating player stats overlay. */
    fun showPlayerStatsSheet() {
        showPlayerStatsOverlay()
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    fun showPlayerStatsOverlay() {
        userEnabled = true
        syncLiveHostSuppressionState()
        reconcileVisibilityAndTicker()
    }

    fun dismissPlayerStatsOverlay() {
        userEnabled = false
        normX = 0f
        normY = 0f
        isDraggingCard = false
        stopTicker()
        detachLayoutListeners()
        overlayView?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
        }
        clearViewRefs()
    }

    fun setHostSuppressed(
        reason: PlayerStatsOverlayPolicy.HostSuppressionReason,
        suppressed: Boolean
    ) {
        val changed = if (suppressed) {
            activeSuppressions.add(reason)
        } else {
            activeSuppressions.remove(reason)
        }
        if (!changed && !userEnabled) return
        reconcileVisibilityAndTicker()
    }

    fun onBoundsChanged() {
        val view = overlayView ?: return
        if (view.parent == null || view.visibility != View.VISIBLE) return
        if (isDraggingCard) return
        applyNormalizedPosition(view)
        view.post {
            val current = overlayView ?: return@post
            if (current === view && current.parent != null && current.visibility == View.VISIBLE && !isDraggingCard) {
                applyNormalizedPosition(current)
            }
        }
    }

    fun applyThemeIfShowing(palette: AppThemePalette = ThemeEngine.resolve(activity, activity.prefs)) {
        if (overlayView == null) return
        statLatency?.setTextColor(palette.accent)
    }

    fun cleanup() {
        activeSuppressions.clear()
        dismissPlayerStatsOverlay()
    }

    private fun syncLiveHostSuppressionState() {
        val isMini = runCatching { activity.miniPlayerManager.isMiniPlayerMode }.getOrDefault(false)
        val isDragMini = runCatching { activity.dragToMiniPlayerManager.isDragToMiniActive }.getOrDefault(false)
        val isPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode

        if (isMini) activeSuppressions.add(PlayerStatsOverlayPolicy.HostSuppressionReason.MINI_PLAYER)
        else activeSuppressions.remove(PlayerStatsOverlayPolicy.HostSuppressionReason.MINI_PLAYER)

        if (isDragMini) activeSuppressions.add(PlayerStatsOverlayPolicy.HostSuppressionReason.DRAG_TO_MINI)
        else activeSuppressions.remove(PlayerStatsOverlayPolicy.HostSuppressionReason.DRAG_TO_MINI)

        if (isPip) activeSuppressions.add(PlayerStatsOverlayPolicy.HostSuppressionReason.PIP)
        else activeSuppressions.remove(PlayerStatsOverlayPolicy.HostSuppressionReason.PIP)
    }

    private fun reconcileVisibilityAndTicker() {
        val shouldShow = PlayerStatsOverlayPolicy.shouldBeVisible(userEnabled, activeSuppressions)
        if (!shouldShow) {
            stopTicker()
            overlayView?.visibility = View.GONE
            return
        }

        val view = ensureOverlayAttached()
        view.visibility = View.VISIBLE
        applyThemeIfShowing()
        applyNormalizedPosition(view)
        view.post {
            val current = overlayView ?: return@post
            if (current === view && current.parent != null && current.visibility == View.VISIBLE && !isDraggingCard) {
                applyNormalizedPosition(current)
            }
        }
        startTicker()
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun ensureOverlayAttached(): View {
        overlayView?.let { existing ->
            val container = activity.binding.playerScreenContainer
            if (existing.parent !== container) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                container.addView(existing)
            }
            return existing
        }

        val container = activity.binding.playerScreenContainer
        val density = activity.resources.displayMetrics.density
        val view = activity.layoutInflater.inflate(R.layout.overlay_player_stats, container, false)

        val lp = ConstraintLayout.LayoutParams(
            ConstraintLayout.LayoutParams.WRAP_CONTENT,
            ConstraintLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            leftToLeft = ConstraintLayout.LayoutParams.PARENT_ID
            rightToRight = ConstraintLayout.LayoutParams.PARENT_ID
            horizontalBias = 0f
            topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            constrainedWidth = true
            matchConstraintMaxWidth = (PlayerStatsOverlayPolicy.MAX_CARD_WIDTH_DP * density).roundToInt()
        }
        view.layoutParams = lp

        val elevationPx = PlayerStatsOverlayPolicy.computeElevationPx(density)
        ViewCompat.setElevation(view, elevationPx)
        view.translationZ = 0f

        statResolution = view.findViewById(R.id.statResolution)
        statFps = view.findViewById(R.id.statFps)
        statBitrate = view.findViewById(R.id.statBitrate)
        statLatencyRow = view.findViewById(R.id.statLatencyRow)
        statLatency = view.findViewById(R.id.statLatency)
        statBuffer = view.findViewById(R.id.statBuffer)
        statNetwork = view.findViewById(R.id.statNetwork)
        statDroppedFrames = view.findViewById(R.id.statDroppedFrames)
        statPlayerState = view.findViewById(R.id.statPlayerState)

        val header = view.findViewById<View>(R.id.playerStatsHeader)
        val btnClose = view.findViewById<View>(R.id.btnCloseStats)
        btnClose.setOnClickListener {
            dismissPlayerStatsOverlay()
        }
        header.post {
            if (overlayView !== view) return@post
            val hitRect = Rect()
            btnClose.getHitRect(hitRect)
            val expandPx = (10f * density).roundToInt()
            hitRect.left -= expandPx
            hitRect.top -= expandPx
            hitRect.right += expandPx
            hitRect.bottom += expandPx
            header.touchDelegate = TouchDelegate(hitRect, btnClose)
        }

        setupDragTouchListener(view)

        container.addView(view)
        overlayView = view
        attachLayoutListeners(container, activity.binding.videoContainer, view)
        return view
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragTouchListener(card: View) {
        val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop.toFloat()
        var downRawX = 0f
        var downRawY = 0f
        var dragStartVisualX = 0f
        var dragStartVisualY = 0f

        card.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragStartVisualX = v.left + v.translationX
                    dragStartVisualY = v.top + v.translationY
                    isDraggingCard = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDraggingCard && hypot(dx.toDouble(), dy.toDouble()) >= touchSlop) {
                        isDraggingCard = true
                    }
                    if (isDraggingCard) {
                        val bounds = computeCurrentSafeBounds()
                        val cardW = resolveCardWidth(v)
                        val cardH = resolveCardHeight(v)
                        val clamped = PlayerStatsOverlayPolicy.clampPosition(
                            rawX = dragStartVisualX + dx,
                            rawY = dragStartVisualY + dy,
                            cardWidth = cardW,
                            cardHeight = cardH,
                            bounds = bounds
                        )
                        normX = clamped.normX
                        normY = clamped.normY
                        v.translationX = clamped.x - v.left
                        v.translationY = clamped.y - v.top
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDraggingCard = false
                    true
                }
                else -> true
            }
        }
    }

    private fun attachLayoutListeners(container: View, videoContainer: View, card: View) {
        detachLayoutListeners()
        val reclampOnSizeOrBounds = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (l != ol || t != ot || r != or || b != ob) {
                val current = overlayView ?: return@OnLayoutChangeListener
                if (current === card && current.visibility == View.VISIBLE && !isDraggingCard) {
                    applyNormalizedPosition(current)
                }
            }
        }
        val cardListener = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if ((r - l) != (or - ol) || (b - t) != (ob - ot) || l != ol || t != ot) {
                if (overlayView === card && card.visibility == View.VISIBLE && !isDraggingCard) {
                    applyNormalizedPosition(card)
                }
            }
        }
        containerLayoutListener = reclampOnSizeOrBounds
        videoLayoutListener = reclampOnSizeOrBounds
        cardLayoutListener = cardListener
        container.addOnLayoutChangeListener(reclampOnSizeOrBounds)
        videoContainer.addOnLayoutChangeListener(reclampOnSizeOrBounds)
        card.addOnLayoutChangeListener(cardListener)
    }

    private fun detachLayoutListeners() {
        containerLayoutListener?.let {
            runCatching { activity.binding.playerScreenContainer.removeOnLayoutChangeListener(it) }
        }
        videoLayoutListener?.let {
            runCatching { activity.binding.videoContainer.removeOnLayoutChangeListener(it) }
        }
        cardLayoutListener?.let { listener ->
            overlayView?.removeOnLayoutChangeListener(listener)
        }
        containerLayoutListener = null
        videoLayoutListener = null
        cardLayoutListener = null
    }

    private fun resolveCardWidth(card: View): Int {
        val density = activity.resources.displayMetrics.density
        return card.width.takeIf { it > 0 }
            ?: card.measuredWidth.takeIf { it > 0 }
            ?: (PlayerStatsOverlayPolicy.MIN_CARD_WIDTH_DP * density).roundToInt()
    }

    private fun resolveCardHeight(card: View): Int {
        val density = activity.resources.displayMetrics.density
        return card.height.takeIf { it > 0 }
            ?: card.measuredHeight.takeIf { it > 0 }
            ?: (150f * density).roundToInt()
    }

    private fun computeCurrentSafeBounds(): PlayerStatsOverlayPolicy.SafeBounds {
        val container = activity.binding.playerScreenContainer
        val videoContainer = activity.binding.videoContainer
        val density = activity.resources.displayMetrics.density
        val marginPx = (PlayerStatsOverlayPolicy.DEFAULT_EDGE_MARGIN_DP * density).roundToInt()

        val isTheatre = runCatching { activity.fullscreenToggleManager.isTheatreMode }.getOrDefault(false)
        val isDockedSideChat = runCatching { activity.fullscreenToggleManager.isDockedSideChatActive() }.getOrDefault(false)
        val theatreTopBarBottom = runCatching { activity.fullscreenToggleManager.getTheatreTopBarBottomPx() }.getOrDefault(0)

        val mode = when {
            isTheatre -> PlayerStatsOverlayPolicy.LayoutMode.THEATRE
            activity.isFullscreen -> PlayerStatsOverlayPolicy.LayoutMode.LANDSCAPE_FULLSCREEN
            else -> PlayerStatsOverlayPolicy.LayoutMode.PORTRAIT
        }

        val rootInsets = ViewCompat.getRootWindowInsets(container)
        val cutout = rootInsets?.getInsets(WindowInsetsCompat.Type.displayCutout())

        val containerW = container.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val containerH = container.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
        val videoRightPx = videoContainer.right.takeIf { it > 0 } ?: containerW

        return PlayerStatsOverlayPolicy.computeSafeBounds(
            mode = mode,
            containerWidth = containerW,
            containerHeight = containerH,
            containerPaddingLeft = container.paddingLeft,
            containerPaddingTop = container.paddingTop,
            containerPaddingRight = container.paddingRight,
            containerPaddingBottom = container.paddingBottom,
            marginPx = marginPx,
            videoTopPx = videoContainer.top,
            videoRightPx = videoRightPx,
            isDockedSideChatActive = isDockedSideChat,
            drawUnderCutout = activity.prefs.drawUnderCutout,
            cutoutLeft = cutout?.left ?: 0,
            cutoutTop = cutout?.top ?: 0,
            cutoutRight = cutout?.right ?: 0,
            cutoutBottom = cutout?.bottom ?: 0,
            theatreTopBarBottomPx = theatreTopBarBottom
        )
    }

    private fun applyNormalizedPosition(card: View) {
        val bounds = computeCurrentSafeBounds()
        val pos = PlayerStatsOverlayPolicy.positionFromNormalized(
            normX = normX,
            normY = normY,
            cardWidth = resolveCardWidth(card),
            cardHeight = resolveCardHeight(card),
            bounds = bounds
        )
        card.translationX = pos.x - card.left
        card.translationY = pos.y - card.top
    }

    private val statsRunnable = object : Runnable {
        override fun run() {
            if (!isTickerRunning) return
            updateStats()
            if (isTickerRunning) {
                statsHandler.postDelayed(this, PlayerStatsOverlayPolicy.REFRESH_INTERVAL_MS)
            }
        }
    }

    private fun startTicker() {
        statsHandler.removeCallbacks(statsRunnable)
        isTickerRunning = true
        statsHandler.post(statsRunnable)
    }

    private fun stopTicker() {
        isTickerRunning = false
        statsHandler.removeCallbacks(statsRunnable)
    }

    private fun updateStats() {
        val view = overlayView ?: return
        if (view.parent == null || view.visibility != View.VISIBLE) return

        val player = activity.ivsPlayer
        val currentPlaybackMode = activity.vodManager.currentPlaybackMode
        val isDvrMode = activity.currentStreamUrl == activity.dvrPlaybackUrl && activity.dvrPlaybackUrl != null
        val isLiveMode = currentPlaybackMode == VodManager.PlaybackMode.LIVE

        val sample = if (player != null) {
            val quality = player.quality
            val stats = player.statistics
            PlayerStatsOverlayPolicy.RawStatsSample(
                qualityWidth = quality?.width ?: 0,
                qualityHeight = quality?.height ?: 0,
                isAutoQualityMode = player.isAutoQualityMode,
                frameRate = stats.frameRate,
                videoBitRateBps = stats.videoBitRate.toLong(),
                averageBitRateBps = player.averageBitrate,
                isLiveMode = isLiveMode,
                isDvrMode = isDvrMode,
                liveLatencyMs = player.liveLatency,
                isLiveLowLatency = player.isLiveLowLatency,
                bufferedPositionMs = player.bufferedPosition,
                positionMs = player.position,
                bandwidthEstimateBps = player.bandwidthEstimate,
                decodedFrames = stats.decodedFrames.toLong(),
                droppedFrames = stats.droppedFrames.toLong(),
                playerStateName = player.state.name,
                playbackRate = player.playbackRate
            )
        } else {
            PlayerStatsOverlayPolicy.RawStatsSample(
                qualityWidth = 0,
                qualityHeight = 0,
                isAutoQualityMode = false,
                frameRate = 0,
                videoBitRateBps = 0L,
                averageBitRateBps = 0L,
                isLiveMode = isLiveMode,
                isDvrMode = isDvrMode,
                liveLatencyMs = -1L,
                isLiveLowLatency = false,
                bufferedPositionMs = 0L,
                positionMs = 0L,
                bandwidthEstimateBps = 0L,
                decodedFrames = 0L,
                droppedFrames = 0L,
                playerStateName = PlayerStatsOverlayPolicy.PLACEHOLDER,
                playbackRate = 1.0f
            )
        }

        val formatted = PlayerStatsOverlayPolicy.formatStats(
            sample = sample,
            autoSuffix = activity.getString(R.string.stat_quality_auto_suffix),
            lowLatencySuffix = activity.getString(R.string.stat_low_latency_suffix)
        )

        statResolution?.text = formatted.resolution
        statFps?.text = formatted.fps
        statBitrate?.text = formatted.bitrate
        statLatencyRow?.visibility = if (formatted.showLatency) View.VISIBLE else View.GONE
        statLatency?.text = formatted.latency
        statBuffer?.text = formatted.buffer
        statNetwork?.text = formatted.network
        statDroppedFrames?.text = formatted.droppedFrames
        statPlayerState?.text = formatted.state
    }

    private fun clearViewRefs() {
        overlayView = null
        statResolution = null
        statFps = null
        statBitrate = null
        statLatencyRow = null
        statLatency = null
        statBuffer = null
        statNetwork = null
        statDroppedFrames = null
        statPlayerState = null
    }
}

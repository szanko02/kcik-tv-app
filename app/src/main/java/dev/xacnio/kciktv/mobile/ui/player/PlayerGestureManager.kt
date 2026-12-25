/**
 * File: PlayerGestureManager.kt
 *
 * Description: Manages touch gestures on the player view.
 * It handles single taps for toggling overlays, double taps (disabled/handled elsewhere),
 * and complex swipe gestures for volume/brightness control or seeking, delegating touch events appropriately.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity

class PlayerGestureManager(private val activity: MobilePlayerActivity) {

    lateinit var playerGestureDetector: GestureDetector
    private lateinit var playerScaleGestureDetector: ScaleGestureDetector
    private var isPinching = false
    private var isFreeZoomPinching = false
    private var isTouchOnSideChat = false
    private var pinchTriggeredInGesture = false
    private var cumulativePinchScale = 1.0f
    private var blockSingleFingerUntilUp = false

    // Brightness / Volume vertical swipe gesture state
    private var verticalGestureZone = PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
    private var verticalGestureLocked = false
    private var verticalGesturePointerId = MotionEvent.INVALID_POINTER_ID
    private var verticalGestureStartRawX = 0f
    private var verticalGestureStartRawY = 0f
    private var verticalGestureStartBrightness = PlayerBrightnessVolumeGesturePolicy.DEFAULT_BRIGHTNESS
    private var verticalGestureStartVolume = 0
    private var verticalGestureMaxVolume = 0
    private var hideGestureBadgeRunnable: Runnable? = null

    fun restoreWindowBrightness() {
        val window = activity.window ?: return
        val lp = window.attributes
        if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = lp
        }
    }

    fun cancelGestureFeedback() {
        hideGestureBadgeRunnable?.let { activity.mainHandler.removeCallbacks(it) }
        hideGestureBadgeRunnable = null
        verticalGestureZone = PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
        verticalGestureLocked = false
        verticalGesturePointerId = MotionEvent.INVALID_POINTER_ID
        if (activity.isPlayerBindingReady()) {
            val badge = activity.binding.gestureFeedbackBadge
            badge.animate().cancel()
            badge.visibility = View.GONE
            badge.alpha = 1f
        }
    }

    private fun isPinchZoomEligible(): Boolean {
        val isInPip = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N &&
            activity.isInPictureInPictureMode
        return VideoCutoutScalingPolicy.shouldShowScaleControls(
            isFullscreen = activity.isFullscreen,
            isTheatreMode = activity.fullscreenToggleManager.isTheatreMode,
            isInPip = isInPip,
            isMiniPlayer = activity.miniPlayerManager.isMiniPlayerMode
        )
    }

    private fun cancelSingleFingerGesture(event: MotionEvent) {
        val cancelEvent = MotionEvent.obtain(event)
        cancelEvent.action = MotionEvent.ACTION_CANCEL
        playerGestureDetector.onTouchEvent(cancelEvent)
        cancelEvent.recycle()
    }

    private fun isPointInVisibleView(view: View, rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE || view.width <= 0 || view.height <= 0) return false
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return rawX >= location[0] && rawX <= location[0] + view.width &&
            rawY >= location[1] && rawY <= location[1] + view.height
    }

    private fun isPointOnOverlayElement(rawX: Float, rawY: Float): Boolean {
        return isPointInVisibleView(activity.binding.chatOverlayContainer, rawX, rawY) ||
            isPointInVisibleView(activity.binding.predictionContainer, rawX, rawY) ||
            isPointInVisibleView(activity.binding.pinnedGiftsBlur, rawX, rawY)
    }

    private fun isPointInSideChat(rawX: Float, rawY: Float): Boolean {
        return isPointInVisibleView(activity.binding.sideChatContainer, rawX, rawY)
    }

    private fun readTopSystemInsetsPx(): Pair<Int, Int> {
        val rootInsets = ViewCompat.getRootWindowInsets(activity.binding.root)
        val statusBarTopPx = rootInsets
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
            ?.top ?: 0
        val cutoutTopPx = rootInsets
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.displayCutout())
            ?.top ?: 0
        return statusBarTopPx to cutoutTopPx
    }

    private fun readBottomSystemInsetPx(): Int {
        val rootInsets = ViewCompat.getRootWindowInsets(activity.binding.root)
        return rootInsets
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())
            ?.bottom ?: 0
    }

    private fun resolveSystemBrightnessFraction(): Float {
        return try {
            val raw = Settings.System.getInt(
                activity.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                128
            )
            if (raw in 0..255) {
                (raw / 255f).coerceIn(
                    PlayerBrightnessVolumeGesturePolicy.MIN_BRIGHTNESS,
                    PlayerBrightnessVolumeGesturePolicy.MAX_BRIGHTNESS
                )
            } else {
                PlayerBrightnessVolumeGesturePolicy.DEFAULT_BRIGHTNESS
            }
        } catch (_: Exception) {
            PlayerBrightnessVolumeGesturePolicy.DEFAULT_BRIGHTNESS
        }
    }

    private fun showGestureFeedback(
        zone: PlayerBrightnessVolumeGesturePolicy.GestureZone,
        percent: Int
    ) {
        val badge = activity.binding.gestureFeedbackBadge
        hideGestureBadgeRunnable?.let { activity.mainHandler.removeCallbacks(it) }
        hideGestureBadgeRunnable = null
        badge.animate().cancel()
        badge.alpha = 1f
        badge.visibility = View.VISIBLE

        val iconRes = when (zone) {
            PlayerBrightnessVolumeGesturePolicy.GestureZone.BRIGHTNESS -> R.drawable.ic_brightness
            PlayerBrightnessVolumeGesturePolicy.GestureZone.VOLUME -> {
                if (percent <= 0) R.drawable.ic_volume_off else R.drawable.ic_volume_on
            }
            PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE -> return
        }
        activity.binding.gestureFeedbackIcon.setImageResource(iconRes)
        activity.binding.gestureFeedbackText.text = "$percent%"
    }

    private fun scheduleHideGestureFeedback(delayMs: Long = 800L) {
        hideGestureBadgeRunnable?.let { activity.mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            val badge = activity.binding.gestureFeedbackBadge
            if (badge.visibility == View.VISIBLE) {
                badge.animate()
                    .alpha(0f)
                    .setDuration(150L)
                    .withEndAction {
                        badge.visibility = View.GONE
                        badge.alpha = 1f
                    }
                    .start()
            }
        }
        hideGestureBadgeRunnable = runnable
        activity.mainHandler.postDelayed(runnable, delayMs)
    }

    private fun resetVerticalGestureState(hideBadgeNow: Boolean = false) {
        val wasLocked = verticalGestureLocked
        verticalGestureZone = PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
        verticalGestureLocked = false
        verticalGesturePointerId = MotionEvent.INVALID_POINTER_ID
        if (wasLocked || hideBadgeNow) {
            scheduleHideGestureFeedback(if (hideBadgeNow) 0L else 800L)
        }
    }

    private fun resolveScreenDimensions(): Pair<Int, Int> {
        var screenWidth = activity.binding.root.width
        var screenHeight = activity.binding.root.height
        if (screenWidth == 0) screenWidth = activity.resources.displayMetrics.widthPixels
        if (screenHeight == 0) screenHeight = activity.resources.displayMetrics.heightPixels
        return screenWidth to screenHeight
    }

    @SuppressLint("ClickableViewAccessibility")
    fun setupPlayerGestureDetector() {
        playerScaleGestureDetector = ScaleGestureDetector(
            activity,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    if (activity.videoZoomController.isFreeZoomAvailable()) {
                        if (!activity.videoZoomController.onScaleBegin()) return false
                        isPinching = true
                        isFreeZoomPinching = true
                        blockSingleFingerUntilUp = true
                        return true
                    }
                    if (activity.prefs.videoPinchToZoomEnabled) return false
                    if (!isPinchZoomEligible()) return false
                    isPinching = true
                    isFreeZoomPinching = false
                    blockSingleFingerUntilUp = true
                    pinchTriggeredInGesture = false
                    cumulativePinchScale = 1.0f
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    if (isFreeZoomPinching) {
                        return activity.videoZoomController.onScale(detector)
                    }
                    if (!isPinchZoomEligible()) return false
                    if (pinchTriggeredInGesture) return true
                    val factor = detector.scaleFactor
                    if (factor.isFinite() && factor > 0f) {
                        cumulativePinchScale *= factor
                        val currentMode = VideoCutoutScalingPolicy.fromPref(activity.prefs.fullscreenResizeMode)
                        val nextMode = VideoCutoutScalingPolicy.resolvePinchScaleMode(
                            cumulativePinchScale,
                            currentMode
                        )
                        if (nextMode != null) {
                            pinchTriggeredInGesture = true
                            activity.fullscreenToggleManager.setFullscreenResizeMode(
                                nextMode,
                                showFeedback = true
                            )
                        }
                    }
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    if (isFreeZoomPinching) {
                        activity.videoZoomController.onScaleEnd()
                    }
                    isPinching = false
                    isFreeZoomPinching = false
                }
            }
        )

        // Initialize Gesture Detector for Rewind and Player Controls
        playerGestureDetector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isPinching || blockSingleFingerUntilUp) return false
                // Ignore taps if an overlay was just hidden (e.g. closing pinned message)
                if (System.currentTimeMillis() - activity.overlayManager.lastOverlayHideTime < 500) {
                    return false
                }

                // Check if tap is on overlay elements (pinned message, prediction, poll, pinned gifts)
                if (isPointOnOverlayElement(e.rawX, e.rawY)) {
                    // Tap is on overlay element, don't toggle video overlay
                    return false
                }
                
                if (activity.binding.playPauseOverlay.visibility == View.VISIBLE || activity.binding.videoOverlay.visibility == View.VISIBLE) {
                    activity.hideOverlay()
                    activity.stopProgressUpdater()
                } else {
                    activity.showOverlay()
                    activity.startProgressUpdater()
                }
                return true
            }
            
            override fun onDoubleTap(e: MotionEvent): Boolean {
                 if (isPinching || blockSingleFingerUntilUp) return false
                 if (!isTouchOnSideChat && activity.videoZoomController.onDoubleTap()) return true
                 // Double tap rewind disabled
                 return super.onDoubleTap(e)
            }

            override fun onLongPress(e: MotionEvent) {
                 if (isPinching || blockSingleFingerUntilUp) return
                 try {
                     // Handle Theatre Mode Fit/Fill resizing on long press
                     if (activity.fullscreenToggleManager.isTheatreMode) {
                         activity.fullscreenToggleManager.toggleTheatreFitMode(showFeedback = true)
                     }
                 } catch (e: Exception) {
                     // Safety catch
                 }
            }
            
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (isPinching || blockSingleFingerUntilUp || verticalGestureLocked) return false
                if (!isTouchOnSideChat && activity.videoZoomController.isZoomed) {
                    return activity.videoZoomController.onPan(-distanceX, -distanceY)
                }
                if (e1 == null) return false
                
                val deltaX = e2.rawX - e1.rawX
                val deltaY = e2.rawY - e1.rawY
                
                val isLandscapeConfig = activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                val isFullscreen = activity.isFullscreen
                val isTheatreMode = activity.fullscreenToggleManager.isTheatreMode
                val isSideChatVisible = activity.fullscreenToggleManager.isSideChatVisible

                val (screenWidth, screenHeight) = resolveScreenDimensions()
                val isVisualLandscape = screenWidth > screenHeight
                val effectiveLandscape = isLandscapeConfig || (isFullscreen && !isTheatreMode) || isVisualLandscape
                val density = activity.resources.displayMetrics.density

                if (effectiveLandscape) {
                     android.util.Log.d("PlayerGesture", "onScroll: deltaX=$deltaX, deltaY=$deltaY, isSideChatVisible=$isSideChatVisible, effectiveLandscape=true (conf=$isLandscapeConfig, full=$isFullscreen, vis=$isVisualLandscape)")
                }

                // In landscape, prioritize horizontal swipes for chat (split-view)
                if (effectiveLandscape) {
                    if (kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY) * 1.1) {
                        // Open Chat (Swipe Left)
                        // Ignore if swipe starts from the right edge (Nav Gesture protection)
                        if (deltaX < -20 && !isSideChatVisible) {
                            android.util.Log.d("PlayerGesture", "onScroll: Open Chat Triggered")
                            // Removing edge check to allow opening chat if app receives the touch
                            activity.fullscreenToggleManager.showSideChat()
                            return true
                        }
                        // Hide Chat (Swipe Right)
                        if (deltaX > 20 && isSideChatVisible) {
                            android.util.Log.d("PlayerGesture", "onScroll: Hide Chat Triggered")
                            activity.fullscreenToggleManager.hideSideChat()
                            return true
                        }
                        // Consume horizontal moves anyway to block overlay tap
                        return true
                    } else if (kotlin.math.abs(deltaY) > kotlin.math.abs(deltaX) * 1.1) {
                        // Vertical Swipe -> Exit Fullscreen if eligible
                        if (deltaY > 0) {
                            val (statusBarTopPx, cutoutTopPx) = readTopSystemInsetsPx()
                            if (FullscreenSwipeGesturePolicy.isWithinSystemTopGuard(
                                    startRawY = e1.rawY,
                                    density = density,
                                    statusBarTopInsetPx = statusBarTopPx,
                                    cutoutTopInsetPx = cutoutTopPx
                                )
                            ) {
                                return false
                            }

                            if (activity.fullscreenToggleManager.isTheatreMode &&
                                deltaY >= FullscreenSwipeGesturePolicy.scrollExitThresholdPx(density)
                            ) {
                                return true
                            }

                            val touchStartedOnSideChat = isTouchOnSideChat || isPointInSideChat(e1.rawX, e1.rawY)
                            if (FullscreenSwipeGesturePolicy.shouldExitOnScroll(
                                    mode = activity.prefs.fullscreenSwipeDownMode,
                                    startRawY = e1.rawY,
                                    deltaX = deltaX,
                                    deltaY = deltaY,
                                    density = density,
                                    screenHeightPx = screenHeight,
                                    statusBarTopInsetPx = statusBarTopPx,
                                    cutoutTopInsetPx = cutoutTopPx,
                                    isFullscreen = isFullscreen,
                                    isTheatreMode = activity.fullscreenToggleManager.isTheatreMode,
                                    isTouchOnSideChat = touchStartedOnSideChat,
                                    isZoomed = activity.videoZoomController.isZoomed
                                )
                            ) {
                                activity.fullscreenToggleManager.exitFullscreen()
                                return true
                            }
                        }

                        // Swipe Up -> Go Back (Close Player)
                        if (deltaY < -50 && !isFullscreen && !effectiveLandscape) {
                             activity.onBackPressedDispatcher.onBackPressed()
                             return true
                        }
                    }
                }
                return false
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                 if (isPinching || blockSingleFingerUntilUp || verticalGestureLocked) return false
                 if (!isTouchOnSideChat && activity.videoZoomController.isZoomed) return true
                 if (e1 == null) return false

                 val deltaX = e2.rawX - e1.rawX
                 val deltaY = e2.rawY - e1.rawY

                 val isLandscapeConfig = activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                 val isFullscreen = activity.isFullscreen
                 val isTheatreMode = activity.fullscreenToggleManager.isTheatreMode

                 val (screenWidth, screenHeight) = resolveScreenDimensions()
                 val isVisualLandscape = screenWidth > screenHeight
                 val effectiveLandscape = isLandscapeConfig || (isFullscreen && !isTheatreMode) || isVisualLandscape
                 val density = activity.resources.displayMetrics.density

                 if (effectiveLandscape) {
                     android.util.Log.d("PlayerGesture", "onFling: deltaX=$deltaX, deltaY=$deltaY, effectiveLandscape=true")
                 }

                // In landscape, prioritize horizontal swipes for chat (split-view)
                if (effectiveLandscape) {
                     if (kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY)) {
                         if (deltaX < -30 && !activity.fullscreenToggleManager.isSideChatVisible) {
                             android.util.Log.d("PlayerGesture", "onFling: Open Chat Triggered")
                             // Removing edge check to allow opening chat if app receives the touch
                             activity.fullscreenToggleManager.showSideChat()
                             return true
                         }
                         if (deltaX > 30 && activity.fullscreenToggleManager.isSideChatVisible) {
                             android.util.Log.d("PlayerGesture", "onFling: Hide Chat Triggered")
                             activity.fullscreenToggleManager.hideSideChat()
                             return true
                         }
                         return true
                     }
                 }

                 // Don't handle fling if it started on overlay elements (except side chat which we handle above)
                 if (isPointOnOverlayElement(e1.rawX, e1.rawY)) return false

                 // Ignore if starting from top system edge (Notification Shade / Cutout)
                 val (statusBarTopPx, cutoutTopPx) = readTopSystemInsetsPx()
                 if (FullscreenSwipeGesturePolicy.isWithinSystemTopGuard(
                         startRawY = e1.rawY,
                         density = density,
                         statusBarTopInsetPx = statusBarTopPx,
                         cutoutTopInsetPx = cutoutTopPx
                     )
                 ) {
                     return false
                 }

                 if (kotlin.math.abs(deltaY) > kotlin.math.abs(deltaX) &&
                     deltaY >= FullscreenSwipeGesturePolicy.flingExitThresholdPx(density) &&
                     kotlin.math.abs(velocityY) > FullscreenSwipeGesturePolicy.FLING_MIN_VELOCITY_PX_PER_SEC
                 ) {
                      if (activity.fullscreenToggleManager.isTheatreMode) {
                          return true
                      }

                      val touchStartedOnSideChat = isTouchOnSideChat || isPointInSideChat(e1.rawX, e1.rawY)
                      if (FullscreenSwipeGesturePolicy.shouldExitOnFling(
                              mode = activity.prefs.fullscreenSwipeDownMode,
                              startRawY = e1.rawY,
                              deltaX = deltaX,
                              deltaY = deltaY,
                              velocityY = velocityY,
                              density = density,
                              screenHeightPx = screenHeight,
                              statusBarTopInsetPx = statusBarTopPx,
                              cutoutTopInsetPx = cutoutTopPx,
                              isFullscreen = isFullscreen,
                              isTheatreMode = activity.fullscreenToggleManager.isTheatreMode,
                              isTouchOnSideChat = touchStartedOnSideChat,
                              isZoomed = activity.videoZoomController.isZoomed
                          )
                      ) {
                          activity.fullscreenToggleManager.exitFullscreen()
                          return true
                      }
                      // Portrait swipe-down is handled by DragToMiniPlayerManager via touch events
                  }

                 // Swipe Up (portrait) → enter fullscreen
                 if (kotlin.math.abs(deltaY) > kotlin.math.abs(deltaX) && deltaY < -150 && kotlin.math.abs(velocityY) > 100) {
                     if (!effectiveLandscape && !activity.isFullscreen && !activity.fullscreenToggleManager.isTheatreMode) {
                         activity.fullscreenToggleManager.enterFullscreen()
                         return true
                     }
                 }

                 return false
            }

        })

        val touchListener = View.OnTouchListener { view, event ->
            val dragManager = activity.dragToMiniPlayerManager
            val action = event.actionMasked
            isTouchOnSideChat = view === activity.binding.sideChatContainer

            if (action == MotionEvent.ACTION_DOWN) {
                isPinching = false
                isFreeZoomPinching = false
                pinchTriggeredInGesture = false
                cumulativePinchScale = 1.0f
                blockSingleFingerUntilUp = false
                verticalGestureZone = PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
                verticalGestureLocked = false
            }

            // Map playerView local coords back to unscaled videoContainer viewport coords so
            // live scale/translation updates on playerView never create a touch feedback loop.
            val container = activity.binding.videoContainer
            val needsMatrixMap = view === activity.binding.playerView &&
                (!view.matrix.isIdentity || view.left != 0 || view.top != 0)
            val detectorEvent = if (needsMatrixMap) {
                MotionEvent.obtain(event).apply {
                    transform(view.matrix)
                    offsetLocation(
                        (view.left - container.scrollX).toFloat(),
                        (view.top - container.scrollY).toFloat()
                    )
                }
            } else {
                event
            }

            try {
                val canPinchVideo = !isTouchOnSideChat &&
                    (activity.videoZoomController.isFreeZoomAvailable() ||
                        (!activity.prefs.videoPinchToZoomEnabled && isPinchZoomEligible()))
                if (canPinchVideo) {
                    playerScaleGestureDetector.onTouchEvent(detectorEvent)
                }

                val isMultiTouch = event.pointerCount > 1 ||
                    action == MotionEvent.ACTION_POINTER_DOWN ||
                    action == MotionEvent.ACTION_POINTER_UP

                if (isMultiTouch) {
                    val wasVerticalLocked = verticalGestureLocked
                    if (verticalGestureZone != PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE || wasVerticalLocked) {
                        resetVerticalGestureState(hideBadgeNow = true)
                    }
                    if (!canPinchVideo && wasVerticalLocked) {
                        blockSingleFingerUntilUp = true
                        cancelSingleFingerGesture(detectorEvent)
                        return@OnTouchListener true
                    }
                }

                if (canPinchVideo && (isMultiTouch || isPinching || playerScaleGestureDetector.isInProgress)) {
                    resetVerticalGestureState(hideBadgeNow = true)
                    if (!blockSingleFingerUntilUp) {
                        blockSingleFingerUntilUp = true
                        cancelSingleFingerGesture(detectorEvent)
                    }
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        if (isFreeZoomPinching) {
                            activity.videoZoomController.onScaleEnd()
                        }
                        isPinching = false
                        isFreeZoomPinching = false
                        pinchTriggeredInGesture = false
                        cumulativePinchScale = 1.0f
                        blockSingleFingerUntilUp = false
                    }
                    return@OnTouchListener true
                }

                if (blockSingleFingerUntilUp) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        if (isFreeZoomPinching) {
                            activity.videoZoomController.onScaleEnd()
                        }
                        isPinching = false
                        isFreeZoomPinching = false
                        pinchTriggeredInGesture = false
                        cumulativePinchScale = 1.0f
                        blockSingleFingerUntilUp = false
                    }
                    return@OnTouchListener true
                }

                when (action) {
                    MotionEvent.ACTION_DOWN -> {
                        // Snapshot potential brightness/volume vertical gesture zone on videoContainer
                        if (!isTouchOnSideChat &&
                            !isPointOnOverlayElement(event.rawX, event.rawY) &&
                            !isPointInSideChat(event.rawX, event.rawY)
                        ) {
                            val containerLoc = IntArray(2)
                            container.getLocationOnScreen(containerLoc)
                            val localX = event.rawX - containerLoc[0]
                            val localY = event.rawY - containerLoc[1]
                            val (screenWidth, screenHeight) = resolveScreenDimensions()
                            val isVisualLandscape = screenWidth > screenHeight
                            val isInPip = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N &&
                                activity.isInPictureInPictureMode
                            val (statusBarTopPx, cutoutTopPx) = readTopSystemInsetsPx()
                            val navBarBottomPx = readBottomSystemInsetPx()
                            val zone = PlayerBrightnessVolumeGesturePolicy.resolveEligibleZone(
                                startX = localX,
                                startY = localY,
                                widthPx = container.width.takeIf { it > 0 } ?: screenWidth,
                                heightPx = container.height.takeIf { it > 0 } ?: screenHeight,
                                density = activity.resources.displayMetrics.density,
                                gesturesEnabled = activity.prefs.playerGesturesEnabled,
                                verticalGesturesEnabled = activity.prefs.playerVerticalGesturesEnabled,
                                isFullscreen = activity.isFullscreen,
                                isTheatreMode = activity.fullscreenToggleManager.isTheatreMode,
                                isVisualLandscape = isVisualLandscape,
                                statusBarTopInsetPx = statusBarTopPx,
                                cutoutTopInsetPx = cutoutTopPx,
                                navBarBottomInsetPx = navBarBottomPx,
                                isInPip = isInPip,
                                isMiniPlayer = activity.miniPlayerManager.isMiniPlayerMode,
                                isZoomed = activity.videoZoomController.isZoomed,
                                isTouchOnSideChat = isTouchOnSideChat
                            )
                            if (zone != PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE) {
                                verticalGestureZone = zone
                                verticalGesturePointerId = event.getPointerId(0)
                                verticalGestureStartRawX = event.rawX
                                verticalGestureStartRawY = event.rawY
                                when (zone) {
                                    PlayerBrightnessVolumeGesturePolicy.GestureZone.BRIGHTNESS -> {
                                        verticalGestureStartBrightness =
                                            PlayerBrightnessVolumeGesturePolicy.resolveInitialBrightness(
                                                windowBrightness = activity.window.attributes.screenBrightness,
                                                fallbackSystemBrightness = resolveSystemBrightnessFraction()
                                            )
                                    }
                                    PlayerBrightnessVolumeGesturePolicy.GestureZone.VOLUME -> {
                                        val audioManager = activity.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                        verticalGestureMaxVolume =
                                            audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
                                        verticalGestureStartVolume =
                                            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                                    }
                                    PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE -> Unit
                                }
                            }
                        }

                        // Always notify drag manager of touch start
                        dragManager.onTouchDown(event.rawX, event.rawY)
                        // Always pass to gesture detector so it can track onDown
                        playerGestureDetector.onTouchEvent(detectorEvent)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!dragManager.isDragToMiniActive &&
                            verticalGestureZone != PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
                        ) {
                            val activePointerIndex = if (verticalGesturePointerId != MotionEvent.INVALID_POINTER_ID) {
                                event.findPointerIndex(verticalGesturePointerId)
                            } else {
                                -1
                            }
                            if (event.pointerCount > 1 || activePointerIndex < 0) {
                                resetVerticalGestureState(hideBadgeNow = true)
                            }
                        }
                        if (!dragManager.isDragToMiniActive &&
                            verticalGestureZone != PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
                        ) {
                            val deltaX = event.rawX - verticalGestureStartRawX
                            val deltaY = event.rawY - verticalGestureStartRawY
                            val density = activity.resources.displayMetrics.density

                            if (!verticalGestureLocked) {
                                if (PlayerBrightnessVolumeGesturePolicy.isVerticalGesture(deltaX, deltaY, density)) {
                                    verticalGestureLocked = true
                                    cancelSingleFingerGesture(detectorEvent)
                                } else if (kotlin.math.abs(deltaX) > PlayerBrightnessVolumeGesturePolicy.startSlopPx(density) &&
                                    kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY)
                                ) {
                                    // Horizontal swipe (e.g. side chat) — disarm vertical gesture
                                    verticalGestureZone = PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
                                    verticalGesturePointerId = MotionEvent.INVALID_POINTER_ID
                                }
                            }

                            if (verticalGestureLocked) {
                                val containerHeight = container.height.takeIf { it > 0 }
                                    ?: resolveScreenDimensions().second
                                val fullRangePx = PlayerBrightnessVolumeGesturePolicy.computeFullRangePx(
                                    containerHeightPx = containerHeight,
                                    density = density
                                )
                                when (verticalGestureZone) {
                                    PlayerBrightnessVolumeGesturePolicy.GestureZone.BRIGHTNESS -> {
                                        val nextBrightness = PlayerBrightnessVolumeGesturePolicy.computeBrightness(
                                            startBrightness = verticalGestureStartBrightness,
                                            deltaY = deltaY,
                                            fullRangePx = fullRangePx
                                        )
                                        val lp = activity.window.attributes
                                        lp.screenBrightness = nextBrightness
                                        activity.window.attributes = lp
                                        showGestureFeedback(
                                            PlayerBrightnessVolumeGesturePolicy.GestureZone.BRIGHTNESS,
                                            PlayerBrightnessVolumeGesturePolicy.brightnessToPercent(nextBrightness)
                                        )
                                    }
                                    PlayerBrightnessVolumeGesturePolicy.GestureZone.VOLUME -> {
                                        val audioManager = activity.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                        if (audioManager != null && verticalGestureMaxVolume > 0) {
                                            val nextVolume = PlayerBrightnessVolumeGesturePolicy.computeVolume(
                                                startVolume = verticalGestureStartVolume,
                                                maxVolume = verticalGestureMaxVolume,
                                                deltaY = deltaY,
                                                fullRangePx = fullRangePx
                                            )
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                                            showGestureFeedback(
                                                PlayerBrightnessVolumeGesturePolicy.GestureZone.VOLUME,
                                                PlayerBrightnessVolumeGesturePolicy.volumeToPercent(
                                                    nextVolume,
                                                    verticalGestureMaxVolume
                                                )
                                            )
                                        }
                                    }
                                    PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE -> Unit
                                }
                                return@OnTouchListener true
                            }
                        }

                        if (dragManager.isDragToMiniActive) {
                            // Drag-to-mini is actively handling - don't pass to gesture detector
                            dragManager.onTouchMove(event.rawX, event.rawY)
                        } else {
                            // Check if drag manager wants to start handling this
                            val handled = dragManager.onTouchMove(event.rawX, event.rawY)
                            if (!handled) {
                                // Drag manager isn't interested, pass to gesture detector
                                playerGestureDetector.onTouchEvent(detectorEvent)
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (verticalGestureLocked) {
                            resetVerticalGestureState(hideBadgeNow = false)
                            return@OnTouchListener true
                        }
                        verticalGestureZone = PlayerBrightnessVolumeGesturePolicy.GestureZone.NONE
                        verticalGesturePointerId = MotionEvent.INVALID_POINTER_ID

                        if (dragManager.isDragToMiniActive) {
                            // Drag-to-mini was active, let it handle the release
                            dragManager.onTouchUp(event.rawY)
                        } else {
                            // Normal flow - pass to gesture detector
                            playerGestureDetector.onTouchEvent(detectorEvent)
                            // Overlay auto-hide timer
                            if (action == MotionEvent.ACTION_UP) {
                                if (activity.binding.videoOverlay.visibility == View.VISIBLE ||
                                    activity.binding.playPauseOverlay.visibility == View.VISIBLE
                                ) {
                                    activity.mainHandler.removeCallbacks(activity.getHideOverlayRunnable())
                                    activity.mainHandler.postDelayed(activity.getHideOverlayRunnable(), 3000)
                                }
                            }
                        }
                    }
                    else -> {
                        playerGestureDetector.onTouchEvent(detectorEvent)
                    }
                }
                true
            } finally {
                if (detectorEvent !== event) {
                    detectorEvent.recycle()
                }
            }
        }
        
        activity.binding.playerView.setOnTouchListener(touchListener)
        activity.binding.playPauseOverlay.setOnTouchListener(touchListener)
        activity.binding.videoOverlay.setOnTouchListener(touchListener)
        activity.binding.sideChatContainer.setOnTouchListener(touchListener)
        activity.binding.videoContainer.setOnTouchListener(touchListener)
        
        // Setup Rewind Button
        activity.binding.rewindButton.setOnClickListener {
            activity.handleRewindRequest()
        }
    }
}

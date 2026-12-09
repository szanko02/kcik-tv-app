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
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
                if (isPinching || blockSingleFingerUntilUp) return false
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
                 if (isPinching || blockSingleFingerUntilUp) return false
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

                if (canPinchVideo && (isMultiTouch || isPinching || playerScaleGestureDetector.isInProgress)) {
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
                        // Always notify drag manager of touch start
                        dragManager.onTouchDown(event.rawX, event.rawY)
                        // Always pass to gesture detector so it can track onDown
                        playerGestureDetector.onTouchEvent(detectorEvent)
                    }
                    MotionEvent.ACTION_MOVE -> {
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

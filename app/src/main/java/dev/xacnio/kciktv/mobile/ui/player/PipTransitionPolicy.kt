package dev.xacnio.kciktv.mobile.ui.player

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin state and geometry policy for Picture-in-Picture (PiP) entry,
 * `sourceRectHint` sanitization, dismiss-vs-expand classification, and post-PiP UI restoration.
 *
 * Kept free of Android framework types so every decision branch can be unit-tested on the JVM.
 */
object PipTransitionPolicy {

    const val MIN_ASPECT_RATIO = 1f / 2.39f
    const val MAX_ASPECT_RATIO = 2.39f
    const val MIN_SOURCE_RECT_DIM_PX = 16
    const val MIN_FULL_WINDOW_SHORT_EDGE_DP = 300
    const val ANDROID_S_API_LEVEL = 31

    data class RectBounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val isEmpty: Boolean get() = width <= 0 || height <= 0
    }

    data class PipEligibilityInput(
        val pipSupported: Boolean,
        val autoPipPrefEnabled: Boolean,
        val hasCurrentChannel: Boolean,
        val isStreamActive: Boolean,
        val isStreamPlaying: Boolean,
        val isAudioOnlyActive: Boolean,
        val isTheatreMode: Boolean,
        val isErrorStateActive: Boolean,
        val isPlayerScreenVisible: Boolean,
        val isPlayerViewAttachedAndVisible: Boolean,
        val isFeedVisible: Boolean,
        val isDragToMiniActive: Boolean,
        val isMiniPlayerMode: Boolean,
        val isSourceRectValid: Boolean
    )

    enum class PipExitAction {
        EXPLICIT_AUDIO_SWITCH,
        DISMISSED_TO_BACKGROUND,
        EXPANDED_TO_FOREGROUND
    }

    enum class PipRestoreMode {
        CLOSE_MINI_PLAYER,
        MINI_PLAYER,
        THEATRE,
        FULLSCREEN_LANDSCAPE,
        FULLSCREEN_WITH_SIDE_CHAT,
        TABLET_SPLIT_SIDE_CHAT,
        PORTRAIT_PLAYER,
        BACKGROUND_SCREEN_ONLY
    }

    /**
     * Manual PiP entry (button / Video Settings / external browser handoff).
     * Works in full player, theatre mode, and mini-player as long as a real video surface is visible.
     */
    fun canEnterPipManually(input: PipEligibilityInput): Boolean {
        return input.pipSupported &&
            input.hasCurrentChannel &&
            input.isStreamActive &&
            !input.isAudioOnlyActive &&
            !input.isErrorStateActive &&
            input.isPlayerScreenVisible &&
            input.isPlayerViewAttachedAndVisible &&
            !input.isFeedVisible &&
            !input.isDragToMiniActive
    }

    /**
     * Whether Android 12+ `PictureInPictureParams.Builder.setAutoEnterEnabled(true)` should be armed.
     * Requires active video playback and a valid on-screen source rect so SystemUI never crops
     * a transparent/offscreen area during swipe-to-home.
     */
    fun shouldArmAutoEnter(input: PipEligibilityInput): Boolean {
        return input.pipSupported &&
            input.autoPipPrefEnabled &&
            input.hasCurrentChannel &&
            input.isStreamPlaying &&
            !input.isAudioOnlyActive &&
            !input.isTheatreMode &&
            !input.isErrorStateActive &&
            input.isPlayerScreenVisible &&
            input.isPlayerViewAttachedAndVisible &&
            !input.isFeedVisible &&
            !input.isDragToMiniActive &&
            input.isSourceRectValid
    }

    /**
     * Whether `onUserLeaveHint()` should manually invoke `enterPictureInPictureMode()`.
     * On API 31+ when `setAutoEnterEnabled(true)` is already armed, returns false to avoid
     * duplicate/conflicting PiP entry and false rollback races with the system swipe-to-PiP transition.
     */
    fun shouldEnterPipOnUserLeaveHint(
        sdkInt: Int,
        autoEnterArmed: Boolean,
        input: PipEligibilityInput
    ): Boolean {
        if (sdkInt >= ANDROID_S_API_LEVEL && autoEnterArmed) {
            return false
        }
        return input.pipSupported &&
            input.autoPipPrefEnabled &&
            input.hasCurrentChannel &&
            input.isStreamActive &&
            !input.isAudioOnlyActive &&
            !input.isTheatreMode &&
            !input.isErrorStateActive &&
            input.isPlayerScreenVisible &&
            input.isPlayerViewAttachedAndVisible &&
            !input.isFeedVisible &&
            !input.isDragToMiniActive
    }

    /**
     * Legacy Android 8–11 (API 26–30) `onStop()` auto-PiP fallback guard.
     */
    fun shouldEnterPipOnLegacyStop(
        sdkInt: Int,
        isAlreadyInPip: Boolean,
        exitedPipMode: Boolean,
        input: PipEligibilityInput
    ): Boolean {
        if (sdkInt < 26 || sdkInt >= ANDROID_S_API_LEVEL) return false
        if (isAlreadyInPip || exitedPipMode) return false
        return input.pipSupported &&
            input.autoPipPrefEnabled &&
            input.hasCurrentChannel &&
            input.isStreamPlaying &&
            !input.isAudioOnlyActive &&
            !input.isTheatreMode &&
            !input.isErrorStateActive &&
            input.isPlayerScreenVisible &&
            input.isPlayerViewAttachedAndVisible &&
            !input.isFeedVisible &&
            !input.isDragToMiniActive
    }

    /**
     * Intersects [primary] (e.g. inner `SurfaceView` visible rect) with [clip] (e.g. `videoContainer`
     * visible rect). Returns null if either is null or their intersection is empty.
     */
    fun intersectRects(primary: RectBounds?, clip: RectBounds?): RectBounds? {
        if (primary == null || clip == null || primary.isEmpty || clip.isEmpty) return null
        val left = max(primary.left, clip.left)
        val top = max(primary.top, clip.top)
        val right = min(primary.right, clip.right)
        val bottom = min(primary.bottom, clip.bottom)
        val intersected = RectBounds(left, top, right, bottom)
        return if (intersected.isEmpty) null else intersected
    }

    /**
     * Validates and clamps a candidate `sourceRectHint` against window bounds.
     * Rejects offscreen, animating, scaled, zoomed, floating/PiP-sized, detached, or tiny rects
     * that would make SystemUI crop transparent or off-screen pixels during PiP entry.
     */
    fun sanitizeSourceRectHint(
        rect: RectBounds?,
        windowWidth: Int,
        windowHeight: Int,
        containerTranslationY: Float,
        videoScaleX: Float,
        videoScaleY: Float,
        isPlayerScreenVisible: Boolean,
        isPlayerViewAttachedAndVisible: Boolean,
        isDragToMiniActive: Boolean,
        isInPipMode: Boolean = false,
        windowOriginX: Int = 0,
        windowOriginY: Int = 0,
        minWindowShortEdgePx: Int = MIN_SOURCE_RECT_DIM_PX,
        playerScaleX: Float = 1f,
        playerScaleY: Float = 1f
    ): RectBounds? {
        if (isInPipMode) return null
        if (!isPlayerScreenVisible || !isPlayerViewAttachedAndVisible || isDragToMiniActive) {
            return null
        }
        if (windowOriginX != 0 || windowOriginY != 0) return null
        if (abs(containerTranslationY) > 1f) return null
        if (abs(videoScaleX - 1f) > 0.01f || abs(videoScaleY - 1f) > 0.01f) return null
        if (abs(playerScaleX - 1f) > 0.01f || abs(playerScaleY - 1f) > 0.01f) return null
        if (rect == null || rect.isEmpty || windowWidth <= 0 || windowHeight <= 0) return null
        val effectiveMinShortEdge = max(MIN_SOURCE_RECT_DIM_PX, minWindowShortEdgePx)
        if (min(windowWidth, windowHeight) < effectiveMinShortEdge) return null

        val clampedLeft = max(0, min(rect.left, windowWidth))
        val clampedTop = max(0, min(rect.top, windowHeight))
        val clampedRight = max(clampedLeft, min(rect.right, windowWidth))
        val clampedBottom = max(clampedTop, min(rect.bottom, windowHeight))

        val clamped = RectBounds(clampedLeft, clampedTop, clampedRight, clampedBottom)
        if (clamped.width < MIN_SOURCE_RECT_DIM_PX || clamped.height < MIN_SOURCE_RECT_DIM_PX) {
            return null
        }
        return clamped
    }

    /**
     * Fits a sanitized container rect to the exact PiP target aspect ratio (centered inside the
     * container, matching `ResizeMode.FIT`). Prevents Android 12+ `PipTransition` from receiving a
     * split-screen or ultrawide `sourceRectHint` whose aspect ratio disagrees with `setAspectRatio`
     * (e.g. docked side chat `1560x1080` with a `16:9` stream), which otherwise causes crop/leash
     * desync on `SurfaceView`.
     */
    fun fitSourceRectToAspectRatio(
        rect: RectBounds?,
        aspectWidth: Int,
        aspectHeight: Int
    ): RectBounds? {
        if (rect == null || rect.isEmpty) return null
        if (aspectWidth <= 0 || aspectHeight <= 0) return rect
        val rectW = rect.width
        val rectH = rect.height
        if (rectW < MIN_SOURCE_RECT_DIM_PX || rectH < MIN_SOURCE_RECT_DIM_PX) return null

        val targetRatio = aspectWidth.toFloat() / aspectHeight.toFloat()
        val rectRatio = rectW.toFloat() / rectH.toFloat()
        if (abs(rectRatio - targetRatio) / targetRatio <= 0.02f) {
            return rect
        }

        val fitted = if (rectRatio < targetRatio) {
            // Container is taller/narrower than the video (e.g. docked side chat in landscape):
            // video spans full container width and is vertically centered.
            val fittedH = (rectW / targetRatio).roundToInt().coerceIn(0, rectH)
            val top = rect.top + (rectH - fittedH) / 2
            RectBounds(rect.left, top, rect.right, top + fittedH)
        } else {
            // Container is wider than the video (e.g. tall-display landscape fullscreen):
            // video spans full container height and is horizontally centered.
            val fittedW = (rectH * targetRatio).roundToInt().coerceIn(0, rectW)
            val left = rect.left + (rectW - fittedW) / 2
            RectBounds(left, rect.top, left + fittedW, rect.bottom)
        }
        if (fitted.width < MIN_SOURCE_RECT_DIM_PX || fitted.height < MIN_SOURCE_RECT_DIM_PX) {
            return null
        }
        return fitted
    }

    /**
     * Android 12+ `PictureInPictureParams.Builder.setSeamlessResizeEnabled`.
     * Must be `true` for live video on `SurfaceView`: setting `false` switches SystemUI to a
     * non-video View-snapshot crossfade (`PipContentOverlay`) that cannot capture SurfaceFlinger
     * `SurfaceView` layers and leaves a transparent hole-punched PiP window when entering PiP from
     * a changing layout (such as fullscreen + side chat).
     */
    fun shouldEnableSeamlessResize(isVideoSurfaceActive: Boolean): Boolean = isVideoSurfaceActive

    /**
     * Clamps aspect ratio to Android's legal PiP range `[1/2.39, 2.39/1]`.
     */
    fun computeAspectRatio(videoWidth: Int, videoHeight: Int): Pair<Int, Int> {
        if (videoWidth <= 0 || videoHeight <= 0) return 16 to 9
        val ratio = videoWidth.toFloat() / videoHeight.toFloat()
        return when {
            ratio < MIN_ASPECT_RATIO -> 100 to 239
            ratio > MAX_ASPECT_RATIO -> 239 to 100
            else -> videoWidth to videoHeight
        }
    }

    /**
     * Clamps and GCD-reduces aspect ratio so equivalent ABR renditions (e.g. `1920x1080`,
     * `1280x720`, `640x360`) share identical `(16, 9)` numerator/denominator, matching
     * `android.util.Rational`.
     */
    fun normalizeAspectRatio(videoWidth: Int, videoHeight: Int): Pair<Int, Int> {
        val (rawW, rawH) = computeAspectRatio(videoWidth, videoHeight)
        val divisor = gcd(rawW, rawH)
        return if (divisor > 1) (rawW / divisor) to (rawH / divisor) else rawW to rawH
    }

    /**
     * Deduplication key for `setPictureInPictureParams`. Hashes reduced aspect ratio
     * (`numerator:denominator`) rather than raw pixel dimensions so ABR transitions inside PiP
     * (such as `1920x1080 -> 640x360` when enforcing the 360p PiP cap) do not re-fire IPC.
     */
    fun buildPipStateKey(
        videoWidth: Int,
        videoHeight: Int,
        isMuted: Boolean,
        isPlaying: Boolean,
        autoEnter: Boolean,
        sanitizedRect: RectBounds?
    ): String {
        val (num, den) = normalizeAspectRatio(videoWidth, videoHeight)
        val rectPart = sanitizedRect?.let { "${it.left},${it.top},${it.right},${it.bottom}" } ?: "none"
        return "$num:$den:$isMuted:$isPlaying:$autoEnter:$rectPart"
    }

    private tailrec fun gcd(a: Int, b: Int): Int {
        val absA = abs(a)
        val absB = abs(b)
        return if (absB == 0) max(1, absA) else gcd(absB, absA % absB)
    }

    /**
     * Classifies a PiP exit callback (`onPictureInPictureModeChanged(false)`).
     */
    fun resolvePipExitAction(
        isExplicitAudioSwitch: Boolean,
        isLifecycleCreatedOrLower: Boolean,
        isFinishing: Boolean
    ): PipExitAction {
        return when {
            isExplicitAudioSwitch -> PipExitAction.EXPLICIT_AUDIO_SWITCH
            isLifecycleCreatedOrLower || isFinishing -> PipExitAction.DISMISSED_TO_BACKGROUND
            else -> PipExitAction.EXPANDED_TO_FOREGROUND
        }
    }

    /**
     * Resolves the exact UI mode to restore when expanding from PiP (or returning via `onStart()`
     * after a deferred PiP dismiss / audio-only background switch).
     */
    fun resolveRestoreMode(
        wasMiniPlayer: Boolean,
        hasCurrentChannel: Boolean,
        isStreamActive: Boolean,
        isFeedScreenBeforePip: Boolean,
        wasTheatreMode: Boolean,
        wasFullscreen: Boolean,
        wasSideChatVisible: Boolean,
        isTablet: Boolean,
        isConfigLandscape: Boolean
    ): PipRestoreMode {
        if (wasMiniPlayer) {
            if (!hasCurrentChannel || !isStreamActive) {
                return PipRestoreMode.CLOSE_MINI_PLAYER
            }
            if (isFeedScreenBeforePip) {
                return if (isConfigLandscape) {
                    if (isTablet) PipRestoreMode.TABLET_SPLIT_SIDE_CHAT else PipRestoreMode.FULLSCREEN_LANDSCAPE
                } else {
                    PipRestoreMode.PORTRAIT_PLAYER
                }
            }
            return PipRestoreMode.MINI_PLAYER
        }

        if (!hasCurrentChannel) {
            return PipRestoreMode.BACKGROUND_SCREEN_ONLY
        }

        if (wasTheatreMode) {
            return PipRestoreMode.THEATRE
        }

        if (wasFullscreen) {
            return if (wasSideChatVisible) {
                PipRestoreMode.FULLSCREEN_WITH_SIDE_CHAT
            } else {
                PipRestoreMode.FULLSCREEN_LANDSCAPE
            }
        }

        if (wasSideChatVisible && isTablet && isConfigLandscape) {
            return PipRestoreMode.TABLET_SPLIT_SIDE_CHAT
        }

        if (isConfigLandscape) {
            return if (isTablet) {
                PipRestoreMode.TABLET_SPLIT_SIDE_CHAT
            } else {
                PipRestoreMode.FULLSCREEN_LANDSCAPE
            }
        }

        return PipRestoreMode.PORTRAIT_PLAYER
    }
}

/**
 * File: PipManager.kt
 *
 * Description: Manages Android's System Picture-in-Picture (PiP) mode.
 * It constructs the PiP parameters (aspect ratio, actions, sourceRectHint, auto-enter),
 * handles the `enterPictureInPictureMode` call, and manages user triggers like the "Home"
 * button leave hint.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.View
import androidx.annotation.RequiresApi
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity

/**
 * Manages Picture-in-Picture (PiP) mode functionality.
 */
class PipManager(private val activity: MobilePlayerActivity) {

    private val prefs get() = activity.prefs
    private val ivsPlayer get() = activity.ivsPlayer
    private var lastAppliedPipKey: String? = null
    private var lastAppliedNonPipKey: String? = null
    private var lastAutoEnterArmed: Boolean = false
    private var videoWidthHint: Int = 0
    private var videoHeightHint: Int = 0
    private var videoLayoutChangeListener: View.OnLayoutChangeListener? = null

    companion object {
        private const val TAG = "PipManager"
    }

    /**
     * Returns true when the device runs Android 8.0+ and supports system Picture-in-Picture.
     */
    fun isPipSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    /**
     * Updates fallback video dimensions from IVS `onVideoSizeChanged` in case `quality` reports 0x0.
     */
    fun updateVideoDimensions(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            videoWidthHint = width
            videoHeightHint = height
        }
    }

    /**
     * Clears deduplication keys so the next `updatePiPUi()` call always propagates fresh params.
     */
    fun resetDedupCache() {
        lastAppliedPipKey = null
        lastAppliedNonPipKey = null
    }

    /**
     * Seeds the in-PiP deduplication key upon entering PiP so post-entry ABR quality switches
     * (e.g. `1920x1080 -> 640x360` 360p cap) with unchanged aspect ratio / actions do not re-fire
     * `setPictureInPictureParams` inside PiP.
     */
    fun onEnteredPipMode() {
        val input = buildEligibilityInput(overrideIsPlaying = null, isSourceRectValidOverride = false)
        lastAppliedPipKey = buildPipStateKey(overrideIsPlaying = null, input = input, sanitizedRect = null)
    }

    private fun isEffectivelyInPip(): Boolean {
        val sysPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode
        val statePip = try {
            activity.pipStateManager.isInPipMode
        } catch (_: Exception) {
            false
        }
        return sysPip || statePip
    }

    private fun minFullWindowShortEdgePx(): Int {
        return (PipTransitionPolicy.MIN_FULL_WINDOW_SHORT_EDGE_DP * activity.resources.displayMetrics.density).toInt()
    }

    /**
     * Detects when WindowManager has already moved or shrunk the Activity window into floating PiP
     * leash bounds (e.g. `decorLoc = (442, 1570)` or `590x332`) before `PipModeChangeItem` flips
     * `activity.isInPictureInPictureMode` to `true`.
     */
    private fun isWindowFloatingOrPipSized(): Boolean {
        val decor = activity.window?.decorView ?: return false
        val decorLoc = IntArray(2)
        decor.getLocationOnScreen(decorLoc)
        if (decorLoc[0] != 0 || decorLoc[1] != 0) return true
        val root = activity.binding.root
        val w = root.width
        val h = root.height
        return w > 0 && h > 0 && minOf(w, h) < minFullWindowShortEdgePx()
    }

    /**
     * Keeps `sourceRectHint` and `setAutoEnterEnabled` synchronized whenever `videoContainer`
     * resizes or moves (rotation, fullscreen, side chat, mini-player).
     */
    fun attachLayoutListeners() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (videoLayoutChangeListener != null) return
        val listener = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (left == oldLeft && top == oldTop && right == oldRight && bottom == oldBottom) return@OnLayoutChangeListener
            if (!isEffectivelyInPip() && !isWindowFloatingOrPipSized()) {
                updatePiPUi()
            }
        }
        videoLayoutChangeListener = listener
        activity.binding.videoContainer.addOnLayoutChangeListener(listener)
    }

    fun detachLayoutListeners() {
        videoLayoutChangeListener?.let { listener ->
            runCatching { activity.binding.videoContainer.removeOnLayoutChangeListener(listener) }
        }
        videoLayoutChangeListener = null
    }

    /**
     * Returns true when the user can manually enter PiP right now.
     */
    fun canEnterPipManually(): Boolean {
        return PipTransitionPolicy.canEnterPipManually(buildEligibilityInput())
    }

    /**
     * Legacy Android 8–11 `onStop()` auto-PiP eligibility check.
     */
    fun canAutoEnterPipOnLegacyStop(isAlreadyInPip: Boolean, exitedPipMode: Boolean): Boolean {
        return PipTransitionPolicy.shouldEnterPipOnLegacyStop(
            sdkInt = Build.VERSION.SDK_INT,
            isAlreadyInPip = isAlreadyInPip,
            exitedPipMode = exitedPipMode,
            input = buildEligibilityInput()
        )
    }

    /**
     * Handles user leave hint to potentially enter PiP mode.
     */
    fun handleUserLeaveHint() {
        // Audio-only already has no video to show — a PiP window would just be an empty/frozen
        // box. Skip it and go straight to background audio. Do NOT set isExplicitAudioSwitch here
        // because we are not exiting PiP; setting it would poison the next real PiP exit.
        if (activity.playerManager.isAudioOnlyActive && activity.isStreamActive) {
            activity.isBackgroundAudioEnabled = true
            activity.showNotification(true)
            activity.moveTaskToBack(true)
            activity.updateMediaSessionState(true)
            return
        }

        val input = buildEligibilityInput()
        if (PipTransitionPolicy.shouldEnterPipOnUserLeaveHint(
                sdkInt = Build.VERSION.SDK_INT,
                autoEnterArmed = lastAutoEnterArmed,
                input = input
            )
        ) {
            enterPipMode()
        }
    }

    /**
     * Enters Picture-in-Picture mode.
     * Works for manual triggers (PiP button / Video Settings) even when autoPipEnabled is false.
     * Returns true if PiP was successfully entered, false otherwise.
     */
    fun enterPipMode(): Boolean {
        if (!canEnterPipManually()) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                // Reset any active video zoom and pending mini-player / overlay-hide tasks BEFORE
                // capturing sourceRectHint.
                activity.videoZoomController.resetZoom(animate = false)
                activity.playerGestureManager.cancelGestureFeedback()
                activity.playerGestureManager.restoreWindowBrightness()
                activity.miniPlayerManager.cancelPendingRunnables()
                activity.mainHandler.removeCallbacks(activity.getHideOverlayRunnable())

                // Record mini-player state WITHOUT running exitMiniPlayerMode() (which would
                // resume chat, reset quality, overwrite screenBeforePlayer, and invalidate bounds
                // before the layout pass completes). PipStateManager transitions directly to PiP.
                if (activity.miniPlayerManager.isMiniPlayerMode) {
                    activity.pipStateManager.setWasMiniPlayerModeBeforePip(true)
                }

                // Hide lightweight HUD overlays (no videoContainer resize or view reparenting) so
                // controls don't flash during the shrink animation while preserving exact live
                // videoContainer / SurfaceView bounds for sourceRectHint.
                activity.binding.videoOverlay.visibility = View.GONE
                activity.binding.videoTopBar.visibility = View.GONE
                activity.binding.playPauseOverlay.visibility = View.GONE
                activity.binding.sideChatDividerHandle.visibility = View.GONE
                activity.binding.sideChatWidthBadge.visibility = View.GONE

                // Build PiP params from the live, un-mutated videoContainer bounds so
                // sourceRectHint matches the exact video pixels currently on screen.
                val params = getPipParams()

                // Enter PiP BEFORE mutating videoContainer / collapsing side chat / changing
                // window attributes. Android immediately delivers onPictureInPictureModeChanged(true)
                // synchronized with the PiP window bounds, running PipStateManager.enterPipMode()
                // in one atomic pass (identical to Android 12+ auto-PiP) and preventing a stale
                // split-screen sourceRectHint + double SurfaceView resize that left PiP transparent.
                val entered = activity.enterPictureInPictureMode(params)

                if (!entered) {
                    if (!activity.isInPictureInPictureMode) {
                        // PiP was rejected by the system — roll back the state change so the UI
                        // isn't stuck in the "everything hidden" PiP layout when the user returns.
                        Log.w(TAG, "enterPictureInPictureMode returned false — rolling back PiP state")
                        activity.pipStateManager.rollbackPipEntry()
                    }
                    return false
                }

                activity.analytics.logPipModeEntered()
                return true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to enter PIP mode: ${e.message}")
                if (!activity.isInPictureInPictureMode) {
                    runCatching { activity.pipStateManager.rollbackPipEntry() }
                        .onFailure { Log.e(TAG, "Failed to restore UI after PiP entry failure", it) }
                }
            }
        }
        return false
    }

    /**
     * Updates the PiP UI with current state.
     * Deduplicates redundant calls both in PiP (so SystemUI's PiP controls overlay is not reset
     * during buffering/quality transitions) and outside PiP (so layout callbacks don't spam IPC).
     */
    fun updatePiPUi(overrideIsPlaying: Boolean? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val isInPip = isEffectivelyInPip()
                if (!isInPip && isWindowFloatingOrPipSized()) return
                val sanitizedRect = if (!isInPip) computeSanitizedSourceRectHint() else null
                val input = buildEligibilityInput(overrideIsPlaying, sanitizedRect != null)
                val key = buildPipStateKey(overrideIsPlaying, input, sanitizedRect)
                if (isInPip) {
                    if (key == lastAppliedPipKey) return
                    lastAppliedPipKey = key
                } else {
                    if (key == lastAppliedNonPipKey) return
                    lastAppliedNonPipKey = key
                }
                activity.setPictureInPictureParams(getPipParams(overrideIsPlaying, sanitizedRect, input))
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private fun buildPipStateKey(
        overrideIsPlaying: Boolean?,
        input: PipTransitionPolicy.PipEligibilityInput,
        sanitizedRect: PipTransitionPolicy.RectBounds?
    ): String {
        val (w, h) = resolveVideoDimensions()
        val isMuted = ivsPlayer?.volume == 0f
        val isPlaying = overrideIsPlaying ?: (ivsPlayer?.state == Player.State.PLAYING)
        val autoEnter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && PipTransitionPolicy.shouldArmAutoEnter(input)
        return PipTransitionPolicy.buildPipStateKey(
            videoWidth = w,
            videoHeight = h,
            isMuted = isMuted,
            isPlaying = isPlaying,
            autoEnter = autoEnter,
            sanitizedRect = sanitizedRect
        )
    }

    private fun resolveVideoDimensions(): Pair<Int, Int> {
        val quality = ivsPlayer?.quality
        val qw = quality?.width ?: 0
        val qh = quality?.height ?: 0
        return if (qw > 0 && qh > 0) {
            qw to qh
        } else if (videoWidthHint > 0 && videoHeightHint > 0) {
            videoWidthHint to videoHeightHint
        } else {
            0 to 0
        }
    }

    private fun isPlayerViewAttachedAndVisible(): Boolean {
        val binding = activity.binding
        return binding.playerView.parent === binding.videoContainer &&
            binding.playerView.visibility == View.VISIBLE
    }

    private fun isAnyFeedVisible(): Boolean {
        val streamFeedVisible = try {
            activity.streamFeedManager.isFeedVisible
        } catch (_: Exception) {
            false
        }
        val clipFeedVisible = try {
            activity.clipFeedManager.isFeedVisible
        } catch (_: Exception) {
            false
        }
        return streamFeedVisible || clipFeedVisible
    }

    private fun isDragActive(): Boolean {
        val dragToMini = try {
            activity.dragToMiniPlayerManager.isDragToMiniActive
        } catch (_: Exception) {
            false
        }
        val miniDragging = try {
            activity.miniPlayerManager.isDraggingMiniPlayer
        } catch (_: Exception) {
            false
        }
        return dragToMini || miniDragging
    }

    private fun computeSanitizedSourceRectHint(): PipTransitionPolicy.RectBounds? {
        if (isEffectivelyInPip()) return null
        val binding = activity.binding
        val videoContainer = binding.videoContainer
        val playerView = binding.playerView
        val root = binding.root

        val decorLoc = IntArray(2)
        activity.window?.decorView?.getLocationOnScreen(decorLoc)

        val containerVisibleRect = Rect()
        val hasContainerRect = videoContainer.isShown && videoContainer.getGlobalVisibleRect(containerVisibleRect)
        val containerBounds = if (hasContainerRect) {
            PipTransitionPolicy.RectBounds(
                left = containerVisibleRect.left,
                top = containerVisibleRect.top,
                right = containerVisibleRect.right,
                bottom = containerVisibleRect.bottom
            )
        } else {
            null
        }

        val isPlayerUnzoomed = kotlin.math.abs(playerView.scaleX - 1f) <= 0.01f &&
            kotlin.math.abs(playerView.scaleY - 1f) <= 0.01f
        val surfaceView = try {
            activity.fullscreenToggleManager.findIvsSurfaceView(playerView)
        } catch (_: Exception) {
            null
        }
        val surfaceVisibleRect = Rect()
        val hasLaidOutSurfaceRect = isPlayerUnzoomed &&
            surfaceView != null &&
            surfaceView.width > 0 &&
            surfaceView.height > 0 &&
            surfaceView.isShown &&
            surfaceView.getGlobalVisibleRect(surfaceVisibleRect)
        val surfaceBounds = if (hasLaidOutSurfaceRect) {
            PipTransitionPolicy.intersectRects(
                PipTransitionPolicy.RectBounds(
                    left = surfaceVisibleRect.left,
                    top = surfaceVisibleRect.top,
                    right = surfaceVisibleRect.right,
                    bottom = surfaceVisibleRect.bottom
                ),
                containerBounds
            )
        } else {
            null
        }

        val candidate = surfaceBounds ?: containerBounds
        val sanitized = PipTransitionPolicy.sanitizeSourceRectHint(
            rect = candidate,
            windowWidth = root.width,
            windowHeight = root.height,
            containerTranslationY = binding.playerScreenContainer.translationY,
            videoScaleX = videoContainer.scaleX,
            videoScaleY = videoContainer.scaleY,
            isPlayerScreenVisible = binding.playerScreenContainer.visibility == View.VISIBLE,
            isPlayerViewAttachedAndVisible = isPlayerViewAttachedAndVisible(),
            isDragToMiniActive = isDragActive(),
            isInPipMode = false,
            windowOriginX = decorLoc[0],
            windowOriginY = decorLoc[1],
            minWindowShortEdgePx = minFullWindowShortEdgePx(),
            playerScaleX = playerView.scaleX,
            playerScaleY = playerView.scaleY
        )
        // When SurfaceView is actively laid out in non-FIT scale modes (ZOOM / FILL), its clamped
        // visible rect already matches the exact on-screen video pixels without pillarbox bars.
        if (surfaceBounds != null && playerView.resizeMode != com.amazonaws.ivs.player.ResizeMode.FIT) {
            return sanitized
        }
        val (videoW, videoH) = resolveVideoDimensions()
        val (ratioW, ratioH) = PipTransitionPolicy.computeAspectRatio(videoW, videoH)
        return PipTransitionPolicy.fitSourceRectToAspectRatio(sanitized, ratioW, ratioH)
    }

    private fun buildEligibilityInput(
        overrideIsPlaying: Boolean? = null,
        isSourceRectValidOverride: Boolean? = null
    ): PipTransitionPolicy.PipEligibilityInput {
        val isTheatreMode = try {
            activity.fullscreenToggleManager.isTheatreMode
        } catch (_: Exception) {
            false
        }
        val isMiniPlayer = try {
            activity.miniPlayerManager.isMiniPlayerMode
        } catch (_: Exception) {
            false
        }
        val isPlaying = overrideIsPlaying ?: (ivsPlayer?.state == Player.State.PLAYING)
        val isSourceRectValid = isSourceRectValidOverride ?: (computeSanitizedSourceRectHint() != null)
        return PipTransitionPolicy.PipEligibilityInput(
            pipSupported = isPipSupported(),
            autoPipPrefEnabled = prefs.autoPipEnabled,
            hasCurrentChannel = activity.currentChannel != null,
            isStreamActive = activity.isStreamActive,
            isStreamPlaying = isPlaying,
            isAudioOnlyActive = activity.playerManager.isAudioOnlyActive,
            isTheatreMode = isTheatreMode,
            isErrorStateActive = activity.isErrorStateActive,
            isPlayerScreenVisible = activity.binding.playerScreenContainer.visibility == View.VISIBLE,
            isPlayerViewAttachedAndVisible = isPlayerViewAttachedAndVisible(),
            isFeedVisible = isAnyFeedVisible(),
            isDragToMiniActive = isDragActive(),
            isMiniPlayerMode = isMiniPlayer,
            isSourceRectValid = isSourceRectValid
        )
    }

    /**
     * Builds PiP parameters with remote actions, sanitized sourceRectHint, and Android 12+ flags.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    fun getPipParams(
        overrideIsPlaying: Boolean? = null,
        precomputedSourceRect: PipTransitionPolicy.RectBounds? = null,
        precomputedInput: PipTransitionPolicy.PipEligibilityInput? = null
    ): android.app.PictureInPictureParams {
        val (videoW, videoH) = resolveVideoDimensions()
        val (ratioW, ratioH) = PipTransitionPolicy.computeAspectRatio(videoW, videoH)
        val aspectRatio = android.util.Rational(ratioW, ratioH)

        val actions = mutableListOf<android.app.RemoteAction>()

        // 1. Mute Action
        val muteIntent = Intent(activity.PIP_CONTROL_ACTION).apply {
            setPackage(activity.packageName)
            putExtra(activity.EXTRA_CONTROL_TYPE, activity.CONTROL_TYPE_MUTE)
        }
        val mutePendingIntent = PendingIntent.getBroadcast(
            activity,
            activity.CONTROL_TYPE_MUTE,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isMuted = ivsPlayer?.volume == 0f
        val muteIconRes = if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume

        actions.add(
            android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(activity, muteIconRes),
                if (isMuted) activity.getString(R.string.pip_action_unmute) else activity.getString(R.string.pip_action_mute),
                if (isMuted) activity.getString(R.string.pip_action_unmute) else activity.getString(R.string.pip_action_mute),
                mutePendingIntent
            )
        )

        // 2. Play/Pause Action
        val isPlaying = overrideIsPlaying ?: (ivsPlayer?.state == Player.State.PLAYING)
        val iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val title = if (isPlaying) activity.getString(R.string.pause) else activity.getString(R.string.play)

        val intent = Intent(activity.PIP_CONTROL_ACTION).apply {
            setPackage(activity.packageName)
            putExtra(activity.EXTRA_CONTROL_TYPE, activity.CONTROL_TYPE_PLAY_PAUSE)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            activity,
            activity.CONTROL_TYPE_PLAY_PAUSE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        actions.add(
            android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(activity, iconRes),
                title,
                title,
                pendingIntent
            )
        )

        // 3. Audio Only Action
        val audioIntent = Intent(activity.PIP_CONTROL_ACTION).apply {
            setPackage(activity.packageName)
            putExtra(activity.EXTRA_CONTROL_TYPE, activity.CONTROL_TYPE_AUDIO_ONLY)
        }
        val audioPendingIntent = PendingIntent.getBroadcast(
            activity,
            activity.CONTROL_TYPE_AUDIO_ONLY,
            audioIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        actions.add(
            android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(activity, R.drawable.ic_pip_headset),
                activity.getString(R.string.pip_action_audio_only),
                activity.getString(R.string.pip_action_audio_only_desc),
                audioPendingIntent
            )
        )

        val builder = android.app.PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)
            .setActions(actions)

        // Provide sanitized source rect hint ONLY before entering PiP (not while already shrunk
        // inside PiP, and never when offscreen/animating/scaled/detached).
        val sanitizedRect = if (!isEffectivelyInPip()) {
            precomputedSourceRect ?: computeSanitizedSourceRectHint()
        } else {
            null
        }
        sanitizedRect?.let {
            builder.setSourceRectHint(Rect(it.left, it.top, it.right, it.bottom))
        }

        // Android 12+ (API 31): Keep seamless resize enabled for live video SurfaceView playback
        // (false forces a non-video View-snapshot crossfade that drops SurfaceView hardware layers
        // into a transparent PiP window when entering from side-chat/split layouts) and strictly
        // sync setAutoEnterEnabled.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val input = precomputedInput ?: buildEligibilityInput(overrideIsPlaying, sanitizedRect != null)
            val autoEnter = PipTransitionPolicy.shouldArmAutoEnter(input)
            val seamlessResize = PipTransitionPolicy.shouldEnableSeamlessResize(
                isVideoSurfaceActive = input.isPlayerViewAttachedAndVisible && !input.isAudioOnlyActive
            )
            lastAutoEnterArmed = autoEnter
            Log.d(TAG, "getPipParams: setAutoEnterEnabled($autoEnter), seamless=$seamlessResize, sourceRect=$sanitizedRect")
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(seamlessResize)
        }

        return builder.build()
    }
}

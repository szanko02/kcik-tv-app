/**
 * File: PipStateManager.kt
 *
 * Description: Manages the robust state transitions for Picture-in-Picture mode.
 * It saves the app's UI state (e.g., active profile, visible bottom sheets, side chat,
 * fullscreen/theatre/mini-player modes) before entering PiP and reliably restores that
 * state when the user expands the player back to full screen or reopens the app.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.mobile.ui.nav.BottomNavVisibilityPolicy
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine

/**
 * Manages Picture-in-Picture mode state and UI transitions.
 */
class PipStateManager(private val activity: MobilePlayerActivity) {

    private companion object {
        const val TAG = "PipStateManager"
        const val SUPPRESS_AUTO_FULLSCREEN_MS = 600L
        const val SIDE_CHAT_RESTORE_DELAY_MS = 120L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var clearSuppressRunnable: Runnable? = null
    private var pendingSideChatRestoreRunnable: Runnable? = null

    // State preservation flags
    private var wasProfileVisibleBeforePip = false
    private var wasMiniPlayerModeBeforePip = false
    private var wasSettingsVisibleBeforePip = false
    private var wasPredictionVisibleBeforePip = false
    private var wasPollVisibleBeforePip = false
    private var wasPinnedMessageVisibleBeforePip = false
    private var wasEmoteComboVisibleBeforePip = false
    private var wasFloatingEmoteVisibleBeforePip = false
    private var wasFullscreenBeforePip = false
    private var wasTheatreModeBeforePip = false
    private var wasSideChatVisibleBeforePip = false
    private var wasStreamPausedBeforePip = false

    /**
     * When PiP exits while the Activity is stopped/backgrounded (dismissed via X or
     * switched to background Audio-Only), defer full UI/window/dialog restoration until
     * `onStart()` brings the Activity back to the foreground.
     */
    private var pendingPipUiRestore = false

    /**
     * Flag to temporarily suppress auto-fullscreen in onConfigurationChanged.
     * Set to true when exiting PiP to prevent automatic fullscreen entry from overriding
     * the restored state.
     */
    var suppressAutoFullscreen = false
        private set

    fun setSuppressAutoFullscreen(value: Boolean) {
        if (!value) {
            clearSuppressRunnable?.let { mainHandler.removeCallbacks(it) }
            clearSuppressRunnable = null
        }
        suppressAutoFullscreen = value
    }

    private var screenBeforePip = MobilePlayerActivity.AppScreen.HOME

    var exitedPipMode = false

    var isExplicitAudioSwitch = false

    /**
     * Tracks whether we are currently in PiP mode to prevent duplicate calls.
     */
    private var isCurrentlyInPipMode = false

    val isInPipMode: Boolean
        get() = isCurrentlyInPipMode

    /**
     * Allows external components (like PipManager) to signal mini player state
     * before it gets reset by navigation transitions.
     */
    fun setWasMiniPlayerModeBeforePip(wasMini: Boolean) {
        wasMiniPlayerModeBeforePip = wasMini
        Log.d(TAG, "setWasMiniPlayerModeBeforePip: $wasMini")
    }

    fun cleanup() {
        clearSuppressRunnable?.let { mainHandler.removeCallbacks(it) }
        clearSuppressRunnable = null
        pendingSideChatRestoreRunnable?.let { activity.binding.root.removeCallbacks(it) }
        pendingSideChatRestoreRunnable = null
        runCatching { activity.fullscreenToggleManager.cleanupPipSurfaceSync() }
    }

    fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration? = null
    ) {
        if (isInPictureInPictureMode) {
            if (!isCurrentlyInPipMode) {
                enterPipMode()
            } else {
                // Manual pre-entry already ran before enterPictureInPictureMode(); re-sync cutout,
                // insets, and resize mode now that activity.isInPictureInPictureMode is truly true.
                activity.fullscreenToggleManager.onEnterPipMode()
            }
        } else {
            if (isCurrentlyInPipMode) {
                exitPipMode(newConfig)
            }
        }
    }

    /**
     * Called from `MobilePlayerActivity.onStart()` when returning to foreground after PiP was
     * dismissed in background or switched to background Audio-Only.
     */
    fun restorePendingUiIfNeeded() {
        if (!pendingPipUiRestore) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode) return
        pendingPipUiRestore = false
        Log.d(TAG, "restorePendingUiIfNeeded: applying deferred PiP UI restoration in onStart()")
        restorePipUiAndChat(activity.resources.configuration)
    }

    private fun cancelScheduledRunnables() {
        clearSuppressRunnable?.let { mainHandler.removeCallbacks(it) }
        clearSuppressRunnable = null
        pendingSideChatRestoreRunnable?.let { activity.binding.root.removeCallbacks(it) }
        pendingSideChatRestoreRunnable = null
    }

    private fun scheduleSuppressAutoFullscreen() {
        clearSuppressRunnable?.let { mainHandler.removeCallbacks(it) }
        suppressAutoFullscreen = true
        val task = Runnable {
            clearSuppressRunnable = null
            suppressAutoFullscreen = false
        }
        clearSuppressRunnable = task
        mainHandler.postDelayed(task, SUPPRESS_AUTO_FULLSCREEN_MS)
    }

    private fun enterPipMode() {
        cancelScheduledRunnables()
        suppressAutoFullscreen = false
        pendingPipUiRestore = false
        isCurrentlyInPipMode = true

        val binding = activity.binding

        // Cancel any in-flight mini-player delayed tasks, overlay auto-hide, or slide-in animations
        activity.playerGestureManager.cancelGestureFeedback()
        activity.playerGestureManager.restoreWindowBrightness()
        activity.miniPlayerManager.cancelPendingRunnables()
        activity.mainHandler.removeCallbacks(activity.getHideOverlayRunnable())
        binding.playerScreenContainer.animate().cancel()
        binding.videoContainer.animate().cancel()

        // Save current state BEFORE any layout mutations
        wasProfileVisibleBeforePip = activity.channelProfileManager.isChannelProfileVisible
        if (!wasMiniPlayerModeBeforePip) {
            wasMiniPlayerModeBeforePip = activity.miniPlayerManager.isMiniPlayerMode
        }
        wasSettingsVisibleBeforePip = activity.isSettingsVisible
        wasFullscreenBeforePip = activity.isFullscreen
        wasTheatreModeBeforePip = activity.fullscreenToggleManager.isTheatreMode
        wasSideChatVisibleBeforePip = activity.fullscreenToggleManager.isSideChatVisible
        wasStreamPausedBeforePip = activity.ivsPlayer?.state == Player.State.IDLE
        screenBeforePip = activity.currentScreen

        // Capture overlay visibilities before hiding
        wasPredictionVisibleBeforePip = binding.predictionContainer.visibility == View.VISIBLE ||
            (wasTheatreModeBeforePip && activity.chatStateManager.currentPrediction != null)
        wasPollVisibleBeforePip = binding.pollContainer.visibility == View.VISIBLE ||
            (wasTheatreModeBeforePip && activity.chatStateManager.currentPoll != null)
        wasPinnedMessageVisibleBeforePip = binding.pinnedMessageContainer.visibility == View.VISIBLE ||
            (wasTheatreModeBeforePip && activity.chatStateManager.isPinnedMessageActive)
        wasEmoteComboVisibleBeforePip = binding.emoteComboContainer.visibility == View.VISIBLE ||
            wasTheatreModeBeforePip
        wasFloatingEmoteVisibleBeforePip = binding.floatingEmoteContainer.visibility == View.VISIBLE ||
            wasTheatreModeBeforePip

        Log.d(
            TAG,
            "enterPipMode: wasMini=$wasMiniPlayerModeBeforePip, wasFullscreen=$wasFullscreenBeforePip, " +
                "wasSideChat=$wasSideChatVisibleBeforePip, wasTheatre=$wasTheatreModeBeforePip, screen=$screenBeforePip"
        )

        // Ensure FullscreenToggleManager snapshots pre-PiP layout params and resets zoom / collapses side chat
        activity.fullscreenToggleManager.onEnterPipMode()

        // Dismiss all open bottom sheets and custom video/chat settings panels
        activity.dismissAllBottomSheets()
        activity.playerStatsSheetManager.setHostSuppressed(
            PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
            true
        )
        activity.videoSettingsDialogManager.dismissPanelImmediate()
        if (activity.chatSettingsSheetManager.isPanelShowing()) {
            activity.chatSettingsSheetManager.dismissPanel()
        }
        if (activity.isSettingsVisible) {
            activity.settingsPanelManager.hideSettingsPanel()
        }

        // Hide non-player UI and overlays so nothing leaks into or covers the PiP window
        binding.mobileHeader.visibility = View.GONE
        binding.bottomNavContainer.visibility = View.GONE
        binding.bottomNavGradient.visibility = View.GONE
        binding.chatContainer.visibility = View.GONE
        activity.chatRulesManager.dismiss()
        binding.actionBar.visibility = View.GONE
        binding.channelProfileContainer.root.visibility = View.GONE
        binding.homeScreenContainer.root.visibility = View.GONE
        binding.browseScreenContainer.root.visibility = View.GONE
        binding.followingScreenContainer.root.visibility = View.GONE
        binding.categoryDetailsContainer.root.visibility = View.GONE
        binding.collectiblesContainer.root.visibility = View.GONE
        binding.dropsContainer.root.visibility = View.GONE
        binding.searchContainer.visibility = View.GONE
        binding.bottomSheetCoordinator.visibility = View.GONE
        binding.playPauseOverlay.visibility = View.GONE
        binding.videoOverlay.visibility = View.GONE
        binding.videoTopBar.visibility = View.GONE
        binding.infoPanel.visibility = View.GONE
        binding.pinnedGiftsBlur.visibility = View.GONE
        binding.pinnedMessageContainer.visibility = View.GONE
        binding.emoteComboContainer.visibility = View.GONE
        binding.floatingEmoteContainer.visibility = View.GONE
        binding.predictionContainer.visibility = View.GONE
        binding.pollContainer.visibility = View.GONE
        binding.errorOverlay.visibility = View.GONE
        binding.loadingIndicator.visibility = View.GONE
        binding.loadingOverlay.visibility = View.GONE
        binding.bufferingLogo.visibility = View.GONE
        binding.offlineBanner.visibility = View.GONE
        binding.audioOnlyPlaceholder.visibility = View.GONE
        binding.miniPlayerContainer.visibility = View.GONE
        binding.miniPlayerControls.visibility = View.GONE
        binding.sideChatContainer.visibility = View.GONE
        binding.settingsPanel.visibility = View.GONE
        runCatching { activity.streamFeedManager.feedRootView?.visibility = View.GONE }
        runCatching { activity.clipFeedManager.feedRootView?.visibility = View.GONE }

        // Clear mini-player active flag while inside PiP (saved in wasMiniPlayerModeBeforePip)
        activity.miniPlayerManager.isMiniPlayerMode = false

        // Guarantee an opaque, full-window, un-transformed player container (prevents transparent PiP).
        // Do NOT call bringToFront() here: all sibling root containers are already GONE above, and
        // mutating root's child array for a SurfaceView ancestor mid-PiP-transition can disrupt
        // SurfaceFlinger layer composition.
        binding.playerScreenContainer.visibility = View.VISIBLE
        binding.playerScreenContainer.alpha = 1f
        binding.playerScreenContainer.translationX = 0f
        binding.playerScreenContainer.translationY = 0f
        binding.playerScreenContainer.translationZ = 0f
        binding.playerScreenContainer.elevation = 0f
        binding.playerScreenContainer.isClickable = true
        binding.playerScreenContainer.isFocusable = true
        binding.playerScreenContainer.setBackgroundColor(Color.BLACK)
        binding.playerScreenContainer.setPadding(0, 0, 0, 0)

        binding.videoContainer.visibility = View.VISIBLE
        binding.videoContainer.clipToOutline = false
        binding.videoContainer.scaleX = 1f
        binding.videoContainer.scaleY = 1f
        binding.videoContainer.alpha = 1f
        binding.videoContainer.translationX = 0f
        binding.videoContainer.translationY = 0f
        binding.videoContainer.elevation = 0f

        activity.playerManager.ensurePlayerViewAttached()
        binding.playerView.alpha = 1f
        binding.playerView.scaleX = 1f
        binding.playerView.scaleY = 1f
        binding.playerView.translationX = 0f
        binding.playerView.translationY = 0f
        if (!activity.playerManager.isAudioOnlyActive && !activity.isErrorStateActive) {
            binding.playerView.visibility = View.VISIBLE
        }
        activity.fullscreenToggleManager.syncIvsSurfaceViewForPip()
        activity.fullscreenToggleManager.forcePipHardwareUiBufferFlush()
        binding.videoContainer.requestLayout()
        binding.playerView.requestLayout()

        // Only resume playback if stream wasn't intentionally paused and has a valid source
        if (!wasStreamPausedBeforePip &&
            !activity.sleepTimerManager.isPausedBySleepTimer &&
            !activity.isErrorStateActive &&
            activity.currentStreamUrl != null &&
            activity.ivsPlayer?.state != Player.State.PLAYING
        ) {
            activity.ivsPlayer?.play()
        }

        // Seed in-PiP dedup key BEFORE enforcing the 360p ABR cap so post-entry 1080p -> 360p
        // transitions with unchanged 16:9 ratio/actions do not re-fire setPictureInPictureParams.
        activity.pipManager.onEnteredPipMode()

        // Enforce 360p limit for PiP/Background
        activity.setForcedQualityLimit("360p")

        // Battery Saver: disconnect chat BEFORE pauseChatUi so its background-messages divider is suppressed.
        if (activity.prefs.lowBatteryModeEnabled && activity.prefs.batterySaverPauseChatInPip) {
            activity.pauseChatForLowBatteryMode()
        }

        // Pause UI updates for chat in PiP
        activity.chatUiManager.pauseChatUi()
    }

    fun rollbackPipEntry() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode) {
            Log.d(TAG, "rollbackPipEntry skipped: activity is already in PiP mode")
            return
        }
        cancelScheduledRunnables()
        suppressAutoFullscreen = false
        pendingPipUiRestore = false
        if (!isCurrentlyInPipMode) {
            if (wasMiniPlayerModeBeforePip && !activity.miniPlayerManager.isMiniPlayerMode) {
                if (activity.prefs.noMiniPlayerEnabled) {
                    activity.miniPlayerManager.closeMiniPlayer()
                    activity.handleMiniPlayerClosedCleanup()
                } else {
                    activity.enterMiniPlayerMode()
                }
            }
            activity.playerStatsSheetManager.setHostSuppressed(
                PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                false
            )
            resetSavedPipFlags()
            activity.updatePiPUi()
            return
        }
        isCurrentlyInPipMode = false
        activity.pipManager.resetDedupCache()
        restorePipUiAndChat(activity.resources.configuration)
    }

    private fun restorePipUiAndChat(newConfig: Configuration?) {
        activity.fullscreenToggleManager.onExitPipMode(
            restoreSavedVideoParams = wasTheatreModeBeforePip
        )

        // Resume UI updates and flush buffer.
        activity.chatUiManager.resumeChatUi()
        activity.chatUiManager.startFlushing()

        restoreUiFromPip(newConfig)

        // Restore quality to user preference and re-sync display refresh policy now that PiP ended
        activity.setForcedQualityLimit(null)
        val playerState = activity.ivsPlayer?.state
        if (playerState == Player.State.PLAYING || playerState == Player.State.BUFFERING) {
            activity.playerManager.reapplyPlaybackRefreshCap()
        } else {
            activity.playerManager.releasePlaybackRefreshCap()
        }

        // Re-apply IVS aspect-fitted SurfaceView bounds at the restored container size and
        // re-arm PiP params with the freshly restored on-screen video bounds.
        activity.binding.root.post {
            if (!activity.isDestroyed && !activity.isFinishing &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !activity.isInPictureInPictureMode) &&
                !isCurrentlyInPipMode
            ) {
                activity.fullscreenToggleManager.applyEffectiveVideoResizeMode()
                val mode = activity.binding.playerView.resizeMode
                activity.binding.playerView.resizeMode = mode
                activity.updatePiPUi()
            }
        }
    }

    private fun exitPipMode(newConfig: Configuration?) {
        isCurrentlyInPipMode = false
        activity.pipManager.resetDedupCache()

        val exitAction = PipTransitionPolicy.resolvePipExitAction(
            isExplicitAudioSwitch = isExplicitAudioSwitch,
            isLifecycleCreatedOrLower = !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
            isFinishing = activity.isFinishing
        )

        Log.d(TAG, "exitPipMode: action=$exitAction, lifecycle=${activity.lifecycle.currentState}")

        when (exitAction) {
            PipTransitionPolicy.PipExitAction.EXPLICIT_AUDIO_SWITCH -> {
                exitedPipMode = false
                isExplicitAudioSwitch = false
                // Remain in background audio; defer UI restoration until onStart() when user returns
                pendingPipUiRestore = true
            }
            PipTransitionPolicy.PipExitAction.DISMISSED_TO_BACKGROUND -> {
                exitedPipMode = true
                activity.ivsPlayer?.pause()
                activity.isBackgroundAudioEnabled = false
                activity.hideNotification()
                activity.setForcedQualityLimit(null)
                // Do NOT mutate orientation/system bars/dialogs or resume chat while Activity is STOPPED.
                // Defer clean foreground UI restoration to onStart().
                pendingPipUiRestore = true
            }
            PipTransitionPolicy.PipExitAction.EXPANDED_TO_FOREGROUND -> {
                exitedPipMode = true
                scheduleSuppressAutoFullscreen()
                restorePipUiAndChat(newConfig)
            }
        }
    }

    private fun restoreUiFromPip(newConfig: Configuration?) {
        val binding = activity.binding
        val effectiveConfig = newConfig ?: activity.resources.configuration
        val isConfigLandscape = effectiveConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        val isTablet = activity.isTabletOrLargeWindow()
        val isFeedScreenBeforePip = screenBeforePip == MobilePlayerActivity.AppScreen.STREAM_FEED ||
            screenBeforePip == MobilePlayerActivity.AppScreen.CLIP_FEED

        val restoreMode = PipTransitionPolicy.resolveRestoreMode(
            wasMiniPlayer = wasMiniPlayerModeBeforePip,
            hasCurrentChannel = activity.currentChannel != null,
            isStreamActive = activity.isStreamActive,
            isFeedScreenBeforePip = isFeedScreenBeforePip,
            wasTheatreMode = wasTheatreModeBeforePip,
            wasFullscreen = wasFullscreenBeforePip,
            wasSideChatVisible = wasSideChatVisibleBeforePip,
            isTablet = isTablet,
            isConfigLandscape = isConfigLandscape
        )

        Log.d(
            TAG,
            "restoreUiFromPip: mode=$restoreMode, wasMini=$wasMiniPlayerModeBeforePip, " +
                "wasFullscreen=$wasFullscreenBeforePip, wasSideChat=$wasSideChatVisibleBeforePip, " +
                "wasTheatre=$wasTheatreModeBeforePip, isLandscape=$isConfigLandscape, screen=$screenBeforePip"
        )

        val restoringBackgroundScreen = restoreMode == PipTransitionPolicy.PipRestoreMode.MINI_PLAYER ||
            restoreMode == PipTransitionPolicy.PipRestoreMode.CLOSE_MINI_PLAYER ||
            restoreMode == PipTransitionPolicy.PipRestoreMode.BACKGROUND_SCREEN_ONLY

        // Restore bottom navigation visibility based on screen context
        val shouldShowNav = restoringBackgroundScreen &&
            !wasProfileVisibleBeforePip &&
            BottomNavVisibilityPolicy.shouldShowBottomNav(screenBeforePip.name)
        if (shouldShowNav) {
            activity.showBottomNav(animated = false)
        } else {
            binding.bottomNavContainer.visibility = View.GONE
            binding.bottomNavGradient.visibility = View.GONE
        }

        // 1. Restore background screen if we are returning to mini-player / non-player screen
        if (restoringBackgroundScreen) {
            restoreBackgroundScreen()
        }

        // 2. Restore overlays that were visible before PiP (only for full/theatre/tablet player modes)
        val restoringPlayerOverlays = restoreMode == PipTransitionPolicy.PipRestoreMode.PORTRAIT_PLAYER ||
            restoreMode == PipTransitionPolicy.PipRestoreMode.THEATRE ||
            restoreMode == PipTransitionPolicy.PipRestoreMode.TABLET_SPLIT_SIDE_CHAT
        if (restoringPlayerOverlays) {
            if (wasPredictionVisibleBeforePip) binding.predictionContainer.visibility = View.VISIBLE
            if (wasPollVisibleBeforePip) binding.pollContainer.visibility = View.VISIBLE
            if (wasPinnedMessageVisibleBeforePip) binding.pinnedMessageContainer.visibility = View.VISIBLE
            if (wasEmoteComboVisibleBeforePip) binding.emoteComboContainer.visibility = View.VISIBLE
            if (wasFloatingEmoteVisibleBeforePip) binding.floatingEmoteContainer.visibility = View.VISIBLE
        }

        val palette = ThemeEngine.resolve(activity, activity.prefs)

        // 3. Apply the resolved player mode cleanly
        when (restoreMode) {
            PipTransitionPolicy.PipRestoreMode.CLOSE_MINI_PLAYER -> {
                activity.miniPlayerManager.closeMiniPlayer()
                activity.playerStatsSheetManager.dismissPlayerStatsOverlay()
                activity.playerStatsSheetManager.setHostSuppressed(
                    PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                    false
                )
            }
            PipTransitionPolicy.PipRestoreMode.MINI_PLAYER -> {
                if (activity.prefs.noMiniPlayerEnabled) {
                    activity.miniPlayerManager.closeMiniPlayer()
                    activity.handleMiniPlayerClosedCleanup()
                    activity.playerStatsSheetManager.dismissPlayerStatsOverlay()
                    activity.playerStatsSheetManager.setHostSuppressed(
                        PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                        false
                    )
                } else {
                    activity.miniPlayerTranslationX = 0f
                    activity.miniPlayerTranslationY = 0f
                    binding.videoContainer.translationX = 0f
                    binding.videoContainer.translationY = 0f
                    activity.miniPlayerManager.isMiniPlayerMode = false
                    activity.enterMiniPlayerMode()
                    activity.playerStatsSheetManager.setHostSuppressed(
                        PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                        false
                    )
                    binding.root.postDelayed({
                        if (activity.miniPlayerManager.isMiniPlayerMode) {
                            activity.miniPlayerManager.refreshInteractions()
                        }
                    }, 100)
                }
            }
            PipTransitionPolicy.PipRestoreMode.BACKGROUND_SCREEN_ONLY -> {
                activity.playerStatsSheetManager.dismissPlayerStatsOverlay()
                activity.playerStatsSheetManager.setHostSuppressed(
                    PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                    false
                )
                binding.playerScreenContainer.visibility = View.GONE
                binding.playerScreenContainer.setBackgroundColor(palette.background)
                binding.playerScreenContainer.elevation = 0f
                WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            PipTransitionPolicy.PipRestoreMode.THEATRE -> {
                prepareFullPlayerContainer(Color.BLACK)
                // FullscreenToggleManager.onExitPipMode() already restored theatre views,
                // savedVideoParams, orientation, and status bar hiding in-place.
                restoreFullPlayerChatAndAudioState()
                activity.playerStatsSheetManager.setHostSuppressed(
                    PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                    false
                )
            }
            PipTransitionPolicy.PipRestoreMode.FULLSCREEN_LANDSCAPE,
            PipTransitionPolicy.PipRestoreMode.FULLSCREEN_WITH_SIDE_CHAT -> {
                prepareFullPlayerContainer(palette.background)
                val fromConfig = !wasFullscreenBeforePip && isConfigLandscape
                activity.fullscreenToggleManager.enterFullscreen(
                    fromConfigChange = fromConfig,
                    animate = false
                )
                if (restoreMode == PipTransitionPolicy.PipRestoreMode.FULLSCREEN_WITH_SIDE_CHAT) {
                    scheduleSideChatRestore()
                }
                restoreFullPlayerChatAndAudioState()
                activity.playerStatsSheetManager.setHostSuppressed(
                    PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                    false
                )
            }
            PipTransitionPolicy.PipRestoreMode.TABLET_SPLIT_SIDE_CHAT -> {
                prepareFullPlayerContainer(palette.background)
                binding.chatContainer.visibility = View.VISIBLE
                activity.fullscreenManager.isFullscreen = false
                activity.setAllowedOrientation()
                WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                activity.fullscreenToggleManager.applyPortraitLayout()
                ViewCompat.requestApplyInsets(binding.playerScreenContainer)
                scheduleSideChatRestore()
                restoreFullPlayerChatAndAudioState()
                activity.playerStatsSheetManager.setHostSuppressed(
                    PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                    false
                )
            }
            PipTransitionPolicy.PipRestoreMode.PORTRAIT_PLAYER -> {
                prepareFullPlayerContainer(palette.background)
                binding.chatContainer.visibility = View.VISIBLE
                binding.infoPanel.visibility = View.VISIBLE
                binding.actionBar.visibility =
                    if (activity.vodManager.currentPlaybackMode != VodManager.PlaybackMode.LIVE) {
                        View.GONE
                    } else {
                        View.VISIBLE
                    }
                activity.fullscreenManager.isFullscreen = false
                activity.fullscreenToggleManager.updateTheatreModeButtonState()
                activity.setAllowedOrientation()
                WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                activity.fullscreenToggleManager.applyPortraitLayout()
                ViewCompat.requestApplyInsets(binding.playerScreenContainer)
                restoreFullPlayerChatAndAudioState()
                activity.playerStatsSheetManager.setHostSuppressed(
                    PlayerStatsOverlayPolicy.HostSuppressionReason.PIP,
                    false
                )
            }
        }

        // 4. Restore settings panel if it was visible (only while foregrounded)
        if (wasSettingsVisibleBeforePip &&
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
            !activity.isFinishing
        ) {
            activity.settingsPanelManager.showSettingsPanel()
            binding.mobileHeader.visibility = View.GONE
        }

        // Reset all saved PiP state flags cleanly
        resetSavedPipFlags()

        // Update chat padding to account for restored panels
        activity.channelUiManager.updateChatPaddingForPanels(false)
    }

    private fun prepareFullPlayerContainer(backgroundColor: Int) {
        val binding = activity.binding
        binding.mobileHeader.visibility = View.GONE
        binding.bottomNavContainer.visibility = View.GONE
        binding.bottomNavGradient.visibility = View.GONE
        binding.miniPlayerControls.visibility = View.GONE
        binding.playerScreenContainer.visibility = View.VISIBLE
        binding.playerScreenContainer.alpha = 1f
        binding.playerScreenContainer.translationX = 0f
        binding.playerScreenContainer.translationY = 0f
        binding.playerScreenContainer.translationZ = 0f
        binding.playerScreenContainer.elevation = 0f
        binding.playerScreenContainer.isClickable = true
        binding.playerScreenContainer.isFocusable = true
        binding.playerScreenContainer.setBackgroundColor(backgroundColor)
        binding.playerScreenContainer.bringToFront()
        binding.bottomSheetCoordinator.visibility = View.VISIBLE
    }

    private fun restoreFullPlayerChatAndAudioState() {
        val binding = activity.binding
        if (activity.prefs.lowBatteryModeEnabled && activity.isChatPausedForLowBattery) {
            activity.resumeChatForLowBatteryMode()
        }
        activity.currentChatErrorMessage?.let { errorMsg ->
            binding.chatErrorText.text = errorMsg
            binding.chatErrorContainer.visibility = View.VISIBLE
        }
        activity.updateChatroomHint(activity.currentChatroom)
        activity.playerManager.updateAudioOnlyVisual(activity.playerManager.isAudioOnlyActive)
    }

    private fun scheduleSideChatRestore(attemptsRemaining: Int = 5) {
        pendingSideChatRestoreRunnable?.let { activity.binding.root.removeCallbacks(it) }
        val restoreTask = Runnable {
            pendingSideChatRestoreRunnable = null
            if (activity.isDestroyed || activity.isFinishing) return@Runnable
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode) return@Runnable
            val toggleManager = activity.fullscreenToggleManager
            if (toggleManager.isSideChatVisible || toggleManager.isTheatreMode) return@Runnable
            val root = activity.binding.root
            val isLandscapeNow = if (root.width > 0 && root.height > 0) {
                root.width > root.height
            } else {
                activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            if (isLandscapeNow) {
                toggleManager.showSideChat(skipAnimation = true)
            } else if (attemptsRemaining > 1) {
                scheduleSideChatRestore(attemptsRemaining - 1)
            }
        }
        pendingSideChatRestoreRunnable = restoreTask
        activity.binding.root.postDelayed(restoreTask, SIDE_CHAT_RESTORE_DELAY_MS)
    }

    private fun restoreBackgroundScreen() {
        val binding = activity.binding
        if (wasProfileVisibleBeforePip && activity.channelProfileManager.isChannelProfileVisible) {
            binding.channelProfileContainer.root.visibility = View.VISIBLE
            binding.mobileHeader.visibility = View.GONE
            return
        }
        when (screenBeforePip) {
            MobilePlayerActivity.AppScreen.HOME -> {
                binding.homeScreenContainer.root.visibility = View.VISIBLE
                binding.mobileHeader.visibility = View.VISIBLE
            }
            MobilePlayerActivity.AppScreen.BROWSE -> {
                binding.browseScreenContainer.root.visibility = View.VISIBLE
                binding.mobileHeader.visibility = View.VISIBLE
            }
            MobilePlayerActivity.AppScreen.FOLLOWING -> {
                binding.followingScreenContainer.root.visibility = View.VISIBLE
                binding.mobileHeader.visibility = View.VISIBLE
            }
            MobilePlayerActivity.AppScreen.CHANNEL_PROFILE -> {
                binding.channelProfileContainer.root.visibility = View.VISIBLE
                binding.mobileHeader.visibility = View.GONE
            }
            MobilePlayerActivity.AppScreen.CATEGORY_DETAILS -> {
                binding.categoryDetailsContainer.root.visibility = View.VISIBLE
                binding.mobileHeader.visibility = View.GONE
            }
            MobilePlayerActivity.AppScreen.STREAM_FEED -> {
                activity.streamFeedManager.restoreVisibility()
                binding.mobileHeader.visibility = View.GONE
            }
            MobilePlayerActivity.AppScreen.CLIP_FEED -> {
                activity.clipFeedManager.restoreVisibility()
                binding.mobileHeader.visibility = View.GONE
            }
            MobilePlayerActivity.AppScreen.COLLECTIBLES -> {
                binding.collectiblesContainer.root.visibility = View.VISIBLE
                binding.mobileHeader.visibility = View.GONE
            }
            MobilePlayerActivity.AppScreen.DROPS -> {
                binding.dropsContainer.root.visibility = View.VISIBLE
                binding.mobileHeader.visibility = View.GONE
            }
        }
    }

    private fun resetSavedPipFlags() {
        wasProfileVisibleBeforePip = false
        wasMiniPlayerModeBeforePip = false
        wasSettingsVisibleBeforePip = false
        wasPredictionVisibleBeforePip = false
        wasPollVisibleBeforePip = false
        wasPinnedMessageVisibleBeforePip = false
        wasEmoteComboVisibleBeforePip = false
        wasFloatingEmoteVisibleBeforePip = false
        wasFullscreenBeforePip = false
        wasTheatreModeBeforePip = false
        wasSideChatVisibleBeforePip = false
        wasStreamPausedBeforePip = false
    }
}

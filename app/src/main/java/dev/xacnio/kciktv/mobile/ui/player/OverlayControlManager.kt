/**
 * File: OverlayControlManager.kt
 *
 * Description: Manages the visibility and behavior of the main Player Overlay.
 * It controls the showing and hiding of UI panels (Info, Actions, Top Bar), handles screen taps
 * for toggling controls, and coordinates with Theatre Mode and Tablet layouts.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.view.View
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R

/**
 * Manages player overlay visibility and interactions.
 */
class OverlayControlManager(private val activity: MobilePlayerActivity) {

    private val binding get() = activity.binding
    private val miniPlayerManager get() = activity.miniPlayerManager
    private val vodManager get() = activity.vodManager
    private val overlayManager get() = activity.overlayManager
    private val ivsPlayer get() = activity.ivsPlayer
    private val mainHandler get() = activity.mainHandler
    private val hideOverlayRunnable get() = activity.getHideOverlayRunnable()
    private val startMarqueeRunnable get() = activity.startMarqueeRunnable

    /**
     * Toggles overlay visibility.
     */
    fun toggleOverlay() {
        val isVisible = binding.videoOverlay.visibility == View.VISIBLE ||
            binding.playPauseOverlay.visibility == View.VISIBLE
        if (isVisible) {
            hideOverlay()
        } else {
            showOverlay()
        }
    }

    /**
     * Shows the player overlay with all controls.
     *
     * @param showControls Reveal the center play/pause + rewind/forward overlay. False for the
     * brief auto-reveal on channel open, until the user actually taps the screen.
     */
    fun showOverlay(showControls: Boolean = true) {
        // Don't show overlay in mini player or PiP mode
        if (miniPlayerManager.isMiniPlayerMode || activity.isInPictureInPictureMode) return

        val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (e: Exception) { false }

        if (isTheatreMode) {
            // In Theatre Mode, theatreTopBar hosts all active top controls; videoOverlay/videoTopBar
            // have their controls reparented out so keep them hidden to avoid empty bars.
            binding.videoOverlay.visibility = View.GONE
            binding.videoTopBar.visibility = View.GONE
        } else {
            binding.videoOverlay.visibility = View.VISIBLE
            binding.videoTopBar.visibility = View.VISIBLE
        }
        activity.broadcastManager.updateBatteryLabelUi()
        activity.playbackStatusManager.updateLatencyLabelUi()
        updateRefreshButtonUi()

        // Handle error/offline state visibility
        if (activity.isErrorStateActive) {
            binding.errorOverlay.visibility = View.VISIBLE
            binding.retryButton.visibility = View.VISIBLE
            binding.playPauseOverlay.visibility = View.GONE
        } else {
            binding.errorOverlay.visibility = View.GONE
            binding.retryButton.visibility = View.GONE
            binding.playPauseOverlay.visibility = if (showControls) View.VISIBLE else View.GONE
        }

        val isTablet = activity.resources.getBoolean(R.bool.is_tablet)
        val isSideChatVisible = try { activity.fullscreenToggleManager.isSideChatVisible } catch (e: Exception) { false }

        // Determine which panels to show
        val showInfoPanel = !isTheatreMode
        val isLiveMode = vodManager.currentPlaybackMode == VodManager.PlaybackMode.LIVE
        val shouldShowActionBar = when {
            !isLiveMode -> false
            isTheatreMode || (isTablet && isSideChatVisible) -> true
            activity.isFullscreen -> false
            else -> true
        }

        // Animate both panels together as one smooth surface
        activity.channelUiManager.animatePanelsIn(showInfoPanel, shouldShowActionBar)
        
        if (isTheatreMode && shouldShowActionBar) {
            binding.actionBar.bringToFront()
        }
        
        if (!activity.isFullscreen || isTheatreMode) overlayManager.updatePinnedGiftsUI()
        activity.updateChatOverlayMargin()

        // Update play/pause icon
        ivsPlayer?.let { player ->
            if (player.state == Player.State.PLAYING) {
                binding.playPauseButton.setImageResource(R.drawable.ic_pause)
            } else {
                binding.playPauseButton.setImageResource(R.drawable.ic_play_arrow)
            }
        }

        // Delay marquee start to allow reading the beginning
        binding.infoStreamTitle.isSelected = false
        binding.infoStreamTitle.removeCallbacks(startMarqueeRunnable)
        binding.infoStreamTitle.postDelayed(startMarqueeRunnable, 1500)
        // Re-enable tags marquee whenever overlay becomes visible (paired with hideOverlay disable).
        binding.infoTagsText.isSelected = true

        mainHandler.removeCallbacks(hideOverlayRunnable)
        mainHandler.postDelayed(hideOverlayRunnable, 3000)
        
        // Notify side chat manager
        try {
            activity.fullscreenToggleManager.updateSideChatOverlayState(true)
        } catch(e: Exception) {}
    }

    /**
     * Hides the player overlay.
     */
    fun hideOverlay() {
        binding.videoOverlay.visibility = View.GONE
        binding.videoTopBar.visibility = View.GONE
        binding.playPauseOverlay.visibility = View.GONE
        binding.errorOverlay.visibility = View.GONE
        binding.retryButton.visibility = View.GONE
        val isTablet = activity.resources.getBoolean(R.bool.is_tablet)
        val isPortrait = activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (e: Exception) { false }

        val isSideChatVisible = try { activity.fullscreenToggleManager.isSideChatVisible } catch (e: Exception) { false }

        // Info panel should be visible on tablets in portrait OR landscape split-view (not fullscreen)
        val shouldKeepInfoVisible = isTablet && (isPortrait || (isSideChatVisible && !activity.isFullscreen)) && !isTheatreMode
        val shouldKeepActionVisible = isTablet && isSideChatVisible && vodManager.currentPlaybackMode == VodManager.PlaybackMode.LIVE

        // Stop marquees. TextView marquee posts a frame callback every ~50ms via Choreographer
        // regardless of visibility, so leaving isSelected=true on a GONE overlay keeps burning CPU.
        binding.infoStreamTitle.isSelected = false
        binding.infoStreamTitle.removeCallbacks(startMarqueeRunnable)
        binding.infoTagsText.isSelected = false

        // Animate both panels out together as one smooth retraction
        activity.channelUiManager.animatePanelsOut(
            hideInfoPanel = !shouldKeepInfoVisible,
            hideActionBar = !shouldKeepActionVisible
        )

        activity.updateChatOverlayMargin()
        mainHandler.removeCallbacks(hideOverlayRunnable)
        
        // Notify side chat manager
        try {
            activity.fullscreenToggleManager.updateSideChatOverlayState(false)
        } catch(e: Exception) {}
    }

    fun updateRefreshButtonUi() {
        if (!activity.isPlayerBindingReady()) return
        val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (_: Exception) { false }
        val isInPip = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N &&
            activity.isInPictureInPictureMode
        val isMiniPlayer = try { activity.miniPlayerManager.isMiniPlayerMode } catch (_: Exception) { false }
        binding.refreshPlayerButton.visibility =
            if (activity.prefs.playerRefreshButtonEnabled && !isTheatreMode && !isInPip && !isMiniPlayer) {
                View.VISIBLE
            } else {
                View.GONE
            }
    }

    /**
     * Handles screen tap to toggle overlay visibility.
     */
    fun handleScreenTap() {
        if (binding.playPauseOverlay.visibility == View.VISIBLE || binding.videoOverlay.visibility == View.VISIBLE) {
            hideOverlay()
            activity.stopProgressUpdater()
        } else {
            showOverlay()
            activity.startProgressUpdater()
        }
    }
}

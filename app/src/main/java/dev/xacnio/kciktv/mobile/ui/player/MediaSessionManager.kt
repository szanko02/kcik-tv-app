/**
 * File: MediaSessionManager.kt
 *
 * Description: Manages the Android MediaSession integration.
 * It handles the creation and release of the media session, updates playback state (playing/paused)
 * for external controllers (like Bluetooth headsets or lock screen), and coordinates with the notification manager.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import dev.xacnio.kciktv.shared.ui.player.MediaSessionHelper

import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.mobile.MobilePlayerActivity

/**
 * Pure-Kotlin dispatcher for MediaSession transport controls so pause/play/stop share
 * the exact same manual-pause and auto-reload invalidation rules as on-screen/PiP controls.
 */
internal object MediaSessionControlDispatcher {
    fun handlePlay(
        controlState: PlaybackControlState,
        clearSleepTimerPause: () -> Unit,
        resumeDeferredInitialLoad: () -> Boolean,
        playPlayer: () -> Unit,
        onPlaybackStateUpdated: (isPlaying: Boolean) -> Unit
    ) {
        clearSleepTimerPause()
        controlState.setUserPaused(false)
        if (!resumeDeferredInitialLoad()) {
            playPlayer()
        }
        onPlaybackStateUpdated(true)
    }

    fun handlePause(
        controlState: PlaybackControlState,
        cancelPendingAutoReloads: () -> Unit,
        pausePlayer: () -> Unit,
        onPlaybackStateUpdated: (isPlaying: Boolean) -> Unit
    ) {
        controlState.setUserPaused(true)
        cancelPendingAutoReloads()
        pausePlayer()
        onPlaybackStateUpdated(false)
    }

    fun handleStop(
        controlState: PlaybackControlState,
        cancelPendingAutoReloads: () -> Unit,
        pausePlayer: () -> Unit,
        hideNotification: () -> Unit,
        onStoppedUiUpdated: () -> Unit
    ) {
        controlState.setUserPaused(true)
        controlState.isPlaybackStoppedByHost = true
        cancelPendingAutoReloads()
        pausePlayer()
        hideNotification()
        onStoppedUiUpdated()
    }
}

/**
 * Manages media session setup, state updates, and playback notifications.
 */
class MediaSessionManager(
    private val activity: MobilePlayerActivity
) {
    private val playbackNotificationManager get() = activity.playbackNotificationManager
    
    var mediaSessionHelper: MediaSessionHelper? = null
        private set

    fun setupMediaSession() {
        mediaSessionHelper = MediaSessionHelper(activity, object : MediaSessionHelper.MediaSessionListener {
            override fun onPlayRequested() {
                MediaSessionControlDispatcher.handlePlay(
                    controlState = activity.playbackControlState,
                    clearSleepTimerPause = { activity.sleepTimerManager.clearSleepTimerPause() },
                    resumeDeferredInitialLoad = activity::resumeDeferredInitialLoad,
                    playPlayer = { activity.ivsPlayer?.play() },
                    onPlaybackStateUpdated = { playing ->
                        updateMediaSessionState(playing)
                        activity.updatePiPUi(playing)
                        if (activity.isBackgroundAudioEnabled) showNotification(playing)
                    }
                )
            }
            override fun onPauseRequested() {
                MediaSessionControlDispatcher.handlePause(
                    controlState = activity.playbackControlState,
                    cancelPendingAutoReloads = { activity.playerManager.cancelPendingAutoReloads() },
                    pausePlayer = { activity.ivsPlayer?.pause() },
                    onPlaybackStateUpdated = { playing ->
                        updateMediaSessionState(playing)
                        activity.updatePiPUi(playing)
                        if (activity.isBackgroundAudioEnabled) showNotification(playing)
                    }
                )
            }
            override fun onMuteRequested() {
                activity.playerControlsManager.toggleMute()
            }
            override fun onStopRequested() {
                MediaSessionControlDispatcher.handleStop(
                    controlState = activity.playbackControlState,
                    cancelPendingAutoReloads = { activity.playerManager.cancelPendingAutoReloads() },
                    pausePlayer = { activity.ivsPlayer?.pause() },
                    hideNotification = { hideNotification() },
                    onStoppedUiUpdated = { activity.updatePiPUi(false) }
                )
            }
        })
        mediaSessionHelper?.setupMediaSession()
    }

    fun updateMediaSessionState(overrideIsPlaying: Boolean? = null) {
        val isPlaying = overrideIsPlaying ?: (activity.ivsPlayer?.state == Player.State.PLAYING)
        val isMuted = activity.ivsPlayer?.volume == 0f
        mediaSessionHelper?.updateMediaSessionState(isPlaying, isMuted, activity.currentChannel, activity.currentProfileBitmap)

        if (activity.isBackgroundAudioEnabled) {
            showNotification()
        }
    }

    fun hideNotification() {
        playbackNotificationManager.hideNotification(mediaSessionHelper)
    }

    fun showNotification(overrideIsPlaying: Boolean? = null, forceService: Boolean = false) {
        playbackNotificationManager.showNotification(
            overrideIsPlaying,
            activity.ivsPlayer,
            activity.currentChannel,
            activity.currentProfileBitmap,
            forceService = forceService,
            sessionToken = mediaSessionHelper?.getSessionToken()
        )
    }

    fun getThemeIconRes(): Int = playbackNotificationManager.getThemeIconRes()

    fun release() {
        mediaSessionHelper?.release()
        mediaSessionHelper = null
    }
}

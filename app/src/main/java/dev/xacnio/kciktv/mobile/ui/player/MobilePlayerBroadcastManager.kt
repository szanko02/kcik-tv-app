/**
 * File: MobilePlayerBroadcastManager.kt
 *
 * Description: Handles Broadcast Receivers for player control events.
 * It listens for system-level or notification-based intents such as Play/Pause, Mute,
 * Audio-Only toggle, and Stop Playback commands, invoking the appropriate player actions.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.view.View
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.core.content.ContextCompat
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.PlaybackService
import dev.xacnio.kciktv.shared.ui.utils.EmoteManager

/**
 * Pure-Kotlin dispatcher for PiP and notification broadcast playback controls.
 * Routes manual pause/play/stop through the shared PlaybackControlState so delayed
 * auto-reloads and Activity onResume() always honor user pause decisions.
 */
internal object BroadcastPlaybackControlDispatcher {
    fun handlePlayPauseToggle(
        isErrorOverlayVisible: Boolean,
        isCurrentlyPlaying: Boolean,
        controlState: PlaybackControlState,
        clearSleepTimerPause: () -> Unit,
        cancelPendingAutoReloads: () -> Unit,
        resumeDeferredInitialLoad: () -> Boolean,
        seekLiveEdgeIfNeeded: () -> Unit,
        playPlayer: () -> Unit,
        pausePlayer: () -> Unit,
        onPlaybackStateUpdated: (willPlay: Boolean) -> Unit
    ) {
        if (isErrorOverlayVisible) return
        val willPlay = !isCurrentlyPlaying
        if (willPlay) {
            clearSleepTimerPause()
            controlState.setUserPaused(false)
            if (!resumeDeferredInitialLoad()) {
                seekLiveEdgeIfNeeded()
                playPlayer()
            }
        } else {
            controlState.setUserPaused(true)
            cancelPendingAutoReloads()
            pausePlayer()
        }
        onPlaybackStateUpdated(willPlay)
    }

    fun handleReturnToLivePlay(
        controlState: PlaybackControlState,
        clearSleepTimerPause: () -> Unit,
        seekLiveEdge: () -> Unit,
        playPlayer: () -> Unit,
        onPlaybackStateUpdated: () -> Unit
    ) {
        clearSleepTimerPause()
        controlState.setUserPaused(false)
        seekLiveEdge()
        playPlayer()
        onPlaybackStateUpdated()
    }

    fun handleStopPlayback(
        controlState: PlaybackControlState,
        cancelPendingAutoReloads: () -> Unit,
        pausePlayer: () -> Unit,
        onStoppedCleanup: () -> Unit
    ) {
        controlState.setUserPaused(true)
        controlState.isPlaybackStoppedByHost = true
        cancelPendingAutoReloads()
        pausePlayer()
        onStoppedCleanup()
    }
}

class MobilePlayerBroadcastManager(private val activity: MobilePlayerActivity) {

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null || intent.action != activity.PIP_CONTROL_ACTION) return

            when (intent.getIntExtra(activity.EXTRA_CONTROL_TYPE, 0)) {
                activity.CONTROL_TYPE_PLAY_PAUSE -> {
                    val fromNotification = intent.getBooleanExtra("from_notification", false)
                    BroadcastPlaybackControlDispatcher.handlePlayPauseToggle(
                        isErrorOverlayVisible = activity.binding.errorOverlay.visibility == View.VISIBLE,
                        isCurrentlyPlaying = activity.ivsPlayer?.state == Player.State.PLAYING,
                        controlState = activity.playbackControlState,
                        clearSleepTimerPause = { activity.sleepTimerManager.clearSleepTimerPause() },
                        cancelPendingAutoReloads = { activity.playerManager.cancelPendingAutoReloads() },
                        resumeDeferredInitialLoad = activity::resumeDeferredInitialLoad,
                        seekLiveEdgeIfNeeded = {
                            val isDvrActive = activity.dvrPlaybackUrl != null &&
                                activity.currentStreamUrl == activity.dvrPlaybackUrl
                            if (activity.vodManager.currentPlaybackMode == VodManager.PlaybackMode.LIVE && !isDvrActive) {
                                activity.ivsPlayer?.seekTo(activity.ivsPlayer?.duration ?: 0L)
                            }
                        },
                        playPlayer = { activity.ivsPlayer?.play() },
                        pausePlayer = { activity.ivsPlayer?.pause() },
                        onPlaybackStateUpdated = { willPlay ->
                            activity.updatePiPUi(willPlay)
                            activity.updateMediaSessionState(willPlay)
                            if (activity.isBackgroundAudioEnabled || fromNotification) {
                                activity.showNotification(willPlay)
                            }
                        }
                    )
                }
                activity.CONTROL_TYPE_LIVE -> {
                    BroadcastPlaybackControlDispatcher.handleReturnToLivePlay(
                        controlState = activity.playbackControlState,
                        clearSleepTimerPause = { activity.sleepTimerManager.clearSleepTimerPause() },
                        seekLiveEdge = { activity.ivsPlayer?.seekTo(activity.ivsPlayer?.duration ?: 0L) },
                        playPlayer = { activity.ivsPlayer?.play() },
                        onPlaybackStateUpdated = { activity.updateMediaSessionState() }
                    )
                }
                activity.CONTROL_TYPE_AUDIO_ONLY -> {
                    val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode
                    if (inPip) {
                        activity.isExplicitAudioSwitch = true // Prevent stopping when exiting PiP via this action
                    }
                    activity.isBackgroundAudioEnabled = true
                    activity.showNotification(true) // Start foreground service before going to background, enforce ongoing
                    activity.moveTaskToBack(true)
                    AppToast.makeText(activity, activity.getString(R.string.background_audio_active), Toast.LENGTH_SHORT).show()
                    activity.updateMediaSessionState(true)

                    // Enforce 360p limit for Audio Only (saves data in background)
                    activity.setForcedQualityLimit("360p")
                }
                activity.CONTROL_TYPE_MUTE -> {
                    activity.playerControlsManager.toggleMute()
                }
            }
        }
    }

    private val stopPlaybackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PlaybackService.ACTION_STOP_PLAYBACK) {
                BroadcastPlaybackControlDispatcher.handleStopPlayback(
                    controlState = activity.playbackControlState,
                    cancelPendingAutoReloads = { activity.playerManager.cancelPendingAutoReloads() },
                    pausePlayer = { activity.ivsPlayer?.pause() },
                    onStoppedCleanup = {
                        // Reset States
                        activity.isBackgroundAudioEnabled = false
                        // currentChannel = null // Keep channel loaded so user can resume if they open app

                        // Close PiP if active
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode) {
                            activity.moveTaskToBack(true)
                        }

                        // Hide Notification & Stop Service
                        activity.hideNotification()
                        activity.updatePiPUi(false)
                    }
                )
            }
        }
    }

    // While audio playback continues with the screen locked, nothing is on screen to
    // animate, yet the shared emote animations keep decoding frames and scheduling work
    // on the UI thread (Glide is bound to the application context, so it never pauses on
    // its own). Stop all emote animations on screen-off and resume them on screen-on.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    val isPlaying = activity.ivsPlayer?.state == Player.State.PLAYING
                    val audioMode = activity.isBackgroundAudioEnabled ||
                        activity.prefs.backgroundAudioEnabled
                    if (isPlaying && audioMode) {
                        EmoteManager.pauseAllAnimations()
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    EmoteManager.resumeAllAnimations()
                    activity.sleepTimerManager.reconcileIfExpired()
                }
            }
        }
    }

    private var lastBatteryPercent: Int = -1
    private var lastBatteryCharging: Boolean = false
    private var isBatteryReceiverRegistered: Boolean = false
    private var areReceiversRegistered: Boolean = false
    private var batteryLevelDrawable: BatteryLevelDrawable? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                updateBatteryFromIntent(intent)
            }
        }
    }

    private fun updateBatteryFromIntent(intent: Intent?) {
        if (intent == null) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return
        lastBatteryPercent = BatteryFillPolicy.clampLevel(((level * 100f) / scale).toInt())
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        lastBatteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        updateBatteryLabelUi()
    }

    fun updateBatteryLabelUi() {
        if (!activity.isPlayerBindingReady()) return
        val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (_: Exception) { false }
        val isInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode
        val isMiniPlayer = try { activity.miniPlayerManager.isMiniPlayerMode } catch (_: Exception) { false }
        val shouldShow = activity.prefs.fullscreenBatteryBadgeEnabled &&
            activity.isFullscreen &&
            !isTheatreMode &&
            !isInPip &&
            !isMiniPlayer &&
            lastBatteryPercent >= 0
        val label = activity.binding.batteryLabel
        if (shouldShow) {
            val drawable = batteryLevelDrawable ?: BatteryLevelDrawable(activity).also {
                batteryLevelDrawable = it
            }
            drawable.update(lastBatteryPercent, lastBatteryCharging)
            if (label.compoundDrawablesRelative[0] !== drawable) {
                label.setCompoundDrawablesRelative(drawable, null, null, null)
            }
            label.setTextColor(BatteryFillPolicy.resolveFillColor(lastBatteryPercent, lastBatteryCharging))
            val text = BatteryFillPolicy.formatPercentText(lastBatteryPercent)
            if (label.text != text) {
                label.text = text
            }
            if (label.visibility != View.VISIBLE) {
                label.visibility = View.VISIBLE
            }
        } else if (label.visibility != View.GONE) {
            label.visibility = View.GONE
        }
    }

    fun registerReceivers() {
        // Defensive: if a previous activity was killed while paused (screen off), the
        // static paused flag would survive and start fresh emotes static. Clear it here.
        EmoteManager.resumeAllAnimations()

        if (areReceiversRegistered) return

        val pipFilter = IntentFilter(activity.PIP_CONTROL_ACTION)
        ContextCompat.registerReceiver(
            activity, pipReceiver, pipFilter, ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val stopFilter = IntentFilter(PlaybackService.ACTION_STOP_PLAYBACK)
        ContextCompat.registerReceiver(
            activity, stopPlaybackReceiver, stopFilter, ContextCompat.RECEIVER_NOT_EXPORTED
        )

        // SCREEN_ON/OFF are protected broadcasts that can only be received by a
        // runtime-registered receiver (not the manifest). Sender is the system, so
        // NOT_EXPORTED is the correct, safest visibility.
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            activity, screenReceiver, screenFilter, ContextCompat.RECEIVER_NOT_EXPORTED
        )

        if (!isBatteryReceiverRegistered) {
            val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val stickyBattery = ContextCompat.registerReceiver(
                activity, batteryReceiver, batteryFilter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isBatteryReceiverRegistered = true
            updateBatteryFromIntent(stickyBattery)
        }
        areReceiversRegistered = true
    }

    fun unregisterReceivers() {
        if (!areReceiversRegistered && !isBatteryReceiverRegistered) return
        areReceiversRegistered = false
        runCatching { activity.unregisterReceiver(pipReceiver) }
        runCatching { activity.unregisterReceiver(stopPlaybackReceiver) }
        runCatching { activity.unregisterReceiver(screenReceiver) }
        if (isBatteryReceiverRegistered) {
            isBatteryReceiverRegistered = false
            runCatching { activity.unregisterReceiver(batteryReceiver) }
        }
    }
}

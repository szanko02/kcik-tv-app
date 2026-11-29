/**
 * File: PipManager.kt
 *
 * Description: Manages Android's System Picture-in-Picture (PiP) mode.
 * It constructs the PiP parameters (aspect ratio, actions), handles the `enterPictureInPictureMode` call,
 * and manages user triggers like the "Home" button leave hint.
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
import androidx.annotation.RequiresApi
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R

/**
 * Manages Picture-in-Picture (PiP) mode functionality.
 */
class PipManager(private val activity: MobilePlayerActivity) {

    private val prefs get() = activity.prefs
    private val ivsPlayer get() = activity.ivsPlayer
    private var lastAppliedPipKey: String? = null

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
     * Returns true when the user can manually enter PiP right now (supported & not audio-only).
     */
    fun canEnterPipManually(): Boolean {
        return isPipSupported() && !activity.playerManager.isAudioOnlyActive
    }

    /**
     * Handles user leave hint to potentially enter PiP mode.
     */
    fun handleUserLeaveHint() {
        // Audio-only already has no video to show — a PiP window would just be an empty/frozen
        // box. Skip it and go straight to background audio, same as the PiP "Audio Only" action.
        if (activity.playerManager.isAudioOnlyActive) {
            activity.isExplicitAudioSwitch = true
            activity.isBackgroundAudioEnabled = true
            activity.showNotification(true)
            activity.moveTaskToBack(true)
            activity.updateMediaSessionState(true)
            return
        }

        // Enter PIP when user presses home button IF auto-pip is enabled, supported,
        // stream is active (playing or buffering), and not in Theatre Mode.
        val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (_: Exception) { false }
        if (isPipSupported() && prefs.autoPipEnabled && activity.isStreamActive && !isTheatreMode) {
            // Ensure we exit mini-player mode before entering PIP to avoid UI glitches
            if (activity.miniPlayerManager.isMiniPlayerMode) {
                // Signal to PipStateManager that we were in mini-player mode before exiting it here
                activity.pipStateManager.setWasMiniPlayerModeBeforePip(true)
                activity.exitMiniPlayerMode()
            }
            enterPipMode()
        }
    }

    /**
     * Enters Picture-in-Picture mode.
     * Works for manual triggers (PiP button / Video Settings) even when autoPipEnabled is false.
     * Returns true if PiP was successfully entered, false otherwise.
     */
    fun enterPipMode(): Boolean {
        if (!isPipSupported()) return false
        if (activity.playerManager.isAudioOnlyActive) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                // Exit mini-player mode first if active so PiP snapshots full video and restores cleanly
                if (activity.miniPlayerManager.isMiniPlayerMode) {
                    activity.pipStateManager.setWasMiniPlayerModeBeforePip(true)
                    activity.exitMiniPlayerMode()
                }

                // Build PiP params BEFORE mutating videoContainer so sourceRectHint reflects pre-PiP bounds
                val params = getPipParams()

                // Ensure UI is prepared BEFORE entering PiP so the system snapshot is clean.
                // PipStateManager delegates pre-PiP layout capture to FullscreenToggleManager first.
                activity.pipStateManager.onPictureInPictureModeChanged(true)

                val entered = activity.enterPictureInPictureMode(params)

                if (!entered) {
                    // PiP was rejected by the system — roll back the state change so the UI
                    // isn't stuck in the "everything hidden" PiP layout when the user returns.
                    Log.w(TAG, "enterPictureInPictureMode returned false — rolling back PiP state")
                    activity.fullscreenToggleManager.onExitPipMode()
                    activity.pipStateManager.onPictureInPictureModeChanged(false)
                    return false
                }

                activity.analytics.logPipModeEntered()
                return true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to enter PIP mode: ${e.message}")
                try { activity.fullscreenToggleManager.onExitPipMode() } catch (_: Exception) {}
                try { activity.pipStateManager.onPictureInPictureModeChanged(false) } catch (_: Exception) {}
            }
        }
        return false
    }

    /**
     * Updates the PiP UI with current state.
     * Deduplicates redundant calls while already in PiP so SystemUI's PiP controls overlay
     * is not reset/dismissed during buffering or quality transitions.
     */
    fun updatePiPUi(overrideIsPlaying: Boolean? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val isInPip = activity.isInPictureInPictureMode
                val key = buildPipStateKey(overrideIsPlaying)
                if (isInPip && key == lastAppliedPipKey) return
                lastAppliedPipKey = key
                activity.setPictureInPictureParams(getPipParams(overrideIsPlaying))
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private fun buildPipStateKey(overrideIsPlaying: Boolean?): String {
        val quality = ivsPlayer?.quality
        val w = quality?.width ?: 0
        val h = quality?.height ?: 0
        val isMuted = ivsPlayer?.volume == 0f
        val isPlaying = overrideIsPlaying ?: (ivsPlayer?.state == Player.State.PLAYING)
        val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (_: Exception) { false }
        val autoEnter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            prefs.autoPipEnabled &&
            !activity.playerManager.isAudioOnlyActive &&
            !isTheatreMode &&
            (overrideIsPlaying ?: activity.isStreamActive)
        return "$w:$h:$isMuted:$isPlaying:$autoEnter"
    }

    /**
     * Builds PiP parameters with remote actions.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    fun getPipParams(overrideIsPlaying: Boolean? = null): android.app.PictureInPictureParams {
        var quality = ivsPlayer?.quality
        val width = quality?.width ?: 0
        val height = quality?.height ?: 0
        
        val aspectRatio = if (width > 0 && height > 0) {
             val ratio = width.toFloat() / height.toFloat()
             // Clamp aspect ratio between 1/2.39 and 2.39/1 (Android Limits)
             val minRatio = 1 / 2.39f
             val maxRatio = 2.39f
             
             if (ratio < minRatio) {
                 android.util.Rational(100, 239)
             } else if (ratio > maxRatio) {
                 android.util.Rational(239, 100)
             } else {
                 android.util.Rational(width, height)
             }
        } else {
             android.util.Rational(16, 9)
        }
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

        // Provide source rect hint from videoContainer ONLY before entering PiP (not while
        // already shrunk inside PiP, which would feed stale mini-window coords to SystemUI).
        if (!activity.isInPictureInPictureMode) {
            val sourceRect = Rect()
            if (activity.binding.videoContainer.getGlobalVisibleRect(sourceRect) && !sourceRect.isEmpty) {
                builder.setSourceRectHint(sourceRect)
            }
        }

        // Android 12+ (API 31): Always explicitly update auto-enter PiP so toggling autoPipEnabled
        // off or entering Theatre Mode / Audio-Only takes effect immediately.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (_: Exception) { false }
            val autoEnter = prefs.autoPipEnabled &&
                !activity.playerManager.isAudioOnlyActive &&
                !isTheatreMode &&
                (overrideIsPlaying ?: activity.isStreamActive)
            Log.d(TAG, "getPipParams: setAutoEnterEnabled($autoEnter)")
            builder.setAutoEnterEnabled(autoEnter)
        }
        
        return builder.build()
    }
}

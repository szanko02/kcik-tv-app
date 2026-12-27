/**
 * File: PlayerManager.kt
 *
 * Description: Core manager for the Amazon IVS Player instance.
 * It handles player initialization, listener registration, state changes (Idle, Buffering, Playing),
 * error handling, quality selection logic, and audio effect processing (DynamicsProcessing).
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.animation.ObjectAnimator
import android.content.Context
import android.media.audiofx.DynamicsProcessing
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.constraintlayout.widget.ConstraintLayout
import com.amazonaws.ivs.player.Player
import com.amazonaws.ivs.player.Quality
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.tv.TvPlaybackAbrPolicy
import dev.xacnio.kciktv.databinding.ActivityMobilePlayerBinding
import java.nio.ByteBuffer
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import androidx.core.net.toUri
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.bumptech.glide.Glide
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import androidx.lifecycle.LifecycleCoroutineScope
import dev.xacnio.kciktv.mobile.BlerpBottomSheetFragment
import android.net.Uri

/**
 * Pure-Kotlin guards deciding whether an async reload result or playback start is permitted
 * given current lifecycle, PiP, background-audio, sleep-timer, and explicit pause/stop state.
 */
internal object PlaybackAutoReloadPolicy {

    fun canStartPlaybackNow(
        isFinishingOrDestroyed: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean,
        isPlaybackStoppedByHost: Boolean,
        isUserPaused: Boolean,
        isActivityStarted: Boolean,
        isInPipMode: Boolean,
        isBackgroundAudioPermitted: Boolean
    ): Boolean {
        if (isFinishingOrDestroyed) return false
        if (isPausedBySleepTimer || isClosingAppForSleepTimer) return false
        if (isPlaybackStoppedByHost || isUserPaused) return false
        return isActivityStarted || isInPipMode || isBackgroundAudioPermitted
    }

    fun canApplyAsyncReload(
        isAutoReloadSessionValid: Boolean,
        isFinishingOrDestroyed: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean,
        isPlaybackStoppedByHost: Boolean,
        isUserPaused: Boolean,
        isActivityStarted: Boolean,
        isInPipMode: Boolean,
        isBackgroundAudioPermitted: Boolean
    ): Boolean {
        if (!isAutoReloadSessionValid) return false
        return canStartPlaybackNow(
            isFinishingOrDestroyed = isFinishingOrDestroyed,
            isPausedBySleepTimer = isPausedBySleepTimer,
            isClosingAppForSleepTimer = isClosingAppForSleepTimer,
            isPlaybackStoppedByHost = isPlaybackStoppedByHost,
            isUserPaused = isUserPaused,
            isActivityStarted = isActivityStarted,
            isInPipMode = isInPipMode,
            isBackgroundAudioPermitted = isBackgroundAudioPermitted
        )
    }

    fun shouldAutoResumeOnActivityResume(
        isPlayerVisible: Boolean,
        hasStreamUrl: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean,
        isUserPaused: Boolean,
        isPausedByLifecycleStop: Boolean
    ): Boolean {
        if (!isPlayerVisible || !hasStreamUrl) return false
        if (isPausedBySleepTimer || isClosingAppForSleepTimer) return false
        if (isUserPaused) return false
        return isPausedByLifecycleStop
    }
}

/**
 * Single shared pause/stop/auto-reload state used by on-screen controls, MediaSession,
 * PiP controls, notification controls, and Activity lifecycle transitions.
 */
internal class PlaybackControlState {
    @Volatile
    var isUserPaused: Boolean = false
        private set

    @Volatile
    var isPlaybackStoppedByHost: Boolean = false

    @Volatile
    var isPausedByLifecycleStop: Boolean = false
        private set

    @Volatile
    var autoReloadSessionId: Long = 0L
        private set

    @Synchronized
    fun beginAutoReloadSession(): Long {
        autoReloadSessionId++
        return autoReloadSessionId
    }

    @Synchronized
    fun invalidateAutoReloadSession(): Long {
        autoReloadSessionId++
        return autoReloadSessionId
    }

    fun isAutoReloadSessionValid(token: Long?): Boolean =
        token != null && token == autoReloadSessionId

    @Synchronized
    fun setUserPaused(paused: Boolean) {
        isUserPaused = paused
        if (paused) {
            autoReloadSessionId++
        } else {
            isPlaybackStoppedByHost = false
            isPausedByLifecycleStop = false
        }
    }

    @Synchronized
    fun onExplicitPlaybackStarted() {
        isUserPaused = false
        isPlaybackStoppedByHost = false
        isPausedByLifecycleStop = false
    }

    @Synchronized
    fun onActivityStopped(
        keepPlayingInBackground: Boolean,
        isFinishingOrPipClosed: Boolean
    ) {
        if (keepPlayingInBackground && !isUserPaused && !isFinishingOrPipClosed) {
            isPlaybackStoppedByHost = false
            isPausedByLifecycleStop = false
        } else {
            isPlaybackStoppedByHost = true
            isPausedByLifecycleStop = !isFinishingOrPipClosed && !isUserPaused
            autoReloadSessionId++
        }
    }

    @Synchronized
    fun onActivityResumed() {
        isPlaybackStoppedByHost = false
    }

    @Synchronized
    fun consumeLifecycleStopResume() {
        isPausedByLifecycleStop = false
    }

    fun shouldAutoResumeOnResume(
        isPlayerVisible: Boolean,
        hasStreamUrl: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean
    ): Boolean = PlaybackAutoReloadPolicy.shouldAutoResumeOnActivityResume(
        isPlayerVisible = isPlayerVisible,
        hasStreamUrl = hasStreamUrl,
        isPausedBySleepTimer = isPausedBySleepTimer,
        isClosingAppForSleepTimer = isClosingAppForSleepTimer,
        isUserPaused = isUserPaused,
        isPausedByLifecycleStop = isPausedByLifecycleStop
    )

    fun canStartPlaybackNow(
        isFinishingOrDestroyed: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean,
        isActivityStarted: Boolean,
        isInPipMode: Boolean,
        isBackgroundAudioPermitted: Boolean
    ): Boolean = PlaybackAutoReloadPolicy.canStartPlaybackNow(
        isFinishingOrDestroyed = isFinishingOrDestroyed,
        isPausedBySleepTimer = isPausedBySleepTimer,
        isClosingAppForSleepTimer = isClosingAppForSleepTimer,
        isPlaybackStoppedByHost = isPlaybackStoppedByHost,
        isUserPaused = isUserPaused,
        isActivityStarted = isActivityStarted,
        isInPipMode = isInPipMode,
        isBackgroundAudioPermitted = isBackgroundAudioPermitted
    )

    fun canApplyAsyncReload(
        token: Long?,
        isFinishingOrDestroyed: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean,
        isActivityStarted: Boolean,
        isInPipMode: Boolean,
        isBackgroundAudioPermitted: Boolean
    ): Boolean = PlaybackAutoReloadPolicy.canApplyAsyncReload(
        isAutoReloadSessionValid = isAutoReloadSessionValid(token),
        isFinishingOrDestroyed = isFinishingOrDestroyed,
        isPausedBySleepTimer = isPausedBySleepTimer,
        isClosingAppForSleepTimer = isClosingAppForSleepTimer,
        isPlaybackStoppedByHost = isPlaybackStoppedByHost,
        isUserPaused = isUserPaused,
        isActivityStarted = isActivityStarted,
        isInPipMode = isInPipMode,
        isBackgroundAudioPermitted = isBackgroundAudioPermitted
    )
}

class PlayerManager(
    private val activity: MobilePlayerActivity,
    private val binding: ActivityMobilePlayerBinding,
    private val prefs: AppPreferences,
    private val repository: ChannelRepository,
    private val lifecycleScope: LifecycleCoroutineScope
) {
    private val TAG = "PlayerManager"
    private val mainHandler = Handler(Looper.getMainLooper())

    var ivsPlayer: Player? = null
    var manualMaxQuality: Quality? = null
    var userSelectedQualityLimit: Quality? = null
    var forcedQualityLimit: String? = null
    var externalListener: Player.Listener? = null
    // Audio Processing - Only EQ works with IVS Player
    private var audioProcessor: DynamicsProcessing? = null
    private var activeSessionId = 0
    
    // Track loading operations so they can be cancelled
    private var loadStreamJob: Job? = null
    private var isLoadStreamJobAutoReload: Boolean = false

    // True from resetPlayer() until PLAYING. Re-attaching the listener replays a stale IDLE from
    // the pause() just before it — this guard stops that from clearing the loading cover early.
    private var isLoadingNewChannel = false

    // Auto-reload & screen-off-on-stall settings (wired from AppPreferences in MobilePlayerActivity).
    var autoReloadOnStallEnabled: Boolean = false
    var stallTimeoutSeconds: Int = PlayerStallPolicy.DEFAULT_STALL_TIMEOUT_SEC
    var screenOffWhenStalledEnabled: Boolean = true
    var onAutoReloadRequested: ((reloadToken: Long) -> Unit)? = null

    private var bufferingStartedElapsedMs: Long? = null
    private var consecutiveAutoReloads: Int = 0
    private var lastAutoReloadElapsedMs: Long? = null
    // Monotonic playback session generation incremented on every player reset / content switch.
    var playbackSessionId: Long = 0L
        private set
    private val initialLiveLoad = InitialPlaybackLoadTracker<String>()
    private var stallReloadRunnable: Runnable? = null
    private var screenOffStallRunnable: Runnable? = null
    private var stablePlaybackResetRunnable: Runnable? = null

    private var bufferingSpinnerAnimator: ObjectAnimator? = null

    fun advancePlaybackSession(): Long {
        activity.cancelPendingPlaybackRecovery()
        initialLiveLoad.clear()
        playbackSessionId++
        return playbackSessionId
    }

    /** Consume a deferred first load once, only for the stream the user still has open. */
    fun resumeDeferredLiveLoad(): Boolean {
        val pending = initialLiveLoad.consumeForResume(
            currentMode = activity.vodManager.currentPlaybackMode,
            currentSourceId = activity.currentChannel?.slug,
            currentPlaybackSessionId = playbackSessionId,
            canStartPlaybackNow = ivsPlayer != null && canStartPlaybackNow()
        ) ?: return false
        applyLiveUrl(pending.payload)
        return true
    }

    private fun applyLiveUrl(url: String) {
        val player = ivsPlayer ?: return
        try {
            activity.currentStreamUrl = url
            player.load(url.toUri())
            if (canStartPlaybackNow()) player.play()
        } catch (e: Exception) {
            activity.currentStreamUrl = null
            Log.e(TAG, "Failed to load live stream", e)
            activity.showError(activity.getString(R.string.error_occurred))
        }
    }

    fun beginAutoReloadSession(): Long =
        activity.playbackControlState.beginAutoReloadSession()

    fun isAutoReloadSessionValid(token: Long?): Boolean =
        activity.playbackControlState.isAutoReloadSessionValid(token)

    fun setUserPaused(paused: Boolean) {
        activity.setUserPaused(paused)
    }

    fun canStartPlaybackNow(): Boolean = activity.playbackControlState.canStartPlaybackNow(
        isFinishingOrDestroyed = activity.isFinishing || activity.isDestroyed,
        isPausedBySleepTimer = activity.sleepTimerManager.isPausedBySleepTimer,
        isClosingAppForSleepTimer = activity.sleepTimerManager.isClosingAppForSleepTimer,
        isActivityStarted = activity.isActivityStartedForPlayback(),
        isInPipMode = activity.isCurrentlyInPipMode(),
        isBackgroundAudioPermitted = activity.isBackgroundAudioPermittedNow()
    )

    fun canApplyAsyncReload(token: Long?): Boolean = activity.playbackControlState.canApplyAsyncReload(
        token = token,
        isFinishingOrDestroyed = activity.isFinishing || activity.isDestroyed,
        isPausedBySleepTimer = activity.sleepTimerManager.isPausedBySleepTimer,
        isClosingAppForSleepTimer = activity.sleepTimerManager.isClosingAppForSleepTimer,
        isActivityStarted = activity.isActivityStartedForPlayback(),
        isInPipMode = activity.isCurrentlyInPipMode(),
        isBackgroundAudioPermitted = activity.isBackgroundAudioPermittedNow()
    )

    fun onStallSettingsChanged() {
        if (ivsPlayer?.state == Player.State.BUFFERING) {
            scheduleStallWatchdog()
        } else {
            cancelStallWatchdogRunnablesOnly()
        }
    }

    fun resetStallState() {
        cancelStablePlaybackReset()
        cancelStallWatchdog()
        resetAutoReloadBackoff()
        activity.playbackControlState.invalidateAutoReloadSession()
    }

    fun cancelPendingAutoReloads() {
        cancelStallWatchdogs(invalidateAutoReload = true)
    }

    fun cancelStallWatchdogs(invalidateAutoReload: Boolean = true) {
        cancelStablePlaybackReset()
        cancelStallWatchdog()
        if (invalidateAutoReload) {
            activity.playbackControlState.invalidateAutoReloadSession()
            activity.cancelPendingPlaybackRecovery()
            if (isLoadStreamJobAutoReload) {
                loadStreamJob?.cancel()
                loadStreamJob = null
                isLoadStreamJobAutoReload = false
            }
            activity.cancelAutoReloadVodLoadIfInitialized()
        }
    }

    private fun resetAutoReloadBackoff() {
        consecutiveAutoReloads = 0
        lastAutoReloadElapsedMs = null
    }

    private fun cancelStallWatchdogRunnablesOnly() {
        stallReloadRunnable?.let { mainHandler.removeCallbacks(it) }
        stallReloadRunnable = null
        screenOffStallRunnable?.let { mainHandler.removeCallbacks(it) }
        screenOffStallRunnable = null
    }

    private fun cancelStallWatchdog() {
        cancelStallWatchdogRunnablesOnly()
        bufferingStartedElapsedMs = null
    }

    private fun cancelStablePlaybackReset() {
        stablePlaybackResetRunnable?.let { mainHandler.removeCallbacks(it) }
        stablePlaybackResetRunnable = null
    }

    private fun scheduleStablePlaybackReset() {
        cancelStablePlaybackReset()
        if (consecutiveAutoReloads == 0 && lastAutoReloadElapsedMs == null) return
        val playingSinceMs = SystemClock.elapsedRealtime()
        val runnable = Runnable {
            stablePlaybackResetRunnable = null
            if (activity.isFinishing || activity.isDestroyed) return@Runnable
            val policyState = toPolicyState(ivsPlayer?.state) ?: return@Runnable
            val playingDurationMs = (SystemClock.elapsedRealtime() - playingSinceMs).coerceAtLeast(0L)
            if (PlayerStallPolicy.shouldResetReloadBackoff(policyState, playingDurationMs)) {
                resetAutoReloadBackoff()
            }
        }
        stablePlaybackResetRunnable = runnable
        mainHandler.postDelayed(runnable, PlayerStallPolicy.STABLE_PLAYBACK_RESET_MS)
    }

    private fun scheduleStallWatchdog() {
        cancelStallWatchdogRunnablesOnly()
        val now = SystemClock.elapsedRealtime()
        val started = bufferingStartedElapsedMs ?: now.also { bufferingStartedElapsedMs = it }
        val stalledMs = (now - started).coerceAtLeast(0L)

        PlayerStallPolicy.remainingMsUntilScreenOff(
            state = PlayerStallPolicy.PlaybackState.BUFFERING,
            stalledDurationMs = stalledMs,
            screenOffWhenStalledEnabled = screenOffWhenStalledEnabled
        )?.let { remainingMs ->
            val runnable = Runnable {
                screenOffStallRunnable = null
                if (activity.isFinishing || activity.isDestroyed) return@Runnable
                val currentStarted = bufferingStartedElapsedMs ?: return@Runnable
                val elapsed = (SystemClock.elapsedRealtime() - currentStarted).coerceAtLeast(0L)
                val policyState = toPolicyState(ivsPlayer?.state) ?: return@Runnable
                if (PlayerStallPolicy.shouldClearKeepScreenOn(policyState, elapsed, screenOffWhenStalledEnabled)) {
                    Log.d(TAG, "Clearing FLAG_KEEP_SCREEN_ON after stall (${elapsed}ms, state=$policyState)")
                    activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            screenOffStallRunnable = runnable
            mainHandler.postDelayed(runnable, remainingMs)
        }

        val decision = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = autoReloadOnStallEnabled,
            state = PlayerStallPolicy.PlaybackState.BUFFERING,
            stallTimeoutSec = stallTimeoutSeconds,
            consecutiveReloads = consecutiveAutoReloads,
            lastReloadElapsedMs = lastAutoReloadElapsedMs,
            nowElapsedMs = now,
            isPausedBySleepTimer = activity.sleepTimerManager.isPausedBySleepTimer,
            isErrorStateActive = activity.isErrorStateActive
        )
        if (decision.shouldReload) {
            val backoffMs = PlayerStallPolicy.computeReloadDelayMs(stallTimeoutSeconds, consecutiveAutoReloads)
            val remainingCooldownMs = PlayerStallPolicy.computeRemainingCooldownMs(lastAutoReloadElapsedMs, now)
            val effectiveDelayMs = if (backoffMs != null) {
                maxOf((backoffMs - stalledMs).coerceAtLeast(0L), remainingCooldownMs)
            } else {
                return
            }
            val runnable = Runnable {
                stallReloadRunnable = null
                if (activity.isFinishing || activity.isDestroyed) return@Runnable
                if (!canStartPlaybackNow()) return@Runnable
                val callback = onAutoReloadRequested ?: return@Runnable
                val currentStarted = bufferingStartedElapsedMs ?: return@Runnable
                val fireNow = SystemClock.elapsedRealtime()
                val elapsed = (fireNow - currentStarted).coerceAtLeast(0L)
                val policyState = toPolicyState(ivsPlayer?.state) ?: return@Runnable
                if (PlayerStallPolicy.shouldTriggerAutoReloadNow(
                        autoReloadEnabled = autoReloadOnStallEnabled,
                        state = policyState,
                        stalledDurationMs = elapsed,
                        stallTimeoutSec = stallTimeoutSeconds,
                        consecutiveReloads = consecutiveAutoReloads,
                        lastReloadElapsedMs = lastAutoReloadElapsedMs,
                        nowElapsedMs = fireNow,
                        isPausedBySleepTimer = activity.sleepTimerManager.isPausedBySleepTimer,
                        isErrorStateActive = activity.isErrorStateActive
                    )
                ) {
                    consecutiveAutoReloads++
                    lastAutoReloadElapsedMs = fireNow
                    val reloadToken = beginAutoReloadSession()
                    Log.w(TAG, "Auto-reloading stalled stream (attempt=$consecutiveAutoReloads, stalled=${elapsed}ms)")
                    callback.invoke(reloadToken)
                }
            }
            stallReloadRunnable = runnable
            mainHandler.postDelayed(runnable, effectiveDelayMs)
        }
    }

    private fun toPolicyState(state: Player.State?): PlayerStallPolicy.PlaybackState? = when (state) {
        Player.State.IDLE -> PlayerStallPolicy.PlaybackState.IDLE
        Player.State.READY -> PlayerStallPolicy.PlaybackState.READY
        Player.State.BUFFERING -> PlayerStallPolicy.PlaybackState.BUFFERING
        Player.State.PLAYING -> PlayerStallPolicy.PlaybackState.PLAYING
        Player.State.ENDED -> PlayerStallPolicy.PlaybackState.ENDED
        null -> null
    }

    fun startBufferingSpinner() {
        if (bufferingSpinnerAnimator != null) return
        binding.bufferingLogo.visibility = View.VISIBLE
        // Force white regardless of theme/inflater tint quirks — the drawable's own fill is brand green.
        androidx.core.widget.ImageViewCompat.setImageTintList(
            binding.bufferingLogo, android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
        )
        bufferingSpinnerAnimator = ObjectAnimator.ofPropertyValuesHolder(
            binding.bufferingLogo,
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.15f),
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.15f)
        ).apply {
            duration = 900L
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            start()
        }
    }

    fun stopBufferingSpinner() {
        bufferingSpinnerAnimator?.cancel()
        bufferingSpinnerAnimator = null
        binding.bufferingLogo.visibility = View.GONE
        binding.bufferingLogo.scaleX = 1f
        binding.bufferingLogo.scaleY = 1f
    }

    private val audioProcessingListener = object : Player.Listener() {
        override fun onStateChanged(state: Player.State) {
            if (state == Player.State.PLAYING) {
                mainHandler.postDelayed({ updateAudioProcessing() }, 500)

                // Start progress updater to refresh UI (seekbar, timers)
                activity.playbackControlManager.startProgressUpdater()
            }
        }
        override fun onCue(cue: com.amazonaws.ivs.player.Cue) {}
        override fun onDurationChanged(duration: Long) {}
        override fun onError(exception: com.amazonaws.ivs.player.PlayerException) {}
        override fun onMetadata(type: String, data: ByteBuffer) {}
        override fun onQualityChanged(quality: Quality) {}
        override fun onRebuffering() {}
        override fun onSeekCompleted(position: Long) {}
        override fun onVideoSizeChanged(width: Int, height: Int) {}
    }

    private val playerListener = object : Player.Listener() {
        override fun onStateChanged(state: Player.State) {
            activity.runOnUiThread {
                when (state) {
                    Player.State.PLAYING -> {
                        isLoadingNewChannel = false
                        cancelStallWatchdog()
                        scheduleStablePlaybackReset()
                        activity.hideLoading()
                        stopBufferingSpinner()
                        activity.isErrorStateActive = false
                        // Audio-only keeps the player view hidden behind the placeholder — don't
                        // let a PLAYING transition (rebuffer recovery, resume, etc.) undo that.
                        if (!isAudioOnlyActive) binding.playerView.visibility = View.VISIBLE
                        activity.applyEffectiveVideoResizeModeIfReady()
                        binding.offlineBanner.visibility = View.GONE
                        binding.errorOverlay.visibility = View.GONE
                        binding.errorDetailsButton.visibility = View.GONE
                        binding.playPauseButton.setImageResource(R.drawable.ic_pause)

                        // Keep screen on while playing
                        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

                        // Apply display refresh rate policy (keeps max Hz in normal mode so chat
                        // stays 120Hz; only caps to stream fps in Low Battery Mode).
                        applyPlaybackRefreshForCurrentState()

                        // Check mobile data quality limit
                        checkAndApplyQualityLimit()
                        // Now that the manifest is loaded and qualities are known, make sure
                        // audio-only is actually pinned to a real (or synthetic) target — the
                        // best-effort pin issued in resetPlayer() may have referenced a quality
                        // name that doesn't exist on this channel's manifest.
                        reapplyAudioOnlyIfNeeded()
                        applyStartupQualityIfNeeded()

                        // Update background audio & MediaSession
                        activity.playbackNotificationManager.setBackgroundAudioEnabled(true)
                        activity.updateMediaSessionState()

                        // Apply audio processing (EQ and/or noise reduction)
                        if (!CustomEqDialogManager(activity, prefs).allEqSettingsFlat() || prefs.noiseReductionLevel > 0) {
                            updateAudioProcessing()
                        }

                        // Apply scoped pending DVR / live-edge seek (only when mode, URL, and session match)
                        activity.liveDvrManager.onPlayerPlaying()
                    }
                    Player.State.READY -> {
                        cancelStablePlaybackReset()
                        cancelStallWatchdog()
                    }
                    Player.State.BUFFERING -> {
                        cancelStablePlaybackReset()
                        hideInternalSpinners(binding.playerView)
                        binding.playerView.visibility = View.VISIBLE
                        binding.loadingIndicator.visibility = View.GONE
                        // loadingOverlay is owned by showLoading()/hideLoading() only — clearing it
                        // here exposed the previous channel's last frame during a fresh switch.
                        startBufferingSpinner()
                        scheduleStallWatchdog()
                    }
                    Player.State.IDLE -> {
                        cancelStablePlaybackReset()
                        cancelStallWatchdog()
                        // Ignore a stale IDLE replayed by re-attaching the listener in resetPlayer().
                        if (!isLoadingNewChannel) {
                            activity.hideLoading()
                            stopBufferingSpinner()
                        }
                        binding.playPauseButton.setImageResource(R.drawable.ic_play_arrow)
                        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        // Release any Low Battery Mode playback cap so UI/chat stays at max Hz.
                        activity.applyPreferredDisplayRefreshRate(overrideVideoPlaying = false)
                    }
                    Player.State.ENDED -> {
                        cancelStablePlaybackReset()
                        cancelStallWatchdog()
                        activity.hideLoading()
                        stopBufferingSpinner()
                        binding.playPauseButton.setImageResource(R.drawable.ic_play_arrow)
                        if (PlayerStallPolicy.shouldClearKeepScreenOn(PlayerStallPolicy.PlaybackState.ENDED, 0L)) {
                            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                        activity.applyPreferredDisplayRefreshRate(overrideVideoPlaying = false)
                    }
                    else -> {}
                }
                
                // Update PIP params so setAutoEnterEnabled reflects current state
                activity.updatePiPUi()
            }
        }

        override fun onError(exception: com.amazonaws.ivs.player.PlayerException) {
            activity.runOnUiThread {
                isLoadingNewChannel = false
                cancelStablePlaybackReset()
                cancelStallWatchdog()
                Log.e(TAG, "Player Error: ${exception.message} (${exception.code})")

                // Log analytics event (anonymous - just error type/code)
                activity.analytics.logError("player_error_${exception.code}")

                if (exception.code == 404 || exception.message?.contains("Failed to load playlist", ignoreCase = true) == true) {
                    val channel = activity.currentChannel
                    showOfflineState(channel?.offlineBannerUrl, null, channel?.getEffectiveOfflineBannerUrl())
                } else {
                    val fullMessage = activity.getString(R.string.error_format, exception.message)
                    binding.errorOverlay.visibility = View.VISIBLE
                    binding.errorText.text = fullMessage
                    binding.retryButton.visibility = View.VISIBLE
                    binding.loadingIndicator.visibility = View.GONE
                    binding.playerView.visibility = View.INVISIBLE
                    activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity.updatePiPUi()

                    // errorText is capped at 2 lines — offer the full message via a dialog instead.
                    binding.errorDetailsButton.visibility = View.VISIBLE
                    binding.errorDetailsButton.setOnClickListener {
                        androidx.appcompat.app.AlertDialog.Builder(activity)
                            .setTitle(R.string.error_view_details)
                            .setMessage(fullMessage)
                            .setPositiveButton(android.R.string.ok, null)
                            .show()
                    }
                }
            }
        }

        override fun onQualityChanged(quality: Quality) {
            activity.runOnUiThread {
                // Re-evaluate the refresh policy for the new stream frame rate. Respects
                // mini-player mode, so a quality change while minimised stays at the panel's
                // full refresh rate instead of dropping back to the 60/30 Hz cap.
                if (ivsPlayer?.state == Player.State.PLAYING || ivsPlayer?.state == Player.State.BUFFERING) {
                    applyPlaybackRefreshForCurrentState()
                }
                activity.applyEffectiveVideoResizeModeIfReady()
                activity.updatePiPUi()
            }
        }
        override fun onCue(cue: com.amazonaws.ivs.player.Cue) {}
        override fun onDurationChanged(duration: Long) {
            if (duration > 0L) {
                activity.runOnUiThread {
                    if (ivsPlayer?.state == Player.State.PLAYING) {
                        activity.liveDvrManager.onDurationKnown(duration)
                    }
                }
            }
        }
        override fun onMetadata(type: String, data: ByteBuffer) {}
        override fun onRebuffering() {}
        override fun onSeekCompleted(position: Long) {}
        override fun onVideoSizeChanged(width: Int, height: Int) {
            if (width <= 0 || height <= 0) return
            activity.runOnUiThread {
                activity.pipManager.updateVideoDimensions(width, height)
                activity.fullscreenToggleManager.updateVideoSize(width, height)
                
                // Auto-enter Theatre Mode for Portrait (Only once per session, when enabled)
                if (activity.prefs.theatreModeEnabled && !activity.fullscreenToggleManager.hasAutoEnteredTheatreMode) {
                    val isPortrait = height > width
                    if (isPortrait && !activity.isFullscreen && !activity.fullscreenToggleManager.isTheatreMode) {
                         activity.fullscreenToggleManager.hasAutoEnteredTheatreMode = true
                         activity.fullscreenToggleManager.enterTheatreMode()
                    }
                }
                activity.applyEffectiveVideoResizeModeIfReady()
                activity.updatePiPUi()
            }
        }
    }

    fun setupPlayer() {
        binding.playerView.controlsEnabled = false
        resetPlayer()
    }

    /**
     * Release any Low Battery Mode playback refresh cap — e.g. in mini-player mode or when
     * leaving playback, so UI and chat run at the panel's highest refresh rate.
     */
    fun releasePlaybackRefreshCap() {
        activity.applyPreferredDisplayRefreshRate(overrideVideoPlaying = false)
    }

    /** Re-apply [DisplayRefreshRatePolicy] for the current playback & battery state. */
    fun reapplyPlaybackRefreshCap() {
        activity.applyPreferredDisplayRefreshRate()
    }

    /**
     * Applies [DisplayRefreshRatePolicy] for the current playback state:
     * keeps the panel's highest refresh rate matching current resolution during normal usage
     * (so live chat stays 120Hz even while video plays on OxygenOS/ColorOS/OneUI), and only
     * caps to the stream's frame rate when Low Battery Mode is enabled.
     * Skipped completely while in PiP or on TV devices.
     */
    private fun applyPlaybackRefreshForCurrentState() {
        activity.applyPreferredDisplayRefreshRate()
    }

    fun resetPlayer(isAutoReload: Boolean = false) {
        try {
            cancelStablePlaybackReset()
            cancelStallWatchdog()
            advancePlaybackSession()
            activity.liveDvrManager.clearDvrState()
            activity.playbackStatusManager.resetMetadataTimeSource()
            val preserveBackgroundAudio = isAutoReload &&
                !activity.isActivityStartedForPlayback() &&
                activity.isBackgroundAudioPermittedNow()
            if (!isAutoReload) {
                activity.playbackControlState.invalidateAutoReloadSession()
                resetAutoReloadBackoff()
                hasManualSessionQualitySelection = false
            }
            forcedQualityLimit = null
            manualMaxQuality = null
            activeStartupQualityHeight = null
            hasAppliedStartupQuality = false
            isLoadingNewChannel = true
            // Not stopping the buffering spinner here — showLoading() already started it.

            // Release any Low Battery Mode refresh-rate cap before tearing down.
            activity.applyPreferredDisplayRefreshRate(overrideVideoPlaying = false)

            ivsPlayer?.removeListener(playerListener)
            externalListener?.let { ivsPlayer?.removeListener(it) }
            ivsPlayer?.removeListener(audioProcessingListener)
            ivsPlayer?.pause()
            AudioNrTap.drainReleasedRenderers()

            // Safe access - may not be initialized during onCreate
            if (!preserveBackgroundAudio) {
                activity.isBackgroundAudioEnabled = false
                androidx.core.app.NotificationManagerCompat.from(activity).cancel(101)
            }

            // Detach + re-add PlayerView on every reset — the old decoder keeps compositing to its
            // Surface until something actually tears it down, which View.GONE alone doesn't do.
            activity.videoZoomController.resetZoom(animate = false)
            (binding.playerView.parent as? ViewGroup)?.removeView(binding.playerView)
            binding.videoContainer.addView(binding.playerView, 0)
            binding.playerView.visibility = View.INVISIBLE
            binding.errorOverlay.visibility = View.GONE
            binding.errorDetailsButton.visibility = View.GONE
            binding.offlineBanner.visibility = View.GONE
            binding.retryButton.visibility = View.GONE
            activity.isErrorStateActive = false

            ivsPlayer = binding.playerView.player
            binding.playerView.controlsEnabled = false
            activity.applyEffectiveVideoResizeModeIfReady()

            // Audio-only has no video track, so it can't be reached by capping the ABR ladder —
            // it must always be a hard pin, even while Dynamic Quality is on. This is a
            // best-effort pin by quality *name* — the new channel's manifest isn't loaded yet,
            // so it may not resolve to anything meaningful; reapplyAudioOnlyIfNeeded() corrects
            // it once qualities are actually known (see onStateChanged: PLAYING).
            val userLimit = userSelectedQualityLimit
            val isAutoDesired = when {
                isAudioOnlyActive -> false
                userLimit == null -> true
                else -> prefs.dynamicQualityEnabled
            }
            ivsPlayer?.isAutoQualityMode = isAutoDesired

            userLimit?.let { if (!isAutoDesired) ivsPlayer?.quality = it }
            updateAudioOnlyVisual(isAudioOnlyActive)

            // Default buffer strategy: Low Latency for Live, High Buffer for VOD/Clip/DVR
            val isLiveMode = isTrueLivePlayback()
            ivsPlayer?.setRebufferToLive(isLiveMode)
            // IVS low-latency mode tightens the buffer and lets the decode pipeline run
            // closer to wall-clock for live streams. Respect the Normal Latency toggle
            // when users prefer a larger, more stable buffer on weak connections.
            if (isLiveMode) ivsPlayer?.setLiveLowLatencyEnabled(!prefs.normalLatencyEnabled)
            ivsPlayer?.setLooping(false)
            
            if (!isLiveMode) {
                // Increase buffer size indirectly by disabling jump-to-live logic
                Log.d(TAG, "High buffer mode enabled (VOD/DVR/Clip)")
            }
            ivsPlayer?.playbackRate = 1.0f
            ivsPlayer?.addListener(playerListener)
            externalListener?.let { ivsPlayer?.addListener(it) }
            ivsPlayer?.addListener(audioProcessingListener)

            checkAndApplyQualityLimit()
            hideInternalSpinners(binding.playerView)
        } catch (e: Exception) {
            Log.e(TAG, "Error resetting player", e)
        }
    }

    private var hasAppliedStartupQuality = false
    private var activeStartupQualityHeight: Int? = null
    var hasManualSessionQualitySelection = false

    fun clearStartupQualityLimit() {
        activeStartupQualityHeight = null
    }

    fun isTrueLivePlayback(): Boolean {
        val isLiveMode = activity.vodManager.currentPlaybackMode ==
            dev.xacnio.kciktv.mobile.ui.player.VodManager.PlaybackMode.LIVE
        val isDvrActive = activity.dvrPlaybackUrl != null &&
            activity.currentStreamUrl == activity.dvrPlaybackUrl
        return isLiveMode && !isDvrActive
    }

    fun applyNormalLatencySetting() {
        if (isTrueLivePlayback()) {
            ivsPlayer?.setLiveLowLatencyEnabled(!prefs.normalLatencyEnabled)
        }
    }

    fun applyStartupQualityIfNeeded(forceReapply: Boolean = false) {
        if (forceReapply) {
            hasAppliedStartupQuality = false
            hasManualSessionQualitySelection = false
            activeStartupQualityHeight = null
        }
        if (hasAppliedStartupQuality) return
        if (isAudioOnlyActive || forcedQualityLimit != null || hasManualSessionQualitySelection || userSelectedQualityLimit != null) {
            hasAppliedStartupQuality = true
            return
        }
        val availableQualities = ivsPlayer?.qualities
            ?.filter { NetworkQualityPolicy.effectiveResolution(it.width, it.height) > 0 }
            .orEmpty()
        if (availableQualities.isEmpty()) return

        hasAppliedStartupQuality = true

        val isCellular = isUsingMobileData()
        val targetHeight = NetworkQualityPolicy.resolveTargetHeight(
            isCellular = isCellular,
            wifiPref = prefs.defaultQualityWifi,
            cellularPref = prefs.defaultQualityCellular
        )
        if (targetHeight == null) {
            activeStartupQualityHeight = null
            if (forceReapply) {
                ivsPlayer?.isAutoQualityMode = true
                checkAndApplyQualityLimit()
            }
            return
        }

        val mobileLimitCap = if (isCellular) {
            TvPlaybackAbrPolicy.parseQualityLimitHeight(prefs.mobileQualityLimit)
        } else {
            null
        }
        val batterySaverCap = if (prefs.lowBatteryModeEnabled && prefs.batterySaverLimitQuality) 720 else null
        val systemCap = listOfNotNull(mobileLimitCap, batterySaverCap).minOrNull()
        val effectiveTarget = if (systemCap != null) minOf(targetHeight, systemCap) else targetHeight

        val picked = if (effectiveTarget == Int.MAX_VALUE) {
            availableQualities.maxWithOrNull(
                compareBy<Quality>(
                    { NetworkQualityPolicy.effectiveResolution(it.width, it.height) },
                    { it.bitrate }
                )
            )
        } else {
            availableQualities
                .filter { NetworkQualityPolicy.effectiveResolution(it.width, it.height) <= effectiveTarget }
                .maxWithOrNull(
                    compareBy<Quality>(
                        { NetworkQualityPolicy.effectiveResolution(it.width, it.height) },
                        { it.bitrate }
                    )
                )
                ?: availableQualities.minWithOrNull(
                    compareBy<Quality>(
                        { NetworkQualityPolicy.effectiveResolution(it.width, it.height) },
                        { it.bitrate }
                    )
                )
        } ?: return

        activeStartupQualityHeight = if (effectiveTarget == Int.MAX_VALUE) {
            null
        } else {
            NetworkQualityPolicy.effectiveResolution(picked.width, picked.height)
        }

        if (prefs.dynamicQualityEnabled) {
            manualMaxQuality = picked
            ivsPlayer?.isAutoQualityMode = true
            ivsPlayer?.setAutoMaxQuality(picked)
        } else {
            ivsPlayer?.isAutoQualityMode = false
            ivsPlayer?.quality = picked
        }
        Log.d(TAG, "Applied startup network quality: ${picked.name} (target=$effectiveTarget, cellular=$isCellular)")
    }

    fun checkAndApplyQualityLimit() {
         val forced = forcedQualityLimit
         val mobileLimitPref = prefs.mobileQualityLimit

         val systemLimitHeight = when {
             forced != null -> TvPlaybackAbrPolicy.parseQualityLimitHeight(forced)
             isUsingMobileData() -> TvPlaybackAbrPolicy.parseQualityLimitHeight(mobileLimitPref)
             else -> null
         }

         // Battery saver caps to 720p regardless of network — even on WiFi a 1080p60
         // stream pulls ~5-8 Mbps, while 720p halves that and drops decode CPU notably.
         val batterySaverCap = if (prefs.lowBatteryModeEnabled && prefs.batterySaverLimitQuality) 720 else null

         val userLimitHeight = userSelectedQualityLimit?.let {
             NetworkQualityPolicy.effectiveResolution(it.width, it.height).takeIf { res -> res > 0 }
         }
         val startupLimitHeight = if (!hasManualSessionQualitySelection && userLimitHeight == null) {
             activeStartupQualityHeight
         } else {
             null
         }
         val effectiveLimitHeight = listOfNotNull(
             systemLimitHeight,
             batterySaverCap,
             userLimitHeight,
             startupLimitHeight
         ).minOrNull()

         if (effectiveLimitHeight == null) {
             manualMaxQuality = null
             ivsPlayer?.setAutoMaxQuality(null)
             return
         }

         val availableQualities = ivsPlayer?.qualities ?: return
         val currentQuality = ivsPlayer?.quality
         val currentExceedsLimit = currentQuality != null &&
             NetworkQualityPolicy.exceedsLimit(currentQuality.width, currentQuality.height, effectiveLimitHeight)
         availableQualities
             .filter {
                 // Use shared short-side resolution helper to handle Portrait video (9:16) and
                 // exclude 0x0 audio-only renditions consistently with startup quality selection.
                 val res = NetworkQualityPolicy.effectiveResolution(it.width, it.height)
                 res > 0 && res <= effectiveLimitHeight
             }
             .maxByOrNull { NetworkQualityPolicy.effectiveResolution(it.width, it.height) }
             ?.let { targetQuality ->
                 if (targetQuality != manualMaxQuality || currentExceedsLimit) {
                      manualMaxQuality = targetQuality
                      ivsPlayer?.setAutoMaxQuality(targetQuality)
                      // Only switch mode if we are effectively exceeding the limit. Never while
                      // audio-only is active: auto mode can never reach a video-less rendition on
                      // its own, and the currently *playing* quality lags a just-issued pin by up
                      // to a segment, so checking it here would otherwise bounce a fresh pin
                      // straight back to auto before it has a chance to converge.
                      if (!isAudioOnlyActive && ivsPlayer?.isAutoQualityMode == false && currentExceedsLimit) {
                           ivsPlayer?.isAutoQualityMode = true
                      }
                 }
             }
    }

    /**
     * The audio-only rendition has no video track, so the surface either freezes on the last
     * decoded frame or shows nothing useful. Hide it behind a placeholder (channel avatar +
     * label) instead so it's clear audio-only is intentional rather than the stream being stuck.
     */
    private var audioOnlyShrunk = false
    var isAudioOnlyActive = false
        private set

    /**
     * Not every channel's manifest carries a genuine no-video "audio_only" rendition. When one
     * isn't present, fall back to a real quality instead. Measured across a sample channel's
     * ladder, audio bitrate scales down with video bitrate here (unlike Twitch, where audio stays
     * constant): 160p carried ~51 kbps AAC, 360p ~65 kbps, 480p ~163 kbps (matching the genuine
     * audio-only track). The lowest tier's audio is noticeably degraded, so use one tier up —
     * still a large bandwidth cut from full quality, but with clearly better audio than the floor.
     */
    fun resolveAudioOnlyQuality(): Quality? {
        val qualities = ivsPlayer?.qualities ?: return null
        qualities.firstOrNull { it.height <= 0 }?.let { return it }
        val realQualities = qualities.filter { it.height > 0 }.sortedBy { it.height }
        return realQualities.getOrNull(1) ?: realQualities.firstOrNull()
    }

    /**
     * Re-pins audio-only once the current channel's qualities are actually known. The pin issued
     * from resetPlayer() (before the manifest loads) is by quality *name*, carried over from
     * whatever channel was playing before — that name may not exist here, in which case IVS falls
     * back to some other quality on its own (observed: lowest real tier) rather than failing.
     * This corrects it to a quality we deliberately picked.
     */
    fun reapplyAudioOnlyIfNeeded() {
        if (!isAudioOnlyActive) return
        val resolved = resolveAudioOnlyQuality() ?: return
        if (ivsPlayer?.quality?.name != resolved.name) {
            ivsPlayer?.isAutoQualityMode = false
            ivsPlayer?.quality = resolved
            userSelectedQualityLimit = resolved
        }
    }

    fun updateAudioOnlyVisual(active: Boolean) {
        isAudioOnlyActive = active
        binding.playerView.visibility = if (active) View.INVISIBLE else View.VISIBLE
        binding.audioOnlyPlaceholder.visibility = if (active) View.VISIBLE else View.GONE
        activity.updatePiPUi()
        if (active) {
            Glide.with(activity)
                .load(activity.currentChannel?.getEffectiveProfilePicUrl())
                .circleCrop()
                .into(binding.audioOnlyAvatar)
        }

        // Shrink the player to a compact strip so chat gets the freed-up space — but only in the
        // default embedded layout. Fullscreen/theatre/mini-player/PiP each already own this
        // container's sizing, so leave those alone rather than fighting their own logic.
        val inDefaultLayout = !activity.fullscreenManager.isFullscreen &&
            !activity.fullscreenToggleManager.isTheatreMode &&
            !activity.miniPlayerManager.isMiniPlayerMode &&
            !activity.isInPictureInPictureMode
        val params = binding.videoContainer.layoutParams as? ConstraintLayout.LayoutParams
        if (active && inDefaultLayout) {
            if (params != null) {
                params.dimensionRatio = "16:5"
                binding.videoContainer.layoutParams = params
                audioOnlyShrunk = true
            }
        } else if (audioOnlyShrunk) {
            if (params != null) {
                params.dimensionRatio = "16:9"
                binding.videoContainer.layoutParams = params
            }
            audioOnlyShrunk = false
        }
    }

    fun updateAudioProcessing() {
        // PoC: when noise reduction is requested, install the ART hook that taps IVS's
        // decoded PCM at AudioTrackRenderer.render(). Idempotent; independent of API level.
        AudioNrTap.setPreset(prefs.noiseReductionLevel)
        if (prefs.noiseReductionLevel > 0) {
            AudioNrTap.install()
            ivsPlayer?.let { AudioNrTap.logFormat(it) }
        }

        // DynamicsProcessing is only available on Android 9 (API 28) and above
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return
        }

        val sessionId = ivsPlayer?.audioSessionId ?: 0
        if (sessionId == 0) {
            Log.w(TAG, "Cannot update audio processing: audioSessionId is 0")
            return
        }

        // Power optimization: if EQ is fully flat, release any existing processor and skip.
        // (Noise reduction runs via RNNoise on the decoded PCM, independent of DynamicsProcessing.)
        if (CustomEqDialogManager(activity, prefs).allEqSettingsFlat()) {
            if (audioProcessor != null) {
                try {
                    audioProcessor?.enabled = false
                    audioProcessor?.release()
                } catch (e: Exception) {
                    Log.e(TAG, "Audio flat-release failed", e)
                }
                audioProcessor = null
                activeSessionId = 0
            }
            return
        }

        // Only release effects when Session ID changed (new player instance)
        val needsReinit = activeSessionId != sessionId

        if (needsReinit) {
            Log.d(TAG, "Releasing audio effects: needsReinit=$needsReinit")
            try {
                audioProcessor?.enabled = false
                audioProcessor?.release()
                audioProcessor = null
            } catch (e: Exception) {
                Log.e(TAG, "Audio Cleanup Failed", e)
            }
            activeSessionId = sessionId
        }
        
        try {
            // DynamicsProcessing (EQ) - The only effect that works with IVS Player
            if (audioProcessor == null) {
                // PreEq(5 bands)=Custom EQ, MBC(4 bands)=Noise Reduction expander, Limiter=safety
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    1, true, 5, true, 4, false, 0, true
                ).build()
                audioProcessor = DynamicsProcessing(10000, sessionId, config)
                audioProcessor?.enabled = true
                Log.d(TAG, "DynamicsProcessing created for session $sessionId")
            }
            
            // ALWAYS update EQ parameters - this runs every time regardless of other effects
            audioProcessor?.let { processor ->
                if (!processor.enabled) processor.enabled = true
                
                val limiter = DynamicsProcessing.Limiter(true, true, 0, 1f, 50f, 10f, -0.1f, 0f)
                processor.setLimiterAllChannelsTo(limiter)
                processor.setInputGainAllChannelsTo(prefs.eqPreAmpGain)
                
                val eq = DynamicsProcessing.Eq(true, true, 5)
                eq.getBand(0).apply { cutoffFrequency = 60f; gain = prefs.eqBassGain }
                eq.getBand(1).apply { cutoffFrequency = 230f; gain = prefs.eqLowMidGain }
                eq.getBand(2).apply { cutoffFrequency = 910f; gain = prefs.eqMidGain }
                eq.getBand(3).apply { cutoffFrequency = 4000f; gain = prefs.eqHighMidGain }
                eq.getBand(4).apply { cutoffFrequency = 14000f; gain = prefs.eqTrebleGain }
                processor.setPreEqAllChannelsTo(eq)

                // Noise Reduction / Speech Focus runs on the MBC stage (independent of EQ)
                applyNoiseReduction(processor)

                Log.d(TAG, "EQ updated: PreAmp=${prefs.eqPreAmpGain}, Bass=${prefs.eqBassGain}, LowMid=${prefs.eqLowMidGain}, Mid=${prefs.eqMidGain}, HighMid=${prefs.eqHighMidGain}, Treble=${prefs.eqTrebleGain}, NR=${prefs.noiseReductionLevel}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Audio Init Failed", e)
        }
    }

    /**
     * Configures the 4-band Multi-Band Compressor as a downward expander / noise-gate to
     * suppress steady background noise (rumble, hiss, ambient) and bring speech forward.
     * Bands: 0=0-150Hz (rumble), 1=150-1kHz (body), 2=1-4kHz (speech, least touched),
     * 3=4-20kHz (hiss). When level==0 all bands are neutral (transparent).
     *
     * MbcBand(enabled, cutoffFrequency, attackTime, releaseTime, ratio, threshold,
     *         kneeWidth, noiseGateThreshold, expanderRatio, preGain, postGain)
     */
    private fun applyNoiseReduction(processor: DynamicsProcessing) {
        // Noise reduction is now handled by RNNoise (AudioNrTap, on the decoded PCM),
        // which is far more effective than a multi-band expander. Keep the MBC stage
        // fully neutral so it never double-gates the already-denoised signal.
        val cutoffs = floatArrayOf(150f, 1000f, 4000f, 20000f)
        for (i in cutoffs.indices) {
            val band = DynamicsProcessing.MbcBand(
                true, cutoffs[i], 5f, 120f, 1f, 0f, 0f, -100f, 1f, 0f, 0f
            )
            processor.setMbcBandAllChannelsTo(i, band)
        }
    }

    private fun isUsingMobileData(): Boolean {
        return try {
            val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNetwork = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                isActiveNetworkMetered = cm.isActiveNetworkMetered,
                hasNotMeteredCapability = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            )
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Cancels any ongoing stream loading operations.
     * Call this before loading a new stream or when stopping the player.
     */
    fun ensurePlayerViewAttached() {
        if (binding.playerView.parent !== binding.videoContainer) {
            (binding.playerView.parent as? ViewGroup)?.removeView(binding.playerView)
            binding.videoContainer.addView(binding.playerView, 0)
        }
    }

    fun releaseAudioEffects() {
        cancelLoadingOperations()
        cancelStablePlaybackReset()
        cancelStallWatchdog()
        stopBufferingSpinner()
        mainHandler.removeCallbacksAndMessages(null)
        audioProcessor?.let { processor ->
            try {
                processor.enabled = false
                processor.release()
            } catch (e: Exception) {
                Log.e(TAG, "Error releasing DynamicsProcessing", e)
            }
        }
        audioProcessor = null
        activeSessionId = 0
    }

    fun cancelLoadingOperations(invalidateAutoReload: Boolean = true) {
        cancelStablePlaybackReset()
        cancelStallWatchdog()
        if (invalidateAutoReload) {
            activity.playbackControlState.invalidateAutoReloadSession()
        }
        advancePlaybackSession()
        activity.liveDvrManager.clearDvrState()
        loadStreamJob?.cancel()
        loadStreamJob = null
        isLoadStreamJobAutoReload = false
        activity.cancelPendingVodLoadIfInitialized()
    }
    
    fun loadStreamUrl(
        channel: ChannelItem,
        isAutoReload: Boolean = false,
        autoReloadToken: Long? = null
    ) {
        if (isAutoReload && autoReloadToken != null && !isAutoReloadSessionValid(autoReloadToken)) return
        // Cancel any previous loading operation
        cancelLoadingOperations(invalidateAutoReload = !isAutoReload)
        if (!isAutoReload) activity.currentStreamUrl = null
        
        activity.isErrorStateActive = false
        resetPlayer(isAutoReload = isAutoReload)
        val loadSessionId = playbackSessionId
        activity.vodManager.currentPlaybackMode = dev.xacnio.kciktv.mobile.ui.player.VodManager.PlaybackMode.LIVE
        activity.vodManager.stopDvrChatReplay(restoreLiveUi = !isAutoReload)
        activity.dvrPlaybackUrl = null
        activity.dvrVideoUuid = null
        
        isLoadStreamJobAutoReload = isAutoReload
        loadStreamJob = lifecycleScope.launch {
            if (!isAutoReload) {
                activity.currentBlerpUrl = null
                activity.currentBlerpOwnerId = null
                activity.currentBlerpPointsDisabled = false
                activity.currentBlerpStandardMs = null
                activity.updateBlerpManualRewardHint(false)
                activity.stopBlerpEarnTicker()
                activity.blerpCleanupHandler.removeCallbacks(activity.blerpCleanupRunnable)
                activity.cachedBlerpFragment?.let { if (it.isAdded) it.dismissAllowingStateLoss() }
                activity.cachedBlerpFragment = null
                activity.runOnUiThread {
                    binding.blerpButtonContainer.visibility = View.GONE
                    binding.blerpPointsBadge.visibility = View.GONE
                }

                // Fetch Blerp info using new GraphQL API. Runs in its own child coroutine so this
                // non-essential third-party lookup can't delay fetching the actual playback URL below.
                launch {
                    repository.getBlerpInfo(channel.slug, prefs.savedBlerpCookies).onSuccess { blerpInfo ->
                        if (blerpInfo != null) {
                            activity.currentBlerpUrl = blerpInfo.url
                            activity.currentBlerpOwnerId = blerpInfo.channelOwnerId
                            activity.currentBlerpPointsDisabled = blerpInfo.channelPointsDisabled
                            activity.currentBlerpStandardMs = blerpInfo.standardMs
                            activity.runOnUiThread { binding.blerpButtonContainer.visibility = if (prefs.blerpEnabled) View.VISIBLE else View.GONE }
                            activity.updateBlerpPointsBadge(blerpInfo.points)
                            activity.updateBlerpManualRewardHint(blerpInfo.showManualButton)

                            blerpInfo.channelOwnerId?.let { activity.startBlerpEarnTicker(it) }
                        }
                    }
                }
            }

            var apiPlaybackUrl: String? = null
            try {
                repository.getChannelDetails(channel.slug).onSuccess { details ->
                    if (!isActive || playbackSessionId != loadSessionId) return@launch
                    val isLive = details.livestream?.isLive == true
                    apiPlaybackUrl = details.playbackUrl
                    
                    if (isLive) {
                        val channelId = details.id
                        launch {
                            try {
                                val dvrUrl = repository.getLiveDvrPlaybackUrl(channel.slug, channelId)
                                    .getOrNull()
                                    ?.takeIf { it.isNotBlank() }
                                Log.d(TAG, "Rewind DVR URL resolved: ${dvrUrl != null} (lsId: ${details.livestream?.id}, channelId: $channelId)")
                                activity.runOnUiThread {
                                    if (activity.vodManager.currentPlaybackMode == dev.xacnio.kciktv.mobile.ui.player.VodManager.PlaybackMode.LIVE &&
                                        activity.currentChannel?.slug == channel.slug
                                    ) {
                                        activity.dvrPlaybackUrl = dvrUrl
                                        if (dvrUrl != null) {
                                            // Trigger immediate UI update to show seekbar
                                            activity.playbackControlManager.updateSeekBarProgress()
                                        }
                                    }
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.e(TAG, "Rewind check failed", e)
                            }
                        }
                    }
                    
                    activity.runOnUiThread {
                        activity.isSubscriptionEnabled = details.subscriptionEnabled == true
                        details.livestream?.startTime?.let { startTimeStr ->
                            try {
                                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                                sdf.parse(startTimeStr)?.time?.let { startTime ->
                                    activity.playbackStatusManager.streamCreatedAtMillis = startTime
                                    activity.playbackStatusManager.startUptimeUpdater()
                                    binding.streamTimeBadge.visibility = View.VISIBLE
                                    binding.uptimeDivider.visibility = View.VISIBLE
                                }
                            } catch (e: Exception) { Log.e(TAG, "Error parsing start time", e) }
                        }
                        
                        details.livestream?.id?.let { lsIdValue ->
                            if (activity.currentLivestreamId != lsIdValue) {
                                activity.currentLivestreamId = lsIdValue
                                activity.viewerCountHandler.removeCallbacks(activity.viewerCountRunnable)
                                activity.viewerCountHandler.post(activity.viewerCountRunnable)
                            }
                        }
                        
                        val tagsList = mutableListOf<String>()
                        details.livestream?.langIso?.let { lang ->
                            val loc = activity.getLocalizedLanguageName(lang)
                            if (loc.isNotEmpty()) tagsList.add(loc)
                        }
                        details.livestream?.tags?.take(4)?.let { tagsList.addAll(it) }
                        // Only start the marquee scroll if the overlay is actually on screen.
                        // TextView marquee posts Choreographer frames every ~50ms regardless of
                        // visibility, so leaving it on while the overlay is hidden burns CPU.
                        val overlayVisible = binding.videoOverlay.visibility == View.VISIBLE
                        if (tagsList.isNotEmpty()) {
                            binding.infoTagsText.text = tagsList.joinToString(" • ")
                            binding.infoTagsText.isSelected = overlayVisible
                        }

                        details.livestream?.sessionTitle?.let {
                            if (it.isNotEmpty()) {
                                binding.infoStreamTitle.text = it
                                binding.infoStreamTitle.isSelected = overlayVisible
                            }
                        }
                    }

                    if (!isLive) {
                        showOfflineState(details.offlineBannerImage?.url, details.offlineBannerImage?.src, channel.offlineBannerUrl, details.offlineBannerImage?.srcset)
                    }
                }
            } catch (e: Exception) { Log.e(TAG, "Error fetching details", e) }

            try {
                if (!isActive || playbackSessionId != loadSessionId) return@launch
                val url = apiPlaybackUrl ?: repository.getStreamUrl(channel.slug).getOrNull() ?: channel.getStreamUrl()
                if (!isActive || playbackSessionId != loadSessionId || activity.isFinishing || activity.isDestroyed) return@launch
                if (url == null) {
                    activity.runOnUiThread {
                        if (dev.xacnio.kciktv.shared.data.mock.MockConfig.enabled) {
                            showMockImageState(channel.thumbnailUrl ?: channel.offlineBannerUrl)
                        } else {
                            showOfflineState(channel.offlineBannerUrl, null, channel.getEffectiveOfflineBannerUrl())
                        }
                    }
                } else {
                    // This lifecycleScope runs on Main. Never save a cancelled retry as a first load.
                    val applyNow = if (isAutoReload) {
                        canApplyAsyncReload(autoReloadToken ?: activity.playbackControlState.autoReloadSessionId)
                    } else {
                        initialLiveLoad.onResolveCompleted(
                            mode = VodManager.PlaybackMode.LIVE,
                            sourceId = channel.slug,
                            playbackSessionId = loadSessionId,
                            currentMode = activity.vodManager.currentPlaybackMode,
                            currentSourceId = activity.currentChannel?.slug,
                            currentPlaybackSessionId = playbackSessionId,
                            canStartPlaybackNow = canStartPlaybackNow(),
                            payload = url
                        ) == InitialLoadDecision.APPLY_NOW
                    }
                    if (applyNow) applyLiveUrl(url)
                }
            } catch (e: Exception) { Log.e(TAG, "Error loading stream", e) }
        }
    }

    private fun showMockImageState(imageUrl: String?) {
        activity.hideLoading()
        val url = imageUrl ?: "https://picsum.photos/1280/720"
        binding.offlineBanner.visibility = View.VISIBLE
        Glide.with(activity).load(url).override(1080, 608).into(binding.offlineBanner)
        binding.playerView.visibility = View.GONE
        ivsPlayer?.pause()
    }

    fun showOfflineState(bannerUrl: String?, bannerSrc: String?, defaultBannerUrl: String?, bannerSrcset: String? = null) {
        activity.runOnUiThread {
            isLoadingNewChannel = false
            activity.hideLoading()
            activity.isErrorStateActive = true
            activity.playbackStatusManager.stopUptimeUpdater()
            activity.playbackStatusManager.streamCreatedAtMillis = null
            binding.streamTimeBadge.visibility = View.GONE
            binding.uptimeDivider.visibility = View.GONE
            binding.errorText.text = activity.getString(R.string.stream_offline)
            activity.showOverlay()
            
            var finalBanner = bannerUrl ?: bannerSrc
            if (!bannerSrcset.isNullOrEmpty()) {
                try {
                    val sources = bannerSrcset.split(",")
                    if (sources.isNotEmpty()) {
                        val lastSource = sources.last().trim()
                        val url = lastSource.split(" ").firstOrNull()
                        if (!url.isNullOrEmpty()) finalBanner = url
                    }
                } catch (e: Exception) { Log.e(TAG, "Error parsing srcset", e) }
            }
            
            val finalUrl = finalBanner ?: defaultBannerUrl ?: "https://kick.com/img/default-channel-banners/offline-banner.webp"
            binding.offlineBanner.visibility = View.VISIBLE
            Glide.with(activity).load(finalUrl).override(1080, 608).into(binding.offlineBanner)
            binding.playerView.visibility = View.GONE
            ivsPlayer?.pause()
            activity.updatePiPUi()
        }
    }

    fun cleanup() {
        activity.cancelPendingPlaybackRecovery()
        initialLiveLoad.clear()
        cancelStablePlaybackReset()
        cancelStallWatchdog()
        loadStreamJob?.cancel()
        loadStreamJob = null
        stopBufferingSpinner()
        mainHandler.removeCallbacksAndMessages(null)
        try {
            ivsPlayer?.removeListener(playerListener)
            externalListener?.let { ivsPlayer?.removeListener(it) }
            ivsPlayer?.removeListener(audioProcessingListener)
        } catch (_: Exception) {}
        releaseAudioEffects()
    }

    private fun hideInternalSpinners(view: View) {
        if (view is android.widget.ProgressBar) {
            view.visibility = View.GONE
        } else if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                hideInternalSpinners(view.getChildAt(i))
            }
        }
    }
}

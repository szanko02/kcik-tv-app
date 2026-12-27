/**
 * File: PlaybackStatusManager.kt
 *
 * Description: Manages the display of stream uptime and duration.
 * It calculates the stream's duration for Live and DVR modes, handles "Live Edge" logic,
 * and updates the stream time badge independently of the main UI loop.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.lifecycle.Lifecycle
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import java.util.Locale

internal object PlaybackStatusPolicy {
    const val LIVE_EDGE_TOLERANCE_MS = 10_000L
    const val RETURN_TO_LIVE_BUFFER_MS = 5_000L
    const val MIN_DVR_AUTO_RETURN_DURATION_MS = 30_000L
    const val LATENCY_UPDATE_INTERVAL_MS = 1_000L

    data class DisplayState(
        val isDvrActive: Boolean,
        val isBehindLive: Boolean,
        val showDvrControls: Boolean,
        val shouldReturnToLive: Boolean,
        val shouldUpdateLiveUptimeFromClock: Boolean,
        val shouldUpdateLiveUptimeFromMetadata: Boolean
    )

    data class LatencyUiState(
        val shouldPoll: Boolean,
        val shouldShow: Boolean,
        val formattedText: String?
    )

    fun formatLiveLatency(latencyMs: Long): String? {
        if (latencyMs < 0L) return null
        return String.format(Locale.US, "%.1fs", latencyMs / 1000.0)
    }

    fun computeLatencyState(
        latencyLabelEnabled: Boolean,
        isTrueLive: Boolean,
        isVodPlaying: Boolean,
        isMiniPlayer: Boolean,
        isInPip: Boolean,
        isTheatreMode: Boolean,
        isStreamActive: Boolean,
        isPlaybackPaused: Boolean,
        isHostActive: Boolean,
        liveLatencyMs: Long
    ): LatencyUiState {
        val canDisplayInMode = latencyLabelEnabled &&
            isTrueLive &&
            !isVodPlaying &&
            !isMiniPlayer &&
            !isInPip &&
            !isTheatreMode
        val shouldPoll = canDisplayInMode && isStreamActive && !isPlaybackPaused && isHostActive
        val formattedText = if (shouldPoll) formatLiveLatency(liveLatencyMs) else null
        return LatencyUiState(
            shouldPoll = shouldPoll,
            shouldShow = formattedText != null,
            formattedText = formattedText
        )
    }

    fun compute(
        isDvrActive: Boolean,
        isReturningToLive: Boolean,
        isUsingMetadataTime: Boolean,
        streamCreatedAtMillis: Long?,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
        isPlaybackPaused: Boolean = false
    ): DisplayState {
        val latencyMs = if (isDvrActive && streamCreatedAtMillis != null) {
            (nowMs - streamCreatedAtMillis) - positionMs
        } else {
            if (durationMs > 0L) durationMs - positionMs else 0L
        }
        val isBehindLive = isDvrActive && latencyMs > LIVE_EDGE_TOLERANCE_MS
        // A paused viewer can still choose the live edge manually.
        val showDvrControls = isBehindLive || (isDvrActive && isPlaybackPaused)
        val bufferLeftMs = if (durationMs > 0L) durationMs - positionMs else 0L
        val shouldReturnToLive = !showDvrControls &&
            isDvrActive &&
            !isReturningToLive &&
            bufferLeftMs < RETURN_TO_LIVE_BUFFER_MS &&
            durationMs > MIN_DVR_AUTO_RETURN_DURATION_MS
        return DisplayState(
            isDvrActive = isDvrActive,
            isBehindLive = isBehindLive,
            showDvrControls = showDvrControls,
            shouldReturnToLive = shouldReturnToLive,
            shouldUpdateLiveUptimeFromClock = !showDvrControls && !isUsingMetadataTime,
            shouldUpdateLiveUptimeFromMetadata = !showDvrControls
        )
    }

    /**
     * In VOD/Clip mode, "Return to Live" is ONLY allowed when watching the currently-live
     * broadcast's active VOD on a live channel. Past VODs, clips, and offline channels
     * must NEVER show the "Return to Live" button.
     */
    fun shouldShowReturnToLiveForVod(
        isVodMode: Boolean,
        videoIsLive: Boolean,
        channelIsLive: Boolean
    ): Boolean = isVodMode && videoIsLive && channelIsLive
}

class PlaybackStatusManager(private val activity: MobilePlayerActivity) {

    private val uptimeHandler = Handler(Looper.getMainLooper())
    var streamCreatedAtMillis: Long? = null

    // Track if we have stopped the handler explicitly due to metadata providing time
    var isUsingMetadataTime = false
        private set

    // Monotonic generation bumped on every source/stream switch to discard stale metadata callbacks.
    @Volatile
    private var metadataSourceGeneration: Long = 0L

    private var isLatencyTickerScheduled: Boolean = false

    fun currentSourceGeneration(): Long = metadataSourceGeneration

    fun resetMetadataTimeSource() {
        metadataSourceGeneration++
        isUsingMetadataTime = false
    }

    private val uptimeRunnable = object : Runnable {
        override fun run() {
            updateUptimeDisplay()
            uptimeHandler.postDelayed(this, 1000L)
        }
    }

    private val latencyTickerRunnable = object : Runnable {
        override fun run() {
            isLatencyTickerScheduled = false
            updateLatencyLabelUi()
        }
    }

    private fun scheduleLatencyTicker() {
        if (isLatencyTickerScheduled) return
        isLatencyTickerScheduled = true
        uptimeHandler.postDelayed(
            latencyTickerRunnable,
            PlaybackStatusPolicy.LATENCY_UPDATE_INTERVAL_MS
        )
    }

    private fun stopLatencyTicker() {
        isLatencyTickerScheduled = false
        uptimeHandler.removeCallbacks(latencyTickerRunnable)
    }

    fun startUptimeUpdater() {
        if (!isUsingMetadataTime) {
            uptimeHandler.removeCallbacks(uptimeRunnable)
            uptimeHandler.postDelayed(uptimeRunnable, 1000L)
        }
        updateLatencyLabelUi()
    }

    fun stopUptimeUpdater() {
        uptimeHandler.removeCallbacks(uptimeRunnable)
        stopLatencyTicker()
        if (activity.isPlayerBindingReady()) {
            val label = activity.binding.latencyLabel
            if (label.visibility != View.GONE) {
                label.visibility = View.GONE
            }
        }
    }

    fun onLatencyLabelSettingChanged(enabled: Boolean) {
        updateLatencyLabelUi()
        if (!enabled && isUsingMetadataTime) {
            val isDvrActive = activity.dvrPlaybackUrl != null && activity.currentStreamUrl == activity.dvrPlaybackUrl
            if (!isDvrActive) {
                uptimeHandler.removeCallbacks(uptimeRunnable)
            }
        }
    }
    
    fun onMetadataTimeReceived(streamTime: Double, sourceGeneration: Long? = null) {
        if (sourceGeneration != null && sourceGeneration != metadataSourceGeneration) return

        val player = activity.ivsPlayer
        val isDvrActive = activity.dvrPlaybackUrl != null && activity.currentStreamUrl == activity.dvrPlaybackUrl
        val displayState = PlaybackStatusPolicy.compute(
            isDvrActive = isDvrActive,
            isReturningToLive = activity.isReturningToLive,
            isUsingMetadataTime = true,
            streamCreatedAtMillis = streamCreatedAtMillis,
            nowMs = System.currentTimeMillis(),
            positionMs = player?.position ?: 0L,
            durationMs = player?.duration ?: 0L,
            isPlaybackPaused = activity.isUserPaused
        )

        // Mark metadata as the live-uptime text source without overriding DVR current/total badge.
        isUsingMetadataTime = true
        if (displayState.shouldUpdateLiveUptimeFromMetadata) {
            activity.binding.streamTimeBadge.text = activity.formatStreamTime(streamTime.toLong())
            activity.binding.streamTimeBadge.visibility = View.VISIBLE
            activity.binding.uptimeDivider.visibility = View.VISIBLE
        }

        // Stop the internal uptime handler when DVR is not active; live latency uses its own 1s ticker.
        if (!isDvrActive) {
            uptimeHandler.removeCallbacks(uptimeRunnable)
        }
        updateLatencyLabelUi()
    }

    fun updateLatencyLabelUi() {
        if (!activity.isPlayerBindingReady()) {
            stopLatencyTicker()
            return
        }
        val isTrueLive = try { activity.playerManager.isTrueLivePlayback() } catch (_: Exception) { false }
        val isInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            activity.isInPictureInPictureMode
        val isMiniPlayer = try { activity.miniPlayerManager.isMiniPlayerMode } catch (_: Exception) { false }
        val isTheatreMode = try { activity.fullscreenToggleManager.isTheatreMode } catch (_: Exception) { false }
        val isStreamActive = try { activity.isStreamActive } catch (_: Exception) { false }
        val isHostActive = !activity.isFinishing &&
            !activity.isDestroyed &&
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val latencyMs = try { activity.ivsPlayer?.liveLatency ?: -1L } catch (_: Exception) { -1L }

        val state = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = activity.prefs.latencyLabelEnabled,
            isTrueLive = isTrueLive,
            isVodPlaying = activity.isVodPlaying,
            isMiniPlayer = isMiniPlayer,
            isInPip = isInPip,
            isTheatreMode = isTheatreMode,
            isStreamActive = isStreamActive,
            isPlaybackPaused = activity.isUserPaused,
            isHostActive = isHostActive,
            liveLatencyMs = latencyMs
        )

        val label = activity.binding.latencyLabel
        if (state.shouldShow && state.formattedText != null) {
            if (label.text != state.formattedText) {
                label.text = state.formattedText
            }
            if (label.visibility != View.VISIBLE) {
                label.visibility = View.VISIBLE
            }
        } else if (label.visibility != View.GONE) {
            label.visibility = View.GONE
        }

        if (state.shouldPoll) {
            scheduleLatencyTicker()
        } else {
            stopLatencyTicker()
        }
    }

    fun updateUptimeDisplay() {
        updateLatencyLabelUi()
        if (activity.isReturningToLive || activity.isVodPlaying) return
        // Skip UI updates if in mini player mode (UI is not visible anyway)
        if (activity.miniPlayerManager.isMiniPlayerMode) return

        // DVR / VOD Mode Logic
        val player = activity.ivsPlayer
        val duration = player?.duration ?: 0L
        val position = player?.position ?: 0L
        val now = System.currentTimeMillis()

        // Check if we are actually using DVR URL on a live channel
        val isDvrActive = activity.dvrPlaybackUrl != null &&
            activity.currentStreamUrl == activity.dvrPlaybackUrl &&
            activity.currentChannel?.isLive != false
        val displayState = PlaybackStatusPolicy.compute(
            isDvrActive = isDvrActive,
            isReturningToLive = activity.isReturningToLive,
            isUsingMetadataTime = isUsingMetadataTime,
            streamCreatedAtMillis = streamCreatedAtMillis,
            nowMs = now,
            positionMs = position,
            durationMs = duration,
            isPlaybackPaused = activity.isUserPaused
        )

        if (displayState.showDvrControls) {
            // DVR Mode
            val streamStart = streamCreatedAtMillis
            if (streamStart != null) {
                // Calculate based on stream start time for accurate "Total"
                val totalSeconds = (now - streamStart) / 1000

                // Use direct player position for Current time to avoid jitter from duration updates
                val currentSeconds = position / 1000

                val currentStr = activity.formatStreamTime(currentSeconds)
                val totalStr = activity.formatStreamTime(totalSeconds)
                activity.binding.streamTimeBadge.text = "$currentStr / $totalStr"
            } else {
                // Fallback to player duration
                val currentPosSeconds = position / 1000
                val totalDurationSeconds = duration / 1000
                val currentStr = activity.formatStreamTime(currentPosSeconds)
                val totalStr = activity.formatStreamTime(totalDurationSeconds)
                activity.binding.streamTimeBadge.text = "$currentStr / $totalStr"
            }

            activity.binding.streamTimeBadge.visibility = View.VISIBLE
            // Hide divider in DVR mode
            activity.binding.uptimeDivider.visibility = View.GONE

            // Show dedicated Return to Live Button
            activity.binding.returnToLiveButton.visibility = View.VISIBLE
            activity.binding.returnToLiveButton.setOnClickListener {
                activity.liveDvrManager.returnToLive()
            }

            // Hide Viewer Count layout completely in DVR mode
            activity.binding.viewerLayout.visibility = View.GONE
            activity.binding.liveDot.visibility = View.GONE

        } else {
            // LIVE Mode

            // If caught up to live edge while in DVR mode -> Switch to Real Live
            // Check if player buffer is running low (<5s) to proactively switch source
            if (displayState.shouldReturnToLive) {
                 activity.liveDvrManager.returnToLive(automatic = true)
                 return
            }

            // Hide Return to Live Button
            activity.binding.returnToLiveButton.visibility = View.GONE
            activity.binding.returnToLiveButton.setOnClickListener(null)

            // Only update live uptime badge from wall-clock when metadata isn't driving it.
            if (displayState.shouldUpdateLiveUptimeFromClock) {
                val streamStart = streamCreatedAtMillis
                if (streamStart != null) {
                    val diffSeconds = (now - streamStart) / 1000
                    if (diffSeconds >= -60) {
                         val displaySeconds = if (diffSeconds < 0) 0L else diffSeconds
                         activity.binding.streamTimeBadge.text = activity.formatStreamTime(displaySeconds)
                         activity.binding.streamTimeBadge.visibility = View.VISIBLE
                         activity.binding.uptimeDivider.visibility = View.VISIBLE
                    } else {
                         activity.binding.streamTimeBadge.visibility = View.GONE
                         activity.binding.uptimeDivider.visibility = View.GONE
                    }
                } else {
                     activity.binding.streamTimeBadge.visibility = View.GONE
                     activity.binding.uptimeDivider.visibility = View.GONE
                }
            }

            // Restore UI
            activity.binding.liveDot.visibility = View.VISIBLE
            activity.binding.viewerLayout.visibility = View.VISIBLE
            // Viewer count is handled by its own 60s timer in MobilePlayerActivity
            // No need to force update here
            // Note: Original code had "Dot animation restoration if needed" handling logic around here probably
        }
    }
}

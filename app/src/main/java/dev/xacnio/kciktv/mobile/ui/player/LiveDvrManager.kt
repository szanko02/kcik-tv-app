/**
 * File: LiveDvrManager.kt
 *
 * Description: Manages Live DVR (Digital Video Recorder) functionality for live streams.
 * It enables pausing, rewinding, and seeking within a live broadcast by switching between
 * real-time and DVR playback URLs, and handles the "Return to Live" logic.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.lifecycle.lifecycleScope
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import kotlinx.coroutines.launch
import dev.xacnio.kciktv.mobile.ui.player.VodManager

enum class DvrAutoReloadResult {
    NOT_IN_DVR,
    STARTED,
    FAILED
}

data class PendingDvrSeek(
    val positionMs: Long? = null,
    val rewindSeconds: Int = 0,
    val seekToLiveEdge: Boolean = false,
    val targetUrl: String,
    val playbackSessionId: Long
)

/**
 * Pure-Kotlin state tracker for pending DVR seeks, rewinds, and live-edge jumps.
 * Scopes every pending seek (including live-edge seek) to the exact URL and playback session
 * so it can never leak onto a subsequent VOD, clip, or different stream, and retains the
 * pending seek across early PLAYING callbacks when duration is not yet known.
 */
internal class LiveDvrSeekTracker {

    companion object {
        const val LIVE_EDGE_OFFSET_MS = 10_000L
    }

    data class SeekResolution(
        val shouldClearSeekToLiveEdge: Boolean,
        val seekToMs: Long?,
        val wasLiveEdgeSeek: Boolean = false
    )

    @Volatile
    var pendingSeek: PendingDvrSeek? = null
        private set

    @Synchronized
    fun armSeekPosition(positionMs: Long?, targetUrl: String, playbackSessionId: Long) {
        val validPos = positionMs?.takeIf { it > 0L }
        pendingSeek = if (validPos != null && targetUrl.isNotBlank()) {
            PendingDvrSeek(
                positionMs = validPos,
                rewindSeconds = 0,
                seekToLiveEdge = false,
                targetUrl = targetUrl,
                playbackSessionId = playbackSessionId
            )
        } else {
            null
        }
    }

    @Synchronized
    fun armRewindSeconds(rewindSeconds: Int, targetUrl: String, playbackSessionId: Long) {
        pendingSeek = if (rewindSeconds > 0 && targetUrl.isNotBlank()) {
            PendingDvrSeek(
                positionMs = null,
                rewindSeconds = rewindSeconds,
                seekToLiveEdge = false,
                targetUrl = targetUrl,
                playbackSessionId = playbackSessionId
            )
        } else {
            null
        }
    }

    @Synchronized
    fun armSeekToLiveEdge(targetUrl: String, playbackSessionId: Long) {
        pendingSeek = if (targetUrl.isNotBlank()) {
            PendingDvrSeek(
                positionMs = null,
                rewindSeconds = 0,
                seekToLiveEdge = true,
                targetUrl = targetUrl,
                playbackSessionId = playbackSessionId
            )
        } else {
            null
        }
    }

    fun hasPendingLiveEdgeSeek(): Boolean = pendingSeek?.seekToLiveEdge == true

    @Synchronized
    fun clearLiveEdgeSeek() {
        if (pendingSeek?.seekToLiveEdge == true) {
            pendingSeek = null
        }
    }

    @Synchronized
    fun clear() {
        pendingSeek = null
    }

    @Synchronized
    fun resolveOnPlaying(
        isLiveMode: Boolean,
        activeDvrUrl: String?,
        currentStreamUrl: String?,
        currentPlaybackSessionId: Long,
        durationMs: Long
    ): SeekResolution {
        val pending = pendingSeek ?: return SeekResolution(false, null)
        val contextMatches = if (pending.seekToLiveEdge) {
            isLiveMode &&
                pending.targetUrl.isNotBlank() &&
                currentStreamUrl == pending.targetUrl &&
                pending.playbackSessionId == currentPlaybackSessionId
        } else {
            val validDvrUrl = activeDvrUrl?.takeIf { it.isNotBlank() }
            isLiveMode &&
                validDvrUrl != null &&
                currentStreamUrl == validDvrUrl &&
                pending.targetUrl == validDvrUrl &&
                pending.playbackSessionId == currentPlaybackSessionId
        }

        if (!contextMatches) {
            pendingSeek = null
            return SeekResolution(false, null)
        }

        if (durationMs <= 0L) {
            // Duration is not known yet (early PLAYING); retain pendingSeek for onDurationChanged / later PLAYING.
            return SeekResolution(shouldClearSeekToLiveEdge = false, seekToMs = null)
        }

        pendingSeek = null

        if (pending.seekToLiveEdge) {
            val target = (durationMs - LIVE_EDGE_OFFSET_MS).coerceAtLeast(0L)
            return SeekResolution(
                shouldClearSeekToLiveEdge = true,
                seekToMs = target,
                wasLiveEdgeSeek = true
            )
        }

        if (pending.rewindSeconds > 0) {
            val target = (durationMs - pending.rewindSeconds * 1000L).coerceAtLeast(0L)
            return SeekResolution(shouldClearSeekToLiveEdge = true, seekToMs = target)
        }

        val targetPos = pending.positionMs
        return if (targetPos != null) {
            SeekResolution(
                shouldClearSeekToLiveEdge = true,
                seekToMs = targetPos.coerceAtMost(durationMs)
            )
        } else {
            SeekResolution(shouldClearSeekToLiveEdge = true, seekToMs = null)
        }
    }
}

/**
 * Pure-Kotlin request/session guard for async returnToLive() responses.
 * Ensures a stale success or failure/fallback response from an earlier channel can never
 * overwrite currentStreamUrl/currentChannel or call load()/play() after switching content.
 */
internal class ReturnToLiveGuard {
    private var latestRequestId: Long = 0L

    data class Token(
        val requestId: Long,
        val playbackSessionId: Long,
        val channelSlug: String
    )

    @Synchronized
    fun begin(playbackSessionId: Long, channelSlug: String): Token {
        latestRequestId++
        return Token(
            requestId = latestRequestId,
            playbackSessionId = playbackSessionId,
            channelSlug = channelSlug
        )
    }

    @Synchronized
    fun invalidate() {
        latestRequestId++
    }

    @Synchronized
    fun isCurrentRequest(token: Token): Boolean = token.requestId == latestRequestId

    @Synchronized
    fun canApplyResult(
        token: Token,
        currentPlaybackSessionId: Long,
        isLiveMode: Boolean,
        currentChannelSlug: String?,
        canStartPlaybackNow: Boolean
    ): Boolean {
        return token.requestId == latestRequestId &&
            token.playbackSessionId == currentPlaybackSessionId &&
            isLiveMode &&
            currentChannelSlug == token.channelSlug &&
            canStartPlaybackNow
    }
}

internal object LiveDvrAutoReloadPolicy {

    fun shouldFallThroughToNextSource(result: DvrAutoReloadResult): Boolean =
        result == DvrAutoReloadResult.NOT_IN_DVR

    fun executeDvrAutoReload(
        isLiveMode: Boolean,
        activeDvrUrl: String?,
        currentStreamUrl: String?,
        currentPositionMs: Long,
        canStartPlayback: Boolean,
        seekTracker: LiveDvrSeekTracker,
        preparePlayer: () -> Long,
        loadDvrUrl: (String) -> Unit,
        startPlayback: () -> Unit
    ): DvrAutoReloadResult {
        val dvrUrl = activeDvrUrl?.takeIf { it.isNotBlank() }
            ?: return DvrAutoReloadResult.NOT_IN_DVR
        if (!isLiveMode || currentStreamUrl != dvrUrl) {
            return DvrAutoReloadResult.NOT_IN_DVR
        }

        val resumePositionMs = currentPositionMs.coerceAtLeast(0L)
        val playbackSessionId = preparePlayer()
        seekTracker.armSeekPosition(resumePositionMs, dvrUrl, playbackSessionId)

        return try {
            loadDvrUrl(dvrUrl)
            if (canStartPlayback) {
                startPlayback()
            }
            DvrAutoReloadResult.STARTED
        } catch (_: Exception) {
            seekTracker.clear()
            DvrAutoReloadResult.FAILED
        }
    }
}

class LiveDvrManager(
    private val activity: MobilePlayerActivity,
    private val repository: ChannelRepository
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rewindAccumulator = 0
    
    // Internal runnable for rewind processing
    private val rewindRunnable = Runnable {
        if (activity.ivsPlayer != null) {
            val seekAmount = rewindAccumulator * 1000L
            val currentPos = activity.ivsPlayer?.position ?: 0L
            val targetPos = (currentPos - seekAmount).coerceAtLeast(0)
            
            activity.ivsPlayer?.seekTo(targetPos)
            syncDvrChatReplayForSeek(targetPos)
        }
        rewindAccumulator = 0
    }

    private val seekTracker = LiveDvrSeekTracker()
    private val returnToLiveGuard = ReturnToLiveGuard()
    private var returnToLiveJob: kotlinx.coroutines.Job? = null

    fun hasPendingLiveEdgeSeek(): Boolean = seekTracker.hasPendingLiveEdgeSeek()

    fun clearPendingLiveEdgeSeek() {
        seekTracker.clearLiveEdgeSeek()
    }

    fun clearDvrState(restoreLiveChatUi: Boolean = false) {
        mainHandler.removeCallbacks(rewindRunnable)
        rewindAccumulator = 0
        seekTracker.clear()
        returnToLiveGuard.invalidate()
        returnToLiveJob?.cancel()
        returnToLiveJob = null
        activity.isReturningToLive = false
        activity.vodManager.stopDvrChatReplay(restoreLiveUi = restoreLiveChatUi)
        if (activity.isPlayerBindingReady() && !activity.isVodPlaying) {
            activity.binding.returnToLiveButton.visibility = View.GONE
            activity.binding.returnToLiveButton.setOnClickListener(null)
        }
    }

    internal fun syncDvrChatReplayForSeek(targetPositionMs: Long) {
        val vodManager = activity.vodManager
        if (vodManager.currentPlaybackMode != VodManager.PlaybackMode.LIVE) return
        val dvrUrl = activity.dvrPlaybackUrl?.takeIf { it.isNotBlank() } ?: return
        if (activity.currentStreamUrl != dvrUrl) return

        val clampedTarget = targetPositionMs.coerceAtLeast(0L)
        if (vodManager.isDvrChatReplayActive) {
            vodManager.onUserSeekRequested(clampedTarget)
            return
        }
        val channelId = activity.currentChannelId
            ?: activity.currentChannel?.id?.toLongOrNull()
            ?: 0L
        val streamStartMs = activity.playbackStatusManager.streamCreatedAtMillis
            ?: activity.ivsPlayer?.duration?.takeIf { it > 0L }?.let { System.currentTimeMillis() - it }
            ?: 0L
        if (channelId > 0L && streamStartMs > 0L) {
            vodManager.startDvrChatReplay(channelId, streamStartMs, clampedTarget)
        }
    }

    fun handleRewindRequest(seekPercentage: Int? = null, seekPositionMs: Long? = null) {
        val vodManager = activity.vodManager
        val dvrUrl = activity.dvrPlaybackUrl?.takeIf { it.isNotBlank() }
        val currentStreamUrl = activity.currentStreamUrl
        
        // Only trigger DVR switch logic for LIVE mode
        val currentMode = vodManager.currentPlaybackMode
        val isLiveMode = currentMode == VodManager.PlaybackMode.LIVE
        
        Log.d("LiveDvrManager", "Rewind Request: isLiveMode=$isLiveMode, dvrUrl=${dvrUrl != null}, currentStreamUrl=$currentStreamUrl")

        if (isLiveMode && dvrUrl == null) {
            // DVR not available (or URL blank): abort cleanly without touching currentStreamUrl or ivsPlayer
            clearDvrState()
            AppToast.makeText(activity, activity.getString(R.string.dvr_not_available), Toast.LENGTH_SHORT).show()
            return
        }

        val requestedSeekPositionMs: Long? = when {
            seekPositionMs != null -> seekPositionMs
            seekPercentage != null -> {
                val start = activity.playbackStatusManager.streamCreatedAtMillis
                if (start != null) {
                    val now = System.currentTimeMillis()
                    val total = now - start
                    (total * seekPercentage) / 100
                } else {
                    null
                }
            }
            else -> null
        }

        // If we have a valid DVR URL and are not using it yet, switch first.
        if (isLiveMode && dvrUrl != null && currentStreamUrl != dvrUrl) {
            activity.onExplicitPlaybackStarted()
            AppToast.makeText(activity, activity.getString(R.string.dvr_mode_activating), Toast.LENGTH_SHORT).show()
            
            returnToLiveGuard.invalidate()
            returnToLiveJob?.cancel()
            returnToLiveJob = null
            activity.isReturningToLive = false

            val previousStreamUrl = activity.currentStreamUrl
            val playbackSessionId = activity.playerManager.advancePlaybackSession()
            if (requestedSeekPositionMs != null && requestedSeekPositionMs > 0L) {
                seekTracker.armSeekPosition(requestedSeekPositionMs, dvrUrl, playbackSessionId)
            } else if (seekPercentage == null && seekPositionMs == null) {
                // If triggered by button (null percentage and null pos), queue a 20s rewind (safer buffer)
                seekTracker.armRewindSeconds(20, dvrUrl, playbackSessionId)
            } else if (requestedSeekPositionMs == null) {
                // Fallback when seekPercentage couldn't resolve an absolute position: jump near live edge
                // scoped strictly to this DVR URL and playback session.
                seekTracker.armSeekToLiveEdge(dvrUrl, playbackSessionId)
            } else {
                seekTracker.clear()
            }

            // Switch to DVR URL
            activity.currentStreamUrl = dvrUrl
            activity.currentDvrTitle = activity.currentChannel?.title ?: activity.binding.infoStreamTitle.text.toString()

            try {
                activity.playbackStatusManager.resetMetadataTimeSource()
                activity.playerManager.ensurePlayerViewAttached()
                // Disable Low Latency for DVR to allow larger buffer
                activity.ivsPlayer?.setRebufferToLive(false)
                activity.ivsPlayer?.load(android.net.Uri.parse(dvrUrl))
                if (activity.playerManager.canStartPlaybackNow()) {
                    activity.ivsPlayer?.play()
                }

                // Switch chat from live WebSocket to historical DVR replay synced to the rewound position
                val initialReplayOffsetMs = requestedSeekPositionMs
                    ?: activity.playbackStatusManager.streamCreatedAtMillis?.let { startMs ->
                        (System.currentTimeMillis() - startMs - 20_000L).coerceAtLeast(0L)
                    }
                if (initialReplayOffsetMs != null) {
                    syncDvrChatReplayForSeek(initialReplayOffsetMs)
                }

                // Show controls (but not seekbar in theatre mode)
                if (!activity.fullscreenToggleManager.isTheatreMode) {
                    activity.binding.playerSeekBar.visibility = View.VISIBLE
                }
                activity.binding.playerSeekBar.isEnabled = true
                activity.binding.rewindButton.visibility = View.VISIBLE
                activity.binding.rewindButton.isEnabled = true
                activity.binding.forwardButton.visibility = View.VISIBLE
                activity.binding.forwardButton.isEnabled = true
                
                // activity.startProgressUpdater() // Moved to Listener.onStatePlaying to avoid 0:00 glitch
                activity.revealOverlay()
                
            } catch (e: Exception) {
                Log.e("LiveDvrManager", "Failed to load DVR url", e)
                activity.currentStreamUrl = previousStreamUrl
                clearDvrState()
                AppToast.makeText(activity, activity.getString(R.string.error_occurred), Toast.LENGTH_SHORT).show()
            }
        } else {
            // Already in DVR mode OR non-live mode (VOD/Clip)
            // Accumulate seek time
            rewindAccumulator += 10
            
            // Cancel pending seek
            mainHandler.removeCallbacks(rewindRunnable)
            
            // Show feedback
            activity.showSeekAnimation(-10)
            
            // Reset overlay timer
            activity.revealOverlay()
            
            // Schedule actual seek
            mainHandler.postDelayed(rewindRunnable, 600)
        }
    }

    /**
     * Reloads the currently active DVR stream on stall auto-reload without resetting DVR mode,
     * losing the seek position, or exiting mini-player mode.
     */
    fun reloadActiveDvrForAutoReload(reloadToken: Long): DvrAutoReloadResult {
        val dvrUrl = activity.dvrPlaybackUrl?.takeIf { it.isNotBlank() }
            ?: return DvrAutoReloadResult.NOT_IN_DVR
        val isLiveMode = activity.vodManager.currentPlaybackMode == VodManager.PlaybackMode.LIVE
        if (!isLiveMode || activity.currentStreamUrl != dvrUrl) {
            return DvrAutoReloadResult.NOT_IN_DVR
        }
        if (!activity.playerManager.canApplyAsyncReload(reloadToken)) {
            return DvrAutoReloadResult.FAILED
        }

        val resumePositionMs = (activity.ivsPlayer?.position ?: 0L).coerceAtLeast(0L)
        val result = LiveDvrAutoReloadPolicy.executeDvrAutoReload(
            isLiveMode = isLiveMode,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = activity.currentStreamUrl,
            currentPositionMs = resumePositionMs,
            canStartPlayback = activity.playerManager.canStartPlaybackNow(),
            seekTracker = seekTracker,
            preparePlayer = {
                val keepAutoReload = activity.playerManager.isAutoReloadSessionValid(reloadToken)
                activity.playerManager.cancelLoadingOperations(invalidateAutoReload = !keepAutoReload)
                activity.isErrorStateActive = false
                activity.playerManager.resetPlayer(isAutoReload = keepAutoReload)
                activity.currentStreamUrl = dvrUrl
                activity.playerManager.playbackSessionId
            },
            loadDvrUrl = { targetUrl ->
                activity.ivsPlayer?.setRebufferToLive(false)
                activity.ivsPlayer?.load(android.net.Uri.parse(targetUrl))
            },
            startPlayback = {
                activity.ivsPlayer?.play()
            }
        )
        if (result == DvrAutoReloadResult.FAILED) {
            Log.e("LiveDvrManager", "Failed to auto-reload DVR url")
            activity.hideLoading()
            activity.playerManager.stopBufferingSpinner()
        }
        return result
    }

    fun returnToLive(automatic: Boolean = false) {
        val channel = activity.currentChannel ?: return

        // Automatic edge transitions preserve a deliberate pause and do not start a request
        // that cannot be applied while playback is paused or stopped.
        if (automatic && (activity.isUserPaused || !activity.playerManager.canStartPlaybackNow())) return

        if (!automatic) {
            activity.onExplicitPlaybackStarted()
            AppToast.makeText(activity, activity.getString(R.string.returning_to_live), Toast.LENGTH_SHORT).show()
        }
        
        val wasDvrChatActive = activity.vodManager.isDvrChatReplayActive
        // Set flag to bypass VOD checks during transition and capture monotonic request + session token
        clearDvrState(restoreLiveChatUi = wasDvrChatActive)
        activity.isReturningToLive = true
        val requestToken = returnToLiveGuard.begin(
            playbackSessionId = activity.playerManager.playbackSessionId,
            channelSlug = channel.slug
        )
        
        // We keep buttons visible if they should apply to live (like rewind)
        activity.binding.rewindButton.visibility = View.VISIBLE
        
        // Fetch fresh channel data and reload stream
        returnToLiveJob = activity.lifecycleScope.launch {
            try {
                // Get fresh channel data with updated playback URL
                val result = repository.getChannelDetails(channel.slug)
                
                result.onSuccess { freshChannelDetail ->
                    activity.runOnUiThread {
                        val canApply = returnToLiveGuard.canApplyResult(
                            token = requestToken,
                            currentPlaybackSessionId = activity.playerManager.playbackSessionId,
                            isLiveMode = activity.vodManager.currentPlaybackMode == VodManager.PlaybackMode.LIVE,
                            currentChannelSlug = activity.currentChannel?.slug,
                            canStartPlaybackNow = activity.playerManager.canStartPlaybackNow()
                        )
                        if (!canApply) {
                            if (returnToLiveGuard.isCurrentRequest(requestToken)) {
                                activity.isReturningToLive = false
                            }
                            return@runOnUiThread
                        }

                        val freshPlaybackUrl = freshChannelDetail.playbackUrl
                        if (!freshPlaybackUrl.isNullOrBlank()) {
                            // Update current stream URL FIRST (before loading)
                            activity.currentStreamUrl = freshPlaybackUrl
                            
                            // Also update the channel's playback URL
                            val updatedChannel = channel.copy(playbackUrl = freshPlaybackUrl)
                            activity.currentChannel = updatedChannel
                            if (wasDvrChatActive) {
                                activity.sessionManager.startChannelSession(updatedChannel)
                            }
                            
                            // Load the fresh live stream URL
                            try {
                                val newSessionId = activity.playerManager.advancePlaybackSession()
                                seekTracker.armSeekToLiveEdge(freshPlaybackUrl, newSessionId)
                                activity.playbackStatusManager.resetMetadataTimeSource()
                                // Re-enable Low Latency for Live
                                activity.ivsPlayer?.setRebufferToLive(true)
                                activity.ivsPlayer?.load(android.net.Uri.parse(freshPlaybackUrl))
                                activity.ivsPlayer?.play()
                                
                                // Reset flag after successful load
                                mainHandler.postDelayed({
                                    if (returnToLiveGuard.isCurrentRequest(requestToken)) {
                                        activity.isReturningToLive = false
                                        // Force update UI to hide VOD controls
                                        activity.updateSeekBarProgress()
                                    }
                                }, 2000)
                                
                            } catch (e: Exception) {
                                Log.e("LiveDvrManager", "Failed to load fresh URL", e)
                                seekTracker.clear()
                                activity.isReturningToLive = false
                                AppToast.makeText(activity, activity.getString(R.string.error_format, e.message), Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Log.e("LiveDvrManager", "Fresh playback URL is null or empty")
                            activity.isReturningToLive = false
                            AppToast.makeText(activity, activity.getString(R.string.live_url_not_found), Toast.LENGTH_SHORT).show()
                        }
                    }
                }.onFailure { error ->
                    Log.e("LiveDvrManager", "Failed to fetch fresh channel data", error)
                    activity.runOnUiThread {
                        val canApply = returnToLiveGuard.canApplyResult(
                            token = requestToken,
                            currentPlaybackSessionId = activity.playerManager.playbackSessionId,
                            isLiveMode = activity.vodManager.currentPlaybackMode == VodManager.PlaybackMode.LIVE,
                            currentChannelSlug = activity.currentChannel?.slug,
                            canStartPlaybackNow = activity.playerManager.canStartPlaybackNow()
                        )
                        if (!canApply) {
                            if (returnToLiveGuard.isCurrentRequest(requestToken)) {
                                activity.isReturningToLive = false
                            }
                            return@runOnUiThread
                        }

                        activity.isReturningToLive = false
                        // Fallback: try with existing URL
                        val fallbackUrl = channel.playbackUrl?.takeIf { it.isNotBlank() }
                        if (fallbackUrl != null) {
                            activity.currentStreamUrl = fallbackUrl
                            if (wasDvrChatActive) {
                                activity.sessionManager.startChannelSession(channel)
                            }
                            try {
                                val newSessionId = activity.playerManager.advancePlaybackSession()
                                seekTracker.armSeekToLiveEdge(fallbackUrl, newSessionId)
                                activity.playbackStatusManager.resetMetadataTimeSource()
                                activity.ivsPlayer?.setRebufferToLive(true)
                                activity.ivsPlayer?.load(android.net.Uri.parse(fallbackUrl))
                                activity.ivsPlayer?.play()
                            } catch (e: Exception) {
                                Log.e("LiveDvrManager", "Failed to load fallback URL", e)
                                seekTracker.clear()
                                AppToast.makeText(activity, activity.getString(R.string.error_format, e.message), Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            AppToast.makeText(activity, activity.getString(R.string.live_url_not_found), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("LiveDvrManager", "Exception while returning to live", e)
                activity.runOnUiThread {
                    if (returnToLiveGuard.isCurrentRequest(requestToken)) {
                        activity.isReturningToLive = false
                        AppToast.makeText(activity, activity.getString(R.string.error_format, e.message), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun onPlayerPlaying() {
        applyPendingSeekIfNeeded()
    }

    fun onDurationKnown(durationMs: Long) {
        if (durationMs <= 0L) return
        applyPendingSeekIfNeeded(durationOverrideMs = durationMs)
    }

    fun applyPendingSeekIfNeeded(durationOverrideMs: Long? = null) {
        val effectiveDuration = durationOverrideMs ?: (activity.ivsPlayer?.duration ?: 0L)
        val resolution = seekTracker.resolveOnPlaying(
            isLiveMode = activity.vodManager.currentPlaybackMode == VodManager.PlaybackMode.LIVE,
            activeDvrUrl = activity.dvrPlaybackUrl,
            currentStreamUrl = activity.currentStreamUrl,
            currentPlaybackSessionId = activity.playerManager.playbackSessionId,
            durationMs = effectiveDuration
        )
        resolution.seekToMs?.let { seekPos ->
            activity.ivsPlayer?.seekTo(seekPos)
            if (resolution.wasLiveEdgeSeek) {
                mainHandler.postDelayed({
                    activity.updateSeekBarProgress()
                }, 200)
            } else {
                syncDvrChatReplayForSeek(seekPos)
            }
        }
    }

    fun cleanup() {
        clearDvrState()
        mainHandler.removeCallbacksAndMessages(null)
    }
}

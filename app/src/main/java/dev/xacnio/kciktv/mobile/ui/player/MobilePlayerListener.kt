/**
 * File: MobilePlayerListener.kt
 *
 * Description: Implements the IVS Player Listener interface.
 * It handles critical player events including state changes (Playing, Ended), buffering, errors,
 * video size changes, and metadata updates (used for stream uptime and latency calculations).
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.os.Build
import android.util.Log
import androidx.lifecycle.lifecycleScope
import com.amazonaws.ivs.player.Cue
import com.amazonaws.ivs.player.Player
import com.amazonaws.ivs.player.PlayerException
import com.amazonaws.ivs.player.Quality
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PlaybackRecoveryToken(
    val playbackSessionId: Long,
    val streamUrl: String?,
    val channelSlug: String?,
    val playbackMode: VodManager.PlaybackMode
)

internal object PlaybackRecoveryPolicy {
    fun matches(
        token: PlaybackRecoveryToken,
        playbackSessionId: Long,
        streamUrl: String?,
        channelSlug: String?,
        playbackMode: VodManager.PlaybackMode,
        canStartPlayback: Boolean
    ): Boolean = canStartPlayback &&
        token.playbackSessionId == playbackSessionId &&
        token.streamUrl == streamUrl &&
        token.channelSlug == channelSlug &&
        token.playbackMode == playbackMode
}

class MobilePlayerListener(private val activity: MobilePlayerActivity) : Player.Listener() {

    private val TAG = "MobilePlayerListener"
    private var recoveryJob: Job? = null
    private var pendingDvrRecovery: PlaybackRecoveryToken? = null

    /** All recovery work belongs to the source that emitted ENDED. */
    fun cancelPendingRecovery() {
        recoveryJob?.cancel()
        recoveryJob = null
        val pending = pendingDvrRecovery
        pendingDvrRecovery = null
        if (pending != null && pending == captureRecoveryToken()) activity.hideLoading()
    }

    private fun captureRecoveryToken() = PlaybackRecoveryToken(
        playbackSessionId = activity.playerManager.playbackSessionId,
        streamUrl = activity.currentStreamUrl,
        channelSlug = activity.currentChannel?.slug,
        playbackMode = activity.vodManager.currentPlaybackMode
    )

    private fun isRecoveryCurrent(token: PlaybackRecoveryToken): Boolean =
        PlaybackRecoveryPolicy.matches(
            token = token,
            playbackSessionId = activity.playerManager.playbackSessionId,
            streamUrl = activity.currentStreamUrl,
            channelSlug = activity.currentChannel?.slug,
            playbackMode = activity.vodManager.currentPlaybackMode,
            canStartPlayback = activity.playerManager.canStartPlaybackNow()
        )

    override fun onStateChanged(state: Player.State) {
        val endedSource = if (state == Player.State.ENDED) captureRecoveryToken() else null
        activity.runOnUiThread {
            when (state) {
                Player.State.PLAYING -> {
                    cancelPendingRecovery()
                    activity.hideLoading()
                    activity.binding.playPauseButton.setImageResource(R.drawable.ic_pause)
                    activity.startProgressUpdater()
                }
                Player.State.ENDED -> {
                    if (endedSource == null || endedSource != captureRecoveryToken()) return@runOnUiThread
                    cancelPendingRecovery()
                    activity.hideLoading()
                    activity.binding.playPauseButton.setImageResource(R.drawable.ic_play_arrow)
                    if (activity.isReturningToLive) return@runOnUiThread
                    if (endedSource.playbackMode != VodManager.PlaybackMode.LIVE) {
                        activity.showOverlay()
                        return@runOnUiThread
                    }
                    val url = endedSource.streamUrl ?: return@runOnUiThread
                    if (!isRecoveryCurrent(endedSource)) return@runOnUiThread
                    if (url == activity.dvrPlaybackUrl) {
                        val position = activity.ivsPlayer?.position ?: 0L
                        val start = activity.playbackStatusManager.streamCreatedAtMillis
                        val latency = start?.let { System.currentTimeMillis() - it - position } ?: 0L
                        if (latency < 30_000L) {
                            activity.liveDvrManager.returnToLive(automatic = true)
                        } else {
                            scheduleDvrRecovery(endedSource, position)
                        }
                    } else {
                        checkEndedStream(endedSource)
                    }
                }
                else -> Unit
            }
        }
    }

    private fun scheduleDvrRecovery(source: PlaybackRecoveryToken, position: Long) {
        val url = source.streamUrl ?: return
        pendingDvrRecovery = source
        activity.showLoading()
        recoveryJob = activity.lifecycleScope.launch {
            delay(2_000L)
            if (!isRecoveryCurrent(source)) {
                cancelPendingRecovery()
                return@launch
            }
            try {
                val player = activity.ivsPlayer ?: return@launch
                player.load(android.net.Uri.parse(url))
                if (!isActive || !isRecoveryCurrent(source)) return@launch
                player.seekTo((position - 2_000L).coerceAtLeast(0))
                if (!isActive || !isRecoveryCurrent(source)) return@launch
                player.play()
                // PLAYING or the player error handler will finish the loading UI.
                pendingDvrRecovery = null
            } catch (e: Exception) {
                Log.e(TAG, "Failed to reload DVR", e)
            } finally {
                if (pendingDvrRecovery === source) cancelPendingRecovery()
            }
        }
    }

    private fun checkEndedStream(source: PlaybackRecoveryToken) {
        val url = source.streamUrl ?: return
        recoveryJob = activity.lifecycleScope.launch {
            var firstBody: String? = null
            for (attempt in 1..10) {
                if (!isRecoveryCurrent(source)) return@launch
                val (code, body) = activity.repository.checkStreamStatus(url)
                if (!isActive || !isRecoveryCurrent(source)) return@launch
                val channel = activity.currentChannel ?: return@launch
                if (attempt == 1) {
                    // Show the banner only once so subsequent polls do not restart its animation.
                    activity.showOfflineState(null, null, channel.offlineBannerUrl)
                    firstBody = body
                } else if (body != firstBody && code != -1 && code != 404) {
                    activity.loadStreamUrl(channel)
                    return@launch
                }
                if (attempt < 10) delay(3_000L)
            }
        }
    }

    override fun onError(error: PlayerException) {
        Log.e(TAG, "Player error: ${error.errorMessage} code: ${error.code}")
        activity.runOnUiThread {
            if (error.code == 404 || error.errorMessage.contains("Failed to load playlist", ignoreCase = true) == true) {
                // Don't show technical error, just ensure offline state is visible
                val channel = activity.currentChannel
                // bannerUrl param 1 seems to be unused in original call? original used: showOfflineState(bannerUrl, null, channel?.getEffectiveOfflineBannerUrl())
                // Original: val bannerUrl = channel?.offlineBannerUrl
                // So pass channel?.offlineBannerUrl as first arg
                activity.showOfflineState(channel?.offlineBannerUrl, null, channel?.getEffectiveOfflineBannerUrl())
            } else {
                activity.showError("Player Error: ${error.errorMessage}")
            }
        }
    }

    override fun onCue(cue: Cue) {}
    override fun onDurationChanged(duration: Long) {}
    override fun onQualityChanged(quality: Quality) {
        activity.runOnUiThread {
            val qualityRes = NetworkQualityPolicy.effectiveResolution(quality.width, quality.height)
            activity.binding.videoQualityBadge.text = if (qualityRes <= 0 || activity.playerManager.isAudioOnlyActive) {
                activity.getString(R.string.quality_audio_only)
            } else {
                activity.getString(R.string.video_quality_format, qualityRes, quality.framerate.toInt())
            }
            // Verify if new quality respects mobile data limits
            activity.checkAndApplyQualityLimit()
            
            // Update notification with new quality if active
            if (activity.isBackgroundAudioEnabled || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode)) {
                 activity.showNotification()
            }
        }
    }
    
    override fun onRebuffering() {}
    override fun onSeekCompleted(position: Long) {}
    override fun onVideoSizeChanged(width: Int, height: Int) {
        activity.runOnUiThread {
            // Adjust video container or aspect ratio if needed
        }
    }
    
    override fun onMetadata(type: String, data: java.nio.ByteBuffer) {
        val dataCopy = data.duplicate()
        val sourceGeneration = activity.playbackStatusManager.currentSourceGeneration()
        activity.lifecycleScope.launch(Dispatchers.Default) {
            try {
                val metadataString = java.nio.charset.StandardCharsets.UTF_8.decode(dataCopy).toString()
                if (metadataString.trim().startsWith("{")) {
                    val json = org.json.JSONObject(metadataString)
                    
                    // Direct Uptime Update from Metadata
                    val streamTime = when {
                        json.has("STREAM-TIME") -> json.optDouble("STREAM-TIME", -1.0)
                        json.has("X-STREAM-TIME") -> json.optDouble("X-STREAM-TIME", -1.0)
                        else -> -1.0
                    }
                    
                    if (streamTime >= 0) {
                        withContext(Dispatchers.Main) {
                            activity.playbackStatusManager.onMetadataTimeReceived(streamTime, sourceGeneration)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Metadata parse error", e)
            }
        }
    }
}

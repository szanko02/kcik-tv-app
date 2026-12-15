/**
 * File: VodManager.kt
 *
 * Description: Manages VOD (Video on Demand) and Clip playback logic.
 * It handles the specific UI layout for VODs, manages chat replay simulation by fetching historical messages,
 * and tracks/saves the user's watch progress.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.data.model.ChannelClip
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.xacnio.kciktv.R
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.TimeZone

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse
import dev.xacnio.kciktv.shared.data.model.ChannelVideo
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.chat.VodChatReplayBuffer
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.util.DateParseUtils

class VodManager(
    private val activity: MobilePlayerActivity,
    private val repository: ChannelRepository
) : DefaultLifecycleObserver {

    init {
        activity.lifecycle.addObserver(this)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        stopVodChatReplay()
        super.onDestroy(owner)
    }
    private val TAG = "VodManager"
    private val binding = activity.binding
    private val prefs = activity.prefs
    private val lifecycleScope = activity.lifecycleScope

    enum class PlaybackMode { LIVE, VOD, CLIP }

    var currentPlaybackMode = PlaybackMode.LIVE

    // VOD/Clip Chat Replay
    private var vodChatStartTime: String? = null
    private var vodChannelId: Long? = null
    private var vodChatStartTimeMillis: Long = 0L
    /** Main-thread state machine for 5s-page chat replay (see VodChatReplayBuffer). */
    private val replayBuffer = VodChatReplayBuffer()
    
    // Accessed by MobilePlayerActivity for Clip creation
    var currentVideo: dev.xacnio.kciktv.shared.data.model.ChannelVideo? = null
    var currentClip: dev.xacnio.kciktv.shared.data.model.ChannelClip? = null
    private var pendingPlaybackListener: Player.Listener? = null

    data class PlaybackState(
        val mode: PlaybackMode,
        val channel: ChannelItem,
        val video: dev.xacnio.kciktv.shared.data.model.ChannelVideo? = null,
        val clip: dev.xacnio.kciktv.shared.data.model.ChannelClip? = null,
        val position: Long = 0L
    )

    private var previousPlaybackState: PlaybackState? = null

    fun saveCurrentState() {
        val channel = activity.currentChannel ?: return
        previousPlaybackState = PlaybackState(
            mode = currentPlaybackMode,
            channel = channel,
            video = currentVideo,
            clip = currentClip,
            position = activity.ivsPlayer?.position ?: 0L
        )
        Log.d(TAG, "Saved playback state: mode=$currentPlaybackMode, channel=${channel.slug}")
    }

    fun canRestorePreviousState(): Boolean = previousPlaybackState != null

    fun restorePreviousState(): Boolean {
        val state = previousPlaybackState ?: return false
        previousPlaybackState = null 
        
        Log.d(TAG, "Restoring playback state: mode=${state.mode}, channel=${state.channel.slug}")
        
        when (state.mode) {
            PlaybackMode.LIVE -> activity.playChannel(state.channel)
            PlaybackMode.VOD -> state.video?.let { playVideo(it, state.channel, state.position) }
            PlaybackMode.CLIP -> state.clip?.let { playClip(it, state.channel) }
        }
        return true
    }

    // Single in-flight page fetch (chained 5s pages); always cancelled on seek/stop
    private var vodFetchJob: kotlinx.coroutines.Job? = null
    private var vodResolveJob: kotlinx.coroutines.Job? = null
    private var vodChatSetupJob: kotlinx.coroutines.Job? = null
    private var watchFullVodJob: kotlinx.coroutines.Job? = null
    private val VOD_TICK_MS = VodChatReplayBuffer.DISPLAY_CADENCE_MS
    private val VOD_CHAIN_DELAY_MS = 100L

    fun cancelPendingVodLoad() {
        vodResolveJob?.cancel()
        vodResolveJob = null
        vodChatSetupJob?.cancel()
        vodChatSetupJob = null
        watchFullVodJob?.cancel()
        watchFullVodJob = null
    }

    private val vodProgressHandler = Handler(Looper.getMainLooper())
    private val vodProgressRunnable = object : Runnable {
        override fun run() {
            // Skip UI updates in mini player mode
            if (!activity.miniPlayerManager.isMiniPlayerMode) {
                updateVodProgress()
            }
            vodProgressHandler.postDelayed(this, 500)
        }
    }

    private val vodSimulationHandler = Handler(Looper.getMainLooper())
    private val vodSimulationRunnable = object : Runnable {
        override fun run() {
            // Skip chat replay UI updates in mini player mode (chat is not visible)
            if (!activity.miniPlayerManager.isMiniPlayerMode) {
                runVodChatTick()
            }
            vodSimulationHandler.postDelayed(this, VOD_TICK_MS)
        }
    }

    fun startVodChatReplay(channelId: Long, startTime: String) {
        // Legacy: parse string
        var clean = startTime
        if (!clean.contains("T")) clean = clean.replace(" ", "T") + ".000Z"
        startVodChatReplay(channelId, dev.xacnio.kciktv.shared.util.DateParseUtils.parseIsoDate(clean))
    }

    fun startVodChatReplay(channelId: Long, startTimeMillis: Long, initialOffsetMs: Long = 0L) {
        // IMPORTANT: Stop live chat WebSocket first
        activity.stopChatWebSocket()

        vodFetchJob?.cancel()
        vodFetchJob = null
        vodSimulationHandler.removeCallbacks(vodSimulationRunnable)

        if (channelId <= 0L || startTimeMillis <= 0L) {
            Log.e(TAG, "VOD Chat: invalid replay params channelId=$channelId startTimeMillis=$startTimeMillis")
            replayBuffer.stop()
            return
        }

        vodChannelId = channelId
        vodChatStartTimeMillis = startTimeMillis
        vodChatStartTime = dev.xacnio.kciktv.shared.util.DateParseUtils.toIsoString(startTimeMillis)

        replayBuffer.start(channelId, startTimeMillis, initialOffsetMs)

        Log.d(
            TAG,
            "VOD Chat: Starting replay - channelId=$channelId, startTimeMillis=$vodChatStartTimeMillis, offset=$initialOffsetMs"
        )

        // Clear chat and start the single 250ms replay loop
        activity.chatUiManager.chatAdapter.clearMessages()
        vodSimulationHandler.postDelayed(vodSimulationRunnable, VOD_TICK_MS)

        if (!activity.shouldKeepMainChatHiddenInFullscreen()) {
            activity.binding.chatContainer.visibility = View.VISIBLE
        }
    }

    fun stopVodChatReplay() {
        cancelPendingVodLoad()
        pendingPlaybackListener?.let { activity.ivsPlayer?.removeListener(it) }
        pendingPlaybackListener = null
        vodProgressHandler.removeCallbacks(vodProgressRunnable)
        vodSimulationHandler.removeCallbacks(vodSimulationRunnable)
        vodFetchJob?.cancel()
        vodFetchJob = null
        replayBuffer.stop()
        vodChatStartTime = null
        vodChannelId = null
        vodChatStartTimeMillis = 0L
        saveWatchProgress()
        currentVideo = null
        
        // Restore UI elements hidden during VOD
        activity.binding.mentionsButton.visibility = View.VISIBLE
        // Reset VOD mode in Chat UI (removes padding)
        activity.chatUiManager.setVodMode(false)
    }

    /** Called by the seekbar while the user drags (true) and on release (false). */
    fun setSeekBarSliding(sliding: Boolean) {
        replayBuffer.setSliding(sliding)
        if (sliding) {
            vodFetchJob?.cancel()
            vodFetchJob = null
        } else if (replayBuffer.isActive) {
            // Reset chat and start buffering at the release position right away
            runVodChatTick()
        }
    }

    /** Called for discrete user seeks (forward/rewind buttons). */
    fun onUserSeekRequested(targetPositionMs: Long) {
        if (!replayBuffer.isActive) return
        vodFetchJob?.cancel()
        vodFetchJob = null
        activity.chatUiManager.chatAdapter.clearMessages()
        replayBuffer.onExplicitSeek(targetPositionMs)
        runVodChatTick()
    }

    /** One replay tick on the Main thread: seek detection, emission and fetch scheduling. */
    private fun runVodChatTick() {
        val player = activity.ivsPlayer ?: return
        if (!replayBuffer.isActive) return

        val playerState = player.state
        val isActive = playerState != Player.State.IDLE && playerState != Player.State.ENDED
        val currentPositionMs = player.position

        val result = replayBuffer.onPlaybackTick(currentPositionMs, isActive)

        if (result.didSeekReset) {
            Log.d(TAG, "VOD Chat: Seek reset at ${currentPositionMs}ms")
            vodFetchJob?.cancel()
            vodFetchJob = null
            activity.chatUiManager.chatAdapter.clearMessages()
        }

        if (result.messagesToEmit.isNotEmpty()) {
            activity.chatUiManager.chatAdapter.addMessages(result.messagesToEmit)
            if (activity.chatUiManager.isChatAutoScrollEnabled) {
                val itemCnt = activity.chatUiManager.chatAdapter.itemCount
                if (itemCnt > 0) {
                    binding.chatRecyclerView.scrollToPosition(itemCnt - 1)
                }
            }
        }

        result.nextFetch?.let { launchVodFetch(it) }
    }

    /**
     * Fetches one 5s page on IO, applies it on Main, and chains follow-up pages (100ms apart)
     * while the buffer is below its burst target. Stale generations are discarded by the buffer.
     */
    private fun launchVodFetch(initial: VodChatReplayBuffer.FetchRequest) {
        vodFetchJob?.cancel()
        vodFetchJob = lifecycleScope.launch(Dispatchers.Main) {
            var request: VodChatReplayBuffer.FetchRequest? = initial
            while (isActive) {
                val req = request ?: break
                val startIso = utcIso(req.pageStartMs)
                val result = try {
                    withContext(Dispatchers.IO) {
                        repository.getChatHistoryForVod(req.channelId, startIso)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                if (!isActive) break

                request = result.fold(
                    onSuccess = { chat ->
                        replayBuffer.onFetchSuccess(req, chat.messages)
                    },
                    onFailure = { e ->
                        val delayMs = replayBuffer.onFetchFailure(req)
                        Log.w(TAG, "VOD Chat: page $startIso failed (${e.message}); retry in ${delayMs}ms")
                        null
                    }
                )
                if (request != null) kotlinx.coroutines.delay(VOD_CHAIN_DELAY_MS)
            }
        }
    }

    private fun utcIso(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    private var lastSaveTime = 0L

    fun updateVodProgress() {
        val player = activity.ivsPlayer ?: return
        if (currentPlaybackMode == PlaybackMode.LIVE) return

        val currentPos = player.position
        val duration = player.duration

        if (duration > 0) {
            val progress = ((currentPos.toFloat() / duration) * 1000).toInt()
            binding.playerSeekBar.progress = progress

            val currentTimeStr = formatDuration(currentPos)
            val totalTimeStr = formatDuration(duration)
            binding.streamTimeBadge.text = "$currentTimeStr / $totalTimeStr"
            binding.streamTimeBadge.visibility = View.VISIBLE
            // Hide uptimeDivider in VOD/Clip mode - it's only for live streams
            binding.uptimeDivider.visibility = View.GONE
            
            // Check if video is finished (less than 10s remaining)
            if (duration - currentPos < 10000) {
                 val videoId = currentVideo?.uuid ?: currentVideo?.id?.toString()
                 if (videoId != null) {
                     prefs.removeVodProgress(videoId)
                     // If user is on Following screen or background, try to refresh continue watching list
                     if (activity.currentScreen == MobilePlayerActivity.AppScreen.FOLLOWING) {
                         activity.followingManager.loadContinueWatching()
                         Log.d(TAG, "VOD Sim: Refreshed continue watching list")
                     }
                 }
                 // Prevent saving again
                 lastSaveTime = System.currentTimeMillis() + 60000 // Push back save time
            } else {
                // Save progress every 5 seconds
                if (System.currentTimeMillis() - lastSaveTime > 5000) {
                    saveWatchProgress()
                    // Refresh UI if needed
                    if (activity.currentScreen == MobilePlayerActivity.AppScreen.FOLLOWING) {
                         val videoId = currentVideo?.uuid ?: currentVideo?.id?.toString()
                         if (videoId != null) {
                             activity.followingManager.updateVideoProgress(videoId, currentPos, duration)
                             Log.d(TAG, "VOD Sim: Updated video progress for video $videoId")
                         }
                    }
                    lastSaveTime = System.currentTimeMillis()
                }
            }
        }
    }
    
    fun saveWatchProgress() {
        if (currentPlaybackMode != PlaybackMode.VOD) return
        val video = currentVideo ?: return
        val player = activity.ivsPlayer ?: return
        val channel = activity.currentChannel ?: return
        
        val duration = player.duration
        val position = player.position
        
        if (position > 0 && duration > 0) {
            // Do NOT save if within last 10 seconds (use same logic as updateVodProgress)
            if (duration - position < 10000) {
                return
            }

            val state = dev.xacnio.kciktv.shared.data.prefs.AppPreferences.VodWatchState(
                videoId = video.uuid ?: video.id?.toString() ?: return,
                videoTitle = video.sessionTitle ?: "VOD",
                thumbnailUrl = video.thumbnail?.src,
                duration = duration,
                watchedDuration = position,
                sourceUrl = video.source,
                channelName = channel.username,
                channelSlug = channel.slug,
                profilePic = channel.getEffectiveProfilePicUrl(),
                categoryName = video.categories?.firstOrNull()?.name,
                categorySlug = video.categories?.firstOrNull()?.slug,
                channelId = channel.id
            )
            prefs.saveVodProgress(state)
        }
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        return if (hours > 0) {
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    fun parseIsoDateToMillis(isoString: String): Long {
        return dev.xacnio.kciktv.shared.util.DateParseUtils.parseIsoDate(isoString)
    }

    fun playVideo(
        video: dev.xacnio.kciktv.shared.data.model.ChannelVideo,
        channelData: Any,
        startPositionMs: Long = 0L,
        playbackRate: Float = 1.0f
    ) {
        val channel: ChannelItem
        val fullChannel: dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse?

        if (channelData is dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse) {
            fullChannel = channelData
            channel = ChannelItem.fromChannelDetailResponse(channelData)
        } else if (channelData is ChannelItem) {
            channel = channelData
            fullChannel = null
        } else {
            Log.e(TAG, "playVideo: Invalid channelData type: ${channelData.javaClass.name}")
            return
        }

        // FIRST: Stop live WebSocket immediately
        activity.stopChatWebSocket()
        activity.overlayManager.resetForNewChannel()
        
        // Cancel any ongoing loading operations to prevent race conditions
        activity.playerManager.cancelLoadingOperations()
        
        // Stop any existing VOD chat replay
        stopVodChatReplay()
        
        // Disable DVR/Live specific timers
        activity.playbackStatusManager.streamCreatedAtMillis = null
        activity.playbackStatusManager.stopUptimeUpdater()
        activity.playbackControlManager.stopProgressUpdater()
        activity.viewerCountHandler.removeCallbacks(activity.viewerCountRunnable)
        activity.currentLivestreamId = null

        // Exit Mini Player if active
        if (activity.miniPlayerManager.isMiniPlayerMode) {
             activity.miniPlayerManager.exitMiniPlayerMode()
        }

        // Reset chat UI for new content
        activity.chatUiManager.reset()
        activity.chatUiManager.resumeChatUi()
        activity.chatUiManager.chatAdapter.setSubscriberBadges(emptyMap())
        
        currentPlaybackMode = PlaybackMode.VOD
        activity.updatePlaybackUI()
        
        // Enable VOD mode in Chat UI
        activity.chatUiManager.setVodMode(true)

        activity.ivsPlayer?.pause()
        activity.currentStreamUrl = null
        currentVideo = video
        currentClip = null // Clear clip when playing VOD

        // activity.currentChannelIndex and allChannels are private in activity, 
        // they should remain handled by activity if possible or made internal.
        // For now, let's see if we can skip updating currentChannelIndex here or make it internal.
        
        activity.currentChannel = channel

        binding.mobileHeader.visibility = View.GONE
        binding.playerScreenContainer.visibility = View.VISIBLE
        binding.homeScreenContainer.root.visibility = View.GONE
        binding.browseScreenContainer.root.visibility = View.GONE
        binding.followingScreenContainer.root.visibility = View.GONE
        binding.searchContainer.visibility = View.GONE
        binding.categoryDetailsContainer.root.visibility = View.GONE
        binding.channelProfileContainer.root.visibility = View.GONE
        activity.channelProfileManager.isChannelProfileVisible = false
        binding.bottomNavContainer.visibility = View.GONE
        binding.bottomNavGradient.visibility = View.GONE
        activity.isHomeScreenVisible = false

        activity.showLoading()
        
        // Log analytics event (anonymous)
        activity.analytics.logVodView()

        binding.mentionsButton.visibility = View.GONE

        binding.root.post {
            binding.infoChannelName.text = channel.username
            binding.infoStreamTitle.text = video.sessionTitle ?: activity.getString(R.string.vod_title)
            activity.currentVodTitle = video.sessionTitle ?: activity.getString(R.string.vod_title)
            binding.infoCategoryName.text = video.categories?.firstOrNull()?.name ?: activity.getString(R.string.unknown_category)
            binding.viewerCount.text = activity.formatViewerCount((video.views ?: 0).toLong())
            
            Glide.with(activity)
                .asBitmap()
                .load(channel.getEffectiveProfilePicUrl())
                .override(256, 256)
                .circleCrop()
                .into(object : CustomTarget<Bitmap>() {
                    override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                        try {
                            activity.currentProfileBitmap = resource
                            binding.infoProfileImage.setImageBitmap(resource)
                            // if (activity.isBackgroundAudioEnabled) activity.showNotification() 
                        } catch (e: Exception) {}
                    }
                    override fun onLoadCleared(placeholder: Drawable?) {
                        // activity.currentProfileBitmap = null // Optional cleanup
                    }
                })
        }

        val directUrl = video.source?.takeIf { it.isNotBlank() }
        if (directUrl != null) {
            loadDirectUrl(directUrl, startPositionMs, playbackRate)
            startVodChatReplayForVideo(video, channel, fullChannel, directUrl, startPositionMs)
        } else {
            val channelId = channel.id.toLongOrNull()?.takeIf { it > 0L }
                ?: fullChannel?.id?.takeIf { it > 0L }
                ?: video.channel?.id?.takeIf { it > 0L }
            val videoUuid = video.uuid?.takeIf { it.isNotBlank() }
                ?: video.video?.uuid?.takeIf { it.isNotBlank() }
                ?: video.id?.toString()?.takeIf { it.isNotBlank() }

            if (videoUuid == null) {
                Log.w(TAG, "playVideo: Missing playback URL and video UUID for channel=${channel.slug}")
                activity.hideLoading()
                activity.ivsPlayer?.pause()
                Toast.makeText(activity, activity.getString(R.string.video_url_not_found), Toast.LENGTH_SHORT).show()
            } else {
                vodResolveJob?.cancel()
                vodResolveJob = lifecycleScope.launch {
                    val slug = channel.slug.takeIf { it.isNotBlank() }
                    val result = repository.resolveVideoPlaybackUrl(channelId, videoUuid, slug)
                    if (!isActive) return@launch
                    withContext(Dispatchers.Main) {
                        if (currentPlaybackMode != PlaybackMode.VOD || currentVideo !== video) {
                            return@withContext
                        }
                        val resolvedUrl = result.getOrNull()?.takeIf { it.isNotBlank() }
                        if (resolvedUrl != null) {
                            val updatedVideo = video.copy(source = resolvedUrl)
                            currentVideo = updatedVideo
                            loadDirectUrl(resolvedUrl, startPositionMs, playbackRate)
                            startVodChatReplayForVideo(updatedVideo, channel, fullChannel, resolvedUrl, startPositionMs)
                        } else {
                            Log.w(TAG, "playVideo: Failed to resolve playback URL for uuid=$videoUuid: ${result.exceptionOrNull()?.message}")
                            activity.hideLoading()
                            activity.ivsPlayer?.pause()
                            Toast.makeText(activity, activity.getString(R.string.video_url_not_found), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun startVodChatReplayForVideo(
        video: ChannelVideo,
        channel: ChannelItem,
        fullChannel: ChannelDetailResponse?,
        playbackUrl: String?,
        startPositionMs: Long
    ) {
        val vodCreatedStr = video.video?.createdAt ?: video.createdAt
        vodChatSetupJob?.cancel()
        vodChatSetupJob = lifecycleScope.launch(Dispatchers.IO) {
            var chatroomIdValue = channel.id.toLongOrNull()?.takeIf { it > 0L }
                ?: fullChannel?.id?.takeIf { it > 0L }

            // If ID is missing (e.g. from Continue Watching), try to fetch it using slug
            if (chatroomIdValue == null && channel.slug.isNotEmpty()) {
                try {
                    val result: Result<dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse> = repository.getChannelDetails(channel.slug)
                    result.onSuccess { ch ->
                        chatroomIdValue = ch.id
                        Log.d(TAG, "playVideo: Fetched missing channel ID: $chatroomIdValue")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "playVideo: Failed to fetch channel ID", e)
                }
            }

            if (!isActive) return@launch
            Log.d(TAG, "playVideo: vodCreatedStr=$vodCreatedStr, chatroomId=$chatroomIdValue")

            val finalChatroomId = chatroomIdValue
            if (finalChatroomId != null) {
                var finalStartTime = 0L

                // 1. Try to fetch precise time from m3u8
                if (!playbackUrl.isNullOrBlank()) {
                    try {
                        val hlsTime = fetchHlsStartTime(playbackUrl)
                        if (hlsTime != null && hlsTime > 0) {
                            Log.d(TAG, "playVideo: Found precise HLS time: $hlsTime")
                            finalStartTime = hlsTime
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "playVideo: HLS fetch failed", e)
                    }
                }

                // 2. Fallback to createdAt string
                if (finalStartTime == 0L && !vodCreatedStr.isNullOrBlank()) {
                    var cleanStr = vodCreatedStr
                    if (!cleanStr.contains("T")) {
                        cleanStr = cleanStr.trim().replace(" ", "T") + ".000Z"
                    }
                    finalStartTime = parseIsoDateToMillis(cleanStr)
                    Log.d(TAG, "playVideo: Fallback to createdAt: $finalStartTime (str=$cleanStr)")
                }

                if (!isActive) return@launch

                // 3. Fetch Subscriber Badges and User Identity for Chat Replay
                refreshChatIdentity(channel.slug, fullChannel)

                withContext(Dispatchers.Main) {
                    if (currentPlaybackMode != PlaybackMode.VOD) return@withContext
                    activity.chatUiManager.setVodMode(true)

                    if (finalStartTime > 0 && finalChatroomId > 0) {
                        startVodChatReplay(finalChatroomId, finalStartTime, startPositionMs)
                    } else {
                        Log.e(TAG, "playVideo: Could not determine start time (start=$finalStartTime, channel=$finalChatroomId)")
                    }
                }
            }
        }
    }

    fun playClipById(clipId: String) {
        // Cancel any ongoing loading operations
        activity.playerManager.cancelLoadingOperations()
        
        saveCurrentState()
        activity.showLoading()
        lifecycleScope.launch {
            repository.getClipPlayDetails(clipId).onSuccess { response ->
                val clipDetails = response.clip
                if (clipDetails == null) {
                    withContext(Dispatchers.Main) {
                        activity.hideLoading()
                        Toast.makeText(activity, activity.getString(R.string.clip_url_not_found), Toast.LENGTH_SHORT).show()
                    }
                    return@onSuccess
                }
                val channel = clipDetails.channel
                
                withContext(Dispatchers.Main) {
                    val channelItem = if (channel != null) {
                        ChannelItem(
                            id = channel.id?.toString() ?: "",
                            slug = channel.slug ?: "",
                            username = channel.username ?: "",
                            title = null,
                            viewerCount = 0,
                            thumbnailUrl = null,
                            profilePicUrl = channel.profilePicture,
                            playbackUrl = null,
                            categoryName = null,
                            categorySlug = null,
                            language = null
                        )
                    } else {
                        activity.currentChannel ?: ChannelItem(
                            id = "",
                            slug = "",
                            username = "",
                            title = null,
                            viewerCount = 0,
                            thumbnailUrl = null,
                            profilePicUrl = null,
                            playbackUrl = null,
                            categoryName = null,
                            categorySlug = null,
                            language = null
                        )
                    }
                    
                    val clip = ChannelClip(
                        id = clipId,
                        title = clipDetails.title,
                        thumbnailUrl = clipDetails.thumbnailUrl,
                        duration = clipDetails.duration,
                        views = clipDetails.viewCount,
                        createdAt = null,
                        url = clipDetails.videoUrl ?: clipDetails.clipUrl,
                        creator = null,
                        channel = channel
                    )
                    
                    playClip(clip, channelItem, preloadedDetails = clipDetails)
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    activity.hideLoading()
                    Toast.makeText(activity, activity.getString(R.string.error_loading_clip, it.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun playClip(
        clip: dev.xacnio.kciktv.shared.data.model.ChannelClip,
        channelData: Any?,
        playbackRate: Float = 1.0f,
        preloadedDetails: dev.xacnio.kciktv.shared.data.model.ClipPlayDetails? = null
    ) {
        val channel: ChannelItem
        val fullChannel: dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse?

        if (channelData is dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse) {
            fullChannel = channelData
            channel = ChannelItem.fromChannelDetailResponse(channelData)
        } else if (channelData is ChannelItem) {
            channel = channelData
            fullChannel = null
        } else {
            // Fallback to channel info in clip if available
            val clipChannel = clip.channel
            if (clipChannel != null) {
                channel = ChannelItem(
                    id = clipChannel.id?.toString() ?: "",
                    slug = clipChannel.slug ?: "",
                    username = clipChannel.username ?: "",
                    title = null,
                    viewerCount = 0,
                    thumbnailUrl = null,
                    profilePicUrl = clipChannel.profilePicture,
                    playbackUrl = null,
                    categoryName = null,
                    categorySlug = null,
                    language = null
                )
                fullChannel = null
            } else {
                Log.e(TAG, "playClip: Invalid channelData type: ${channelData?.javaClass?.name}")
                return
            }
        }

        // FIRST: Stop live WebSocket immediately to prevent race conditions
        activity.stopChatWebSocket()
        activity.overlayManager.resetForNewChannel()
        
        // Cancel any ongoing loading operations
        activity.playerManager.cancelLoadingOperations()
        
        // Stop any existing VOD chat replay
        stopVodChatReplay()
        
        // Disable DVR/Live specific timers
        activity.playbackStatusManager.streamCreatedAtMillis = null
        activity.playbackStatusManager.stopUptimeUpdater()
        activity.playbackControlManager.stopProgressUpdater()
        activity.viewerCountHandler.removeCallbacks(activity.viewerCountRunnable)
        activity.currentLivestreamId = null
        
        // Exit Mini Player if active
        if (activity.miniPlayerManager.isMiniPlayerMode) {
             activity.miniPlayerManager.exitMiniPlayerMode()
        }

        // Reset chat UI for new content
        activity.chatUiManager.reset()
        activity.chatUiManager.resumeChatUi()
        activity.chatUiManager.chatAdapter.setSubscriberBadges(emptyMap())
        
        currentPlaybackMode = PlaybackMode.CLIP
        currentClip = clip
        currentVideo = null
        activity.updatePlaybackUI()

        activity.ivsPlayer?.pause()
        activity.currentStreamUrl = null
        activity.currentChannel = channel

        binding.mobileHeader.visibility = View.GONE
        binding.channelProfileContainer.root.visibility = View.GONE
        activity.channelProfileManager.isChannelProfileVisible = false
        binding.homeScreenContainer.root.visibility = View.GONE
        binding.browseScreenContainer.root.visibility = View.GONE
        binding.followingScreenContainer.root.visibility = View.GONE
        binding.searchContainer.visibility = View.GONE
        binding.categoryDetailsContainer.root.visibility = View.GONE
        binding.playerScreenContainer.visibility = View.VISIBLE
        binding.playerScreenContainer.bringToFront()
        binding.bottomNavContainer.visibility = View.GONE
        binding.bottomNavGradient.visibility = View.GONE
        activity.isHomeScreenVisible = false
        
        binding.mentionsButton.visibility = View.GONE
        activity.showLoading()
        
        // Log analytics event (anonymous)
        activity.analytics.logClipView()

        fun applyClipDetails(clipDetails: dev.xacnio.kciktv.shared.data.model.ClipPlayDetails?) {
            // Load Profile Pic for Clips too
            Glide.with(activity)
                .asBitmap()
                .load(channel.getEffectiveProfilePicUrl())
                .override(256, 256)
                .circleCrop()
                .into(object : CustomTarget<Bitmap>() {
                    override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                        try {
                            activity.currentProfileBitmap = resource
                            binding.infoProfileImage.setImageBitmap(resource)
                        } catch (e: Exception) {}
                    }
                    override fun onLoadCleared(placeholder: Drawable?) {}
                })

            val streamUrl = clipDetails?.videoUrl ?: clipDetails?.clipUrl ?: clip.url
            if (streamUrl != null) {
                loadDirectUrl(streamUrl, playbackRate = playbackRate)
                binding.root.post {
                    binding.infoChannelName.text =
                        clipDetails?.channel?.username ?: channel.username
                    binding.infoStreamTitle.text = clipDetails?.title ?: clip.title
                    binding.infoCategoryName.text = clipDetails?.category?.name ?: activity.getString(R.string.category_clip)
                    binding.viewerCount.text = activity.formatViewerCount(
                        (clipDetails?.viewCount ?: clip.views ?: 0).toLong()
                    )

                    // Watch Full VOD Button
                    if (clipDetails?.vod?.id != null) {
                        setupWatchFullVodButton(
                            vodId = clipDetails.vod.id,
                            offsetSeconds = clipDetails.vodStartsAt ?: 0,
                            fullChannel = fullChannel,
                            clipDetails = clipDetails,
                            fallbackChannel = channel
                        )
                    }
                }
                val startedAt = clipDetails?.startedAt
                // Use channel.id for chat history API
                val chatroomIdValue = channel.id.toLongOrNull()
                Log.d(TAG, "playClip: startedAt=$startedAt, chatroomId=$chatroomIdValue")
                if (startedAt != null && chatroomIdValue != null) {
                    startVodChatReplay(chatroomIdValue, startedAt)
                }

                // Fetch identity for clips too (subscriber badges, moderator status)
                refreshChatIdentity(channel.slug, fullChannel)
            } else {
                activity.hideLoading()
                Toast.makeText(activity, activity.getString(R.string.clip_url_not_found), Toast.LENGTH_SHORT)
                    .show()
            }
        }

        if (preloadedDetails != null) {
            applyClipDetails(preloadedDetails)
            return
        }

        lifecycleScope.launch {
            repository.getClipPlayDetails(clip.id).onSuccess { response ->
                val clipDetails = response.clip
                withContext(Dispatchers.Main) {
                    applyClipDetails(clipDetails)
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    val playbackUrl = clip.url
                    if (playbackUrl != null) {
                        loadDirectUrl(playbackUrl, playbackRate = playbackRate)
                        binding.root.post {
                            binding.infoChannelName.text = channel.username
                            binding.infoStreamTitle.text = clip.title
                            binding.infoCategoryName.text = activity.getString(R.string.category_clip)
                            binding.viewerCount.text =
                                activity.formatViewerCount((clip.views ?: 0).toLong())
                        }
                    } else {
                        activity.hideLoading()
                        Toast.makeText(activity, activity.getString(R.string.clip_url_not_found), Toast.LENGTH_SHORT)
                            .show()
                    }
                }
            }
        }
    }

    fun refreshCurrentPlayback(): Boolean {
        val video = currentVideo
        val clip = currentClip
        val channel = activity.currentChannel
        val decision = PlaybackRefreshPolicy.resolve(
            isVodMode = currentPlaybackMode == PlaybackMode.VOD,
            isClipMode = currentPlaybackMode == PlaybackMode.CLIP,
            hasCurrentVideo = video != null,
            hasCurrentClip = clip != null,
            currentPositionMs = activity.ivsPlayer?.position ?: 0L,
            currentPlaybackRate = activity.ivsPlayer?.playbackRate ?: 1.0f
        )
        return when (decision.target) {
            RefreshTarget.VOD -> {
                if (video != null && channel != null) {
                    playVideo(video, channel, decision.resumePositionMs, decision.playbackRate)
                    true
                } else {
                    false
                }
            }
            RefreshTarget.CLIP -> {
                if (clip != null && channel != null) {
                    playClip(clip, channel, decision.playbackRate)
                    true
                } else {
                    false
                }
            }
            RefreshTarget.LIVE -> false
        }
    }

    fun loadDirectUrl(url: String, startPositionMs: Long = 0L, playbackRate: Float = 1.0f) {
        if (url.isBlank()) {
            Log.w(TAG, "loadDirectUrl: Aborting because url is blank")
            activity.hideLoading()
            activity.ivsPlayer?.pause()
            val errorResId = if (currentPlaybackMode == PlaybackMode.CLIP) {
                R.string.clip_url_not_found
            } else {
                R.string.video_url_not_found
            }
            Toast.makeText(activity, activity.getString(errorResId), Toast.LENGTH_SHORT).show()
            return
        }

        pendingPlaybackListener?.let { activity.ivsPlayer?.removeListener(it) }
        pendingPlaybackListener = null

        activity.playerManager.resetPlayer()
        activity.applyFullscreenCutoutAndResizeModeIfReady()

        activity.currentStreamUrl = url

        activity.isErrorStateActive = false
        binding.errorOverlay.visibility = View.GONE
        binding.errorDetailsButton.visibility = View.GONE
        binding.offlineBanner.visibility = View.GONE
        binding.retryButton.visibility = View.GONE
        if (!activity.playerManager.isAudioOnlyActive) {
            binding.playerView.visibility = View.VISIBLE
        }

        val safeRate = if (playbackRate.isFinite()) playbackRate.coerceIn(0.25f, 3.0f) else 1.0f
        val needsSeek = startPositionMs > 0L
        val needsRate = safeRate != 1.0f
        if (needsSeek || needsRate) {
            var seekApplied = !needsSeek
            val listener = object : Player.Listener() {
                override fun onStateChanged(state: Player.State) {
                    if (state == Player.State.READY || state == Player.State.PLAYING) {
                        activity.runOnUiThread {
                            val player = activity.ivsPlayer ?: return@runOnUiThread
                            if (!seekApplied) {
                                try {
                                    player.seekTo(startPositionMs)
                                    seekApplied = true
                                } catch (_: Exception) {}
                            }
                            if (needsRate && player.playbackRate != safeRate) {
                                try {
                                    player.playbackRate = safeRate
                                } catch (_: Exception) {}
                            }
                            if (state == Player.State.PLAYING && seekApplied) {
                                player.removeListener(this)
                                if (pendingPlaybackListener === this) {
                                    pendingPlaybackListener = null
                                }
                            }
                        }
                    }
                }
                override fun onCue(cue: com.amazonaws.ivs.player.Cue) {}
                override fun onDurationChanged(duration: Long) {}
                override fun onError(exception: com.amazonaws.ivs.player.PlayerException) {
                    activity.ivsPlayer?.removeListener(this)
                    if (pendingPlaybackListener === this) {
                        pendingPlaybackListener = null
                    }
                }
                override fun onMetadata(type: String, data: java.nio.ByteBuffer) {}
                override fun onQualityChanged(quality: com.amazonaws.ivs.player.Quality) {}
                override fun onRebuffering() {}
                override fun onSeekCompleted(position: Long) {}
                override fun onVideoSizeChanged(width: Int, height: Int) {}
            }
            pendingPlaybackListener = listener
            activity.ivsPlayer?.addListener(listener)
        }

        activity.ivsPlayer?.load(android.net.Uri.parse(url))
        if (needsRate) {
            try {
                activity.ivsPlayer?.playbackRate = safeRate
            } catch (_: Exception) {}
        }
        if (!activity.sleepTimerManager.isPausedBySleepTimer) activity.ivsPlayer?.play()

        // Don't show seekbar in theatre mode
        if (!activity.fullscreenToggleManager.isTheatreMode) {
            binding.playerSeekBar.visibility = View.VISIBLE
        }
        binding.rewindButton.visibility = View.VISIBLE
        binding.forwardButton.visibility = View.VISIBLE
        activity.overlayControlManager.showOverlay(showControls = true)

        vodProgressHandler.removeCallbacks(vodProgressRunnable)
        vodProgressHandler.postDelayed(vodProgressRunnable, 500)
    }

    private fun fetchHlsStartTime(masterUrl: String): Long? {
        try {
            // 1. Fetch Master Playlist
            val masterContent = java.net.URL(masterUrl).readText()

            // 2. Find Variant (assuming first stream)
            // Look for lines not starting with #
            val lines = masterContent.lines()
            var variantUrl: String? = null

            for (line in lines) {
                if (line.isNotBlank() && !line.startsWith("#")) {
                    variantUrl = line.trim()
                    break
                }
            }

            if (variantUrl == null) return null

            // Resolve relative URL
            // If variantUrl starts with http, it's absolute. Else relative to master.
            val finalVariantUrl = if (variantUrl.startsWith("http")) {
                variantUrl
            } else {
                val base = masterUrl.substringBeforeLast("/")
                "$base/$variantUrl"
            }

            // 3. Fetch Variant Playlist
            val variantContent = java.net.URL(finalVariantUrl).readText()

            // 4. Find EXT-X-PROGRAM-DATE-TIME
            // #EXT-X-PROGRAM-DATE-TIME:2025-06-13T14:12:35.054Z
            val programDatePrefix = "#EXT-X-PROGRAM-DATE-TIME:"
            val dateLine = variantContent.lines().find { it.startsWith(programDatePrefix) }

            if (dateLine != null) {
                val isoDate = dateLine.removePrefix(programDatePrefix).trim()
                // Use parser that supports Milliseconds
                return dev.xacnio.kciktv.shared.util.DateParseUtils.parseIsoDateWithMs(isoDate)
            }

        } catch (e: Exception) {
            Log.e(TAG, "IVS HLS fetch failed: ${e.message}")
        }
        return null
    }
    private fun setupWatchFullVodButton(
        vodId: String,
        offsetSeconds: Long,
        fullChannel: dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse? = null,
        clipDetails: dev.xacnio.kciktv.shared.data.model.ClipPlayDetails? = null,
        fallbackChannel: ChannelItem? = null
    ) {
         val parent = binding.infoCategoryName.parent as? android.view.ViewGroup
         if (parent != null) {
              var btn = parent.findViewWithTag<android.widget.Button>("vod_btn")
              if (btn == null) {
                   btn = android.widget.Button(activity).apply {
                       tag = "vod_btn"
                       textSize = 12f
                       setTextColor(android.graphics.Color.WHITE)
                       background = androidx.core.content.ContextCompat.getDrawable(activity, R.drawable.bg_item_ripple)
                       minHeight = 0
                       minimumHeight = 0
                       setPadding(20, 10, 20, 10)
                       layoutParams = android.widget.LinearLayout.LayoutParams(
                           android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                           android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                       ).apply { topMargin = 8 }
                   }
                   parent.addView(btn)
              }
              btn.text = activity.getString(R.string.watch_full_vod)
              btn.visibility = View.VISIBLE
              btn.setOnClickListener {
                   watchFullVod(
                       vodId = vodId,
                       offsetSeconds = offsetSeconds,
                       fullChannel = fullChannel,
                       clipDetails = clipDetails,
                       fallbackChannel = fallbackChannel
                   )
               }
         }
    }

    private fun parseTimestampMs(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val normalized = if (!trimmed.contains("T") && trimmed.contains(" ")) {
            trimmed.replace(" ", "T") + "Z"
        } else {
            trimmed
        }
        val parsed = DateParseUtils.parseIsoDate(normalized)
        return parsed.takeIf { it > 0L } ?: dev.xacnio.kciktv.shared.util.TimeUtils.parseIso8601ToMillis(trimmed)
    }

    private data class VideoWindow(
        val video: dev.xacnio.kciktv.shared.data.model.ListChannelVideo,
        val startMs: Long,
        val endMs: Long?
    )

    private fun matchClipVideoFromList(
        videos: List<dev.xacnio.kciktv.shared.data.model.ListChannelVideo>,
        vodId: String,
        offsetSeconds: Long,
        clipDetails: dev.xacnio.kciktv.shared.data.model.ClipPlayDetails?
    ): dev.xacnio.kciktv.shared.data.model.ListChannelVideo? {
        if (videos.isEmpty()) return null

        // 1. Exact UUID or livestream ID match if present
        videos.firstOrNull { it.uuid == vodId }?.let { return it }
        val clipLivestreamId = clipDetails?.livestreamId?.toLongOrNull()
        if (clipLivestreamId != null) {
            videos.firstOrNull { it.id == clipLivestreamId || it.liveStreamId == clipLivestreamId }?.let { return it }
        }

        val clipStartedMs = parseTimestampMs(clipDetails?.startedAt)
        val clipCreatedMs = parseTimestampMs(clipDetails?.createdAt) ?: parseTimestampMs(currentClip?.createdAt)
        val targetMs = clipStartedMs ?: clipCreatedMs ?: return null
        val expectedVodStartMs = if (clipStartedMs != null && offsetSeconds > 0L) {
            clipStartedMs - (offsetSeconds * 1000L)
        } else {
            targetMs
        }

        val windows = videos.mapNotNull { item ->
            val startMs = parseTimestampMs(item.startTime)
                ?: parseTimestampMs(item.createdAt)
                ?: parseTimestampMs(item.video?.createdAt)
                ?: return@mapNotNull null
            val durationMs = (item.duration ?: 0L).coerceAtLeast(0L)
            val endMs = if (durationMs > 0L) startMs + durationMs else null
            VideoWindow(item, startMs, endMs)
        }
        if (windows.isEmpty()) return null

        val toleranceMs = 60_000L
        // 2. Match video whose [start, end] window covers the clip's startedAt (or createdAt)
        val windowMatches = windows.filter { w ->
            w.endMs != null && targetMs in (w.startMs - toleranceMs)..(w.endMs + toleranceMs)
        }
        if (windowMatches.isNotEmpty()) {
            return windowMatches.minByOrNull { kotlin.math.abs(it.startMs - expectedVodStartMs) }?.video
        }

        // 3. Fallback: closest video start/createdAt to expected VOD start (preferring videos started at or before clip)
        val startedBeforeClip = windows.filter { it.startMs <= targetMs + toleranceMs }
        val candidates = if (startedBeforeClip.isNotEmpty()) startedBeforeClip else windows
        return candidates.minByOrNull { kotlin.math.abs(it.startMs - expectedVodStartMs) }?.video
    }

    private fun buildVodChannelItem(
        video: ChannelVideo,
        clipDetails: dev.xacnio.kciktv.shared.data.model.ClipPlayDetails?,
        fallbackChannel: ChannelItem?
    ): ChannelItem {
        val vChannel = video.channel
        if (vChannel != null) {
            return ChannelItem(
                id = vChannel.id?.toString() ?: fallbackChannel?.id ?: "0",
                slug = vChannel.slug ?: fallbackChannel?.slug ?: "unknown",
                username = vChannel.username ?: fallbackChannel?.username ?: "unknown",
                title = video.sessionTitle ?: "VOD",
                viewerCount = video.views ?: 0,
                thumbnailUrl = video.thumbnail?.src,
                profilePicUrl = vChannel.profilePicture ?: fallbackChannel?.profilePicUrl,
                playbackUrl = null,
                categoryName = video.categories?.firstOrNull()?.name,
                categorySlug = video.categories?.firstOrNull()?.slug,
                language = video.language
            )
        }
        val clipChannel = clipDetails?.channel
        if (clipChannel != null) {
            return ChannelItem(
                id = (clipChannel.id ?: clipDetails.channelId)?.toString() ?: fallbackChannel?.id ?: "0",
                slug = clipChannel.slug ?: fallbackChannel?.slug ?: "unknown",
                username = clipChannel.username ?: fallbackChannel?.username ?: "unknown",
                title = video.sessionTitle ?: "VOD",
                viewerCount = video.views ?: 0,
                thumbnailUrl = video.thumbnail?.src,
                profilePicUrl = clipChannel.profilePicture ?: fallbackChannel?.profilePicUrl,
                playbackUrl = null,
                categoryName = video.categories?.firstOrNull()?.name,
                categorySlug = video.categories?.firstOrNull()?.slug,
                language = video.language
            )
        }
        return fallbackChannel ?: activity.currentChannel ?: ChannelItem(
            id = "0",
            slug = "unknown",
            username = "unknown",
            title = video.sessionTitle ?: "Saved Video",
            viewerCount = video.views ?: 0,
            thumbnailUrl = video.thumbnail?.src,
            profilePicUrl = null,
            playbackUrl = null,
            categoryName = video.categories?.firstOrNull()?.name,
            categorySlug = video.categories?.firstOrNull()?.slug,
            language = video.language
        )
    }

    private fun watchFullVod(
        vodId: String,
        offsetSeconds: Long,
        fullChannel: dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse? = null,
        clipDetails: dev.xacnio.kciktv.shared.data.model.ClipPlayDetails? = null,
        fallbackChannel: ChannelItem? = null
    ) {
         activity.showLoading()
         watchFullVodJob?.cancel()
         watchFullVodJob = lifecycleScope.launch {
             val channelId = fullChannel?.id?.takeIf { it > 0L }
                 ?: clipDetails?.channelId?.takeIf { it > 0L }
                 ?: clipDetails?.channel?.id?.takeIf { it > 0L }
                 ?: fallbackChannel?.id?.toLongOrNull()?.takeIf { it > 0L }
                 ?: activity.currentChannel?.id?.toLongOrNull()?.takeIf { it > 0L }
             val slug = fullChannel?.slug?.takeIf { it.isNotBlank() }
                 ?: clipDetails?.channel?.slug?.takeIf { it.isNotBlank() }
                 ?: fallbackChannel?.slug?.takeIf { it.isNotBlank() }
                 ?: activity.currentChannel?.slug?.takeIf { it.isNotBlank() }

             var resolvedVideo: ChannelVideo? = repository.getVideo(vodId, channelId, slug).getOrNull()

             if (resolvedVideo != null && resolvedVideo.source.isNullOrBlank()) {
                 val uuid = resolvedVideo.uuid?.takeIf { it.isNotBlank() } ?: vodId
                 val resolvedUrl = repository.resolveVideoPlaybackUrl(channelId, uuid, slug)
                     .getOrNull()
                     ?.takeIf { it.isNotBlank() }
                 if (resolvedUrl != null) {
                     resolvedVideo = resolvedVideo.copy(source = resolvedUrl)
                 }
             }

             // Fallback for legacy v4 UUIDs returned by clips API: match against web.kick.com channel videos list
             if (resolvedVideo == null && !slug.isNullOrBlank()) {
                 val channelVideos = repository.getChannelVideos(slug, channelId).getOrNull().orEmpty()
                 val matched = matchClipVideoFromList(channelVideos, vodId, offsetSeconds, clipDetails)
                 if (matched != null) {
                     val matchedUuid = matched.uuid?.takeIf { it.isNotBlank() } ?: matched.id.toString()
                     val matchedChannelId = matched.channelId?.takeIf { it > 0L } ?: channelId
                     val resolvedUrl = matched.source?.takeIf { it.isNotBlank() }
                         ?: repository.resolveVideoPlaybackUrl(matchedChannelId, matchedUuid, slug)
                             .getOrNull()
                             ?.takeIf { it.isNotBlank() }
                     if (resolvedUrl != null) {
                         resolvedVideo = matched.toChannelVideo().copy(source = resolvedUrl)
                     }
                 }
             }

             if (!isActive) return@launch
             withContext(Dispatchers.Main) {
                 val video = resolvedVideo
                 if (video != null) {
                     val targetChannel = buildVodChannelItem(video, clipDetails, fallbackChannel)
                     // PlayVideo will clear and setup UI for VOD
                     playVideo(video, fullChannel ?: targetChannel, offsetSeconds * 1000L)
                 } else {
                     activity.hideLoading()
                     Toast.makeText(activity, activity.getString(R.string.video_load_failed), Toast.LENGTH_SHORT).show()
                     // Ideally allow user to stay on clip
                 }
             }
         }
    }
    /**
     * Fetches current user's identity and channel subscriber badges for the given slug.
     */
    private fun refreshChatIdentity(channelSlug: String, fullChannel: dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse? = null) {
        lifecycleScope.launch(Dispatchers.IO) {
            val token = prefs.authToken ?: return@launch
            
            // 1. Process Subscriber Badges immediately if provided in fullChannel
            if (fullChannel != null) {
                fullChannel.subscriberBadges?.let { badges ->
                    val badgeMap = badges.associate { (it.months ?: 0) to (it.badgeImage?.src ?: "") }
                    withContext(Dispatchers.Main) {
                        activity.chatUiManager.chatAdapter.setSubscriberBadges(badgeMap)
                    }
                }
            } else {
                // Fetch Chat Info for Subscriber Badges (the actual icons)
                try {
                    repository.getChatInfo(channelSlug, token).onSuccess { chatInfo ->
                        withContext(Dispatchers.Main) {
                            activity.chatUiManager.chatAdapter.setSubscriberBadges(chatInfo.subscriberBadges)
                        }
                    }.onFailure { e ->
                        Log.e(TAG, "ChatInfo fetch failed for $channelSlug: ${e.message}")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error fetching chat badges", e)
                }
            }

            // 2. Fetch User Me for Moderator/Identity info (This is unique to the user-channel relation)
            try {
                repository.getChannelUserMe(channelSlug, token).onSuccess { me ->
                    withContext(Dispatchers.Main) {
                        val badges = mutableListOf<dev.xacnio.kciktv.shared.data.model.ChatBadge>()
                        if (me.isBroadcaster == true) badges.add(dev.xacnio.kciktv.shared.data.model.ChatBadge("broadcaster", "Broadcaster", null))
                        if (me.isModerator == true) badges.add(dev.xacnio.kciktv.shared.data.model.ChatBadge("moderator", "Moderator", null))
                        if (me.isSuperAdmin == true) badges.add(dev.xacnio.kciktv.shared.data.model.ChatBadge("staff", "Staff", null))
                        if (me.subscription != null) badges.add(dev.xacnio.kciktv.shared.data.model.ChatBadge("subscriber", "Subscriber", null))
                        
                        val palette = ThemeEngine.resolve(activity, prefs)
                        val senderColorHex = ThemeEngine.toCssHex(
                            ThemeEngine.resolveChatterColor(prefs.chatColor, palette)
                        )
                        val sender = dev.xacnio.kciktv.shared.data.model.ChatSender(
                            id = prefs.userId,
                            username = prefs.username ?: "User",
                            color = senderColorHex,
                            badges = badges
                        )
                        activity.chatUiManager.setCurrentUserSender(sender)
                        val isMod = me.isModerator == true || me.isBroadcaster == true
                        activity.chatUiManager.setModeratorStatus(isMod)
                    }
                }.onFailure { e ->
                    Log.e(TAG, "Identity fetch failed for $channelSlug: ${e.message}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching user identity", e)
            }
        }
    }
}

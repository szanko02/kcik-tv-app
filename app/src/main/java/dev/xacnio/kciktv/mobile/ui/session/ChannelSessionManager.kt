/**
 * File: ChannelSessionManager.kt
 *
 * Description: Manages business logic, state, and UI interactions for Channel Session.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.session

import android.util.Log
import android.view.View
import androidx.lifecycle.lifecycleScope
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import dev.xacnio.kciktv.mobile.ui.channel.ChannelPrefetch
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import dev.xacnio.kciktv.shared.data.util.PreloadCache

class ChannelSessionManager(private val activity: MobilePlayerActivity) {

    private val TAG = "ChannelSessionManager"

    private val sessionGuard = ChannelSessionGuard()
    private var chatInitJob: Job? = null
    private var streamInfoJob: Job? = null
    private var emoteLoadJob: Job? = null

    val currentSessionGeneration: Long
        get() = sessionGuard.generation

    fun isSessionActive(generation: Long, expectedSlug: String): Boolean {
        return sessionGuard.isSessionActive(
            expectedGeneration = generation,
            expectedSlug = expectedSlug,
            currentActivityChannelSlug = activity.currentChannel?.slug,
            isLivePlayback = !activity.isVodPlaying,
            currentAuthToken = activity.prefs.authToken
        )
    }

    /**
     * Cancels all in-flight channel/chat initialization coroutines and bumps the session generation
     * so any late response from an earlier session is rejected.
     */
    fun cancelChannelInit() {
        sessionGuard.invalidate()
        chatInitJob?.cancel()
        chatInitJob = null
        activity.userMeJob?.cancel()
        activity.userMeJob = null
        streamInfoJob?.cancel()
        streamInfoJob = null
        emoteLoadJob?.cancel()
        emoteLoadJob = null
    }

    /**
     * Full reset of the live chat session: cancels initialization coroutines, bumps generation,
     * and disconnects both chat and viewer WebSockets.
     */
    fun resetChatSession() {
        cancelChannelInit()
        activity.chatConnectionManager.disconnect(invalidateSession = false)
        activity.overlayManager.disconnectViewerWebSocket()
    }

    fun reconnectForAccountSwitch() {
        val channel = activity.currentChannel
        if (channel == null || activity.isVodPlaying) {
            cancelChannelInit()
            return
        }
        val chatroomId = activity.chatStateManager.currentChatroomId
        val channelId = activity.currentChannelId
        if (chatroomId == null || channelId == null) {
            val hadInFlightInit = chatInitJob?.isActive == true
            cancelChannelInit()
            if (hadInFlightInit) {
                startChannelSession(channel)
            }
            return
        }

        val binding = activity.binding
        val prefs = activity.prefs
        val state = activity.chatStateManager
        val expectedSlug = channel.slug

        resetChatSession()
        val sessionGeneration = sessionGuard.nextSession(expectedSlug, prefs.authToken)

        // Reset slow mode for the new account (old account's send time is irrelevant)
        state.lastMessageSentMillis = 0
        state.stopSlowModeCountdown()

        // Reconnect chat and viewer WebSockets with the new account's token
        activity.chatConnectionManager.connectToChat(
            token = prefs.authToken ?: "",
            chatroomId = chatroomId,
            channelId = channelId,
            livestreamId = channel.livestreamId,
            expectedSessionGeneration = sessionGeneration,
            expectedChannelSlug = expectedSlug
        )
        activity.startViewerWebSocket(channelId.toString(), expectedSlug, channel.livestreamId?.toString())

        // Fetch /me in background to update mod/subscription/ban status
        val token = prefs.authToken
        if (prefs.isLoggedIn && token != null) {
            val requestOwnerKey = PreloadCache.accountOwnerKey(prefs.userId, prefs.username, token)
            activity.isCheckingBanStatus = true
            activity.runOnUiThread {
                if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread
                activity.updateChatLoginState()
            }
            activity.userMeJob = activity.lifecycleScope.launch {
                try {
                    val meResult = activity.repository.getChannelUserMe(expectedSlug, token)
                    meResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                    currentCoroutineContext().ensureActive()
                    if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != token) {
                        return@launch
                    }
                    meResult.onSuccess { me ->
                        if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != token) {
                            return@onSuccess
                        }
                        val isFollowingMe = me.isFollowing == true
                        activity.currentIsFollowing = isFollowingMe
                        activity.isChannelOwner = me.isBroadcaster == true
                        activity.isModeratorOrOwner = me.isModerator == true || activity.isChannelOwner
                        activity.isSubscribedToCurrentChannel = me.subscription != null || activity.isChannelOwner

                        state.isModeratorOrOwner = activity.isModeratorOrOwner
                        state.isChannelOwner = activity.isChannelOwner
                        state.isSubscribedToCurrentChannel = activity.isSubscribedToCurrentChannel
                        state.isFollowingCurrentChannel = isFollowingMe
                        state.followingSince = me.followingSince

                        val banInfo = me.banned
                        activity.isBannedFromCurrentChannel = banInfo != null
                        activity.isPermanentBan = banInfo?.permanent == true
                        activity.timeoutExpirationMillis = activity.parseIsoDate(banInfo?.expiresAt)
                        state.setBanStatus(activity.isBannedFromCurrentChannel, activity.isPermanentBan, activity.timeoutExpirationMillis)
                        state.isCheckingBanStatus = false
                        activity.isCheckingBanStatus = false

                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != token) {
                                return@runOnUiThread
                            }
                            activity.infoPanelManager.updateFollowButtonState(
                                channelSlug = expectedSlug,
                                isFollowing = isFollowingMe,
                                ownerKey = requestOwnerKey
                            )
                            val isMod = activity.isModeratorOrOwner && prefs.isLoggedIn
                            binding.modMenuButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            binding.rewardQueueButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            binding.activityFeedButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            binding.modLogButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            if (isMod) {
                                val slug = activity.currentChannel?.slug ?: ""
                                if (slug.isNotEmpty()) {
                                    activity.activityFeedManager.prefetch(slug)
                                    activity.rewardQueueManager.prefetchData()
                                    activity.modLogManager.prefetch()
                                }
                            }
                            activity.updateChatLoginState()
                            activity.updateQuickEmoteBar()
                            activity.updateChatroomHint(activity.currentChatroom)
                        }
                    }.onFailure {
                        if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != token) {
                            return@onFailure
                        }
                        state.isCheckingBanStatus = false
                        activity.isCheckingBanStatus = false
                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != token) {
                                return@runOnUiThread
                            }
                            activity.updateChatLoginState()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to fetch /me after account switch", e)
                    if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != token) {
                        return@launch
                    }
                    state.isCheckingBanStatus = false
                    activity.isCheckingBanStatus = false
                    activity.runOnUiThread {
                        if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != token) {
                            return@runOnUiThread
                        }
                        activity.updateChatLoginState()
                    }
                }
            }
        } else {
            activity.runOnUiThread {
                if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread
                activity.updateChatLoginState()
            }
        }

        // Reload emotes silently (no shimmer, no message clear)
        emoteLoadJob?.cancel()
        emoteLoadJob = activity.lifecycleScope.launch {
            if (!isSessionActive(sessionGeneration, expectedSlug)) return@launch
            activity.emotePanelManager.loadChannelEmotes(expectedSlug)
        }
    }

    internal fun startChannelSession(channel: ChannelItem, prefetch: ChannelPrefetch? = null) {
        val binding = activity.binding
        val prefs = activity.prefs
        val state = activity.chatStateManager
        val expectedSlug = channel.slug

        // Public channel details survive an account switch. Account-bound results do not.
        val owned = prefetch?.forSession(expectedSlug, prefs.authToken, prefs.userId, prefs.username)
        val capturedUserMeDeferred = owned?.userMe
        val capturedChatInfoDeferred = owned?.chatInfo

        // Cancel in-flight init jobs, invalidate old generation, and disconnect old chat
        resetChatSession()
        val sessionGeneration = sessionGuard.nextSession(expectedSlug, prefs.authToken)
        activity.chatUiManager.reset()
        // Messages cleared in reset(), redundant clear removed

        // Clear any previous chat error
        activity.currentChatErrorMessage = null
        binding.chatErrorContainer.visibility = View.GONE

        // Reset ChatStateManager and channel ID for new channel (clears chatroom, user state, etc.)
        activity.currentChannelId = null
        state.resetForNewChannel()
        // Activity-level poll field
        activity.currentPoll = null
        activity.overlayManager.resetForNewChannel()
        activity.rewardQueueManager.resetForChannel(expectedSlug)
        activity.activityFeedManager.resetCache()
        activity.modLogManager.resetCache()

        // Clear stale emote categories immediately so the quick bar shows shimmer
        // (not the previous channel's emotes) while the new session loads
        activity.emotePanelManager.resetForNewChannel()
        activity.quickEmoteBarManager.showLoadingState()

        binding.pinnedMessageContainer.visibility = View.GONE
        binding.pollContainer.visibility = View.GONE
        binding.predictionContainer.visibility = View.GONE
        binding.restorePinnedMessage.visibility = View.GONE
        binding.restorePoll.visibility = View.GONE
        activity.updateChatOverlayState()

        // Show Loading Bar
        binding.chatShimmer.root.visibility = View.VISIBLE
        binding.chatRecyclerView.visibility = View.GONE
        binding.emptyChatText.visibility = View.GONE

        // Reset mod/ban state and hide mod UI immediately for the new channel
        activity.isModeratorOrOwner = false
        activity.isChannelOwner = false
        activity.isBannedFromCurrentChannel = false
        binding.modMenuButton.visibility = View.GONE
        binding.rewardQueueButton.visibility = View.GONE
        binding.activityFeedButton.visibility = View.GONE
        binding.modLogButton.visibility = View.GONE
        binding.chatBannedOverlay.visibility = View.GONE

        // Fire /me immediately, parallel to getChatInfo — only needs channel slug
        activity.isCheckingBanStatus = prefs.isLoggedIn && prefs.authToken != null
        activity.updateChatLoginState()
        if (prefs.isLoggedIn && prefs.authToken != null) {
            val meToken = prefs.authToken!!
            val meOwnerKey = PreloadCache.accountOwnerKey(prefs.userId, prefs.username, meToken)
            activity.userMeJob = activity.lifecycleScope.launch {
                try {
                    val meResult = capturedUserMeDeferred?.await()
                        ?: activity.repository.getChannelUserMe(expectedSlug, meToken)
                    meResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                    currentCoroutineContext().ensureActive()
                    if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != meToken) {
                        return@launch
                    }
                    meResult.onSuccess { me ->
                        if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != meToken) {
                            return@onSuccess
                        }
                        val isFollowingMe = me.isFollowing == true
                        activity.currentIsFollowing = isFollowingMe
                        activity.isChannelOwner = me.isBroadcaster == true
                        activity.isModeratorOrOwner = me.isModerator == true || activity.isChannelOwner
                        activity.isSubscribedToCurrentChannel = me.subscription != null || activity.isChannelOwner

                        state.isModeratorOrOwner = activity.isModeratorOrOwner
                        state.isChannelOwner = activity.isChannelOwner
                        state.isSubscribedToCurrentChannel = activity.isSubscribedToCurrentChannel
                        state.isFollowingCurrentChannel = isFollowingMe
                        state.followingSince = me.followingSince

                        activity.quickEmoteBarManager.updateSubscriptionStatus(activity.isSubscribedToCurrentChannel)

                        val banInfo = me.banned
                        activity.isBannedFromCurrentChannel = banInfo != null
                        activity.isPermanentBan = banInfo?.permanent == true
                        activity.timeoutExpirationMillis = activity.parseIsoDate(banInfo?.expiresAt)

                        state.setBanStatus(activity.isBannedFromCurrentChannel, activity.isPermanentBan, activity.timeoutExpirationMillis)
                        state.isCheckingBanStatus = false
                        activity.isCheckingBanStatus = false

                        if (activity.isBannedFromCurrentChannel) {
                            activity.addSystemMessage(
                                activity.getString(if (activity.isPermanentBan) R.string.chat_error_banned else R.string.chat_timed_out_overlay),
                                R.drawable.ic_block
                            )
                        }

                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != meToken) {
                                return@runOnUiThread
                            }
                            activity.infoPanelManager.updateFollowButtonState(
                                channelSlug = expectedSlug,
                                isFollowing = isFollowingMe,
                                ownerKey = meOwnerKey
                            )
                            val isMod = activity.isModeratorOrOwner && prefs.isLoggedIn
                            binding.modMenuButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            binding.rewardQueueButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            binding.activityFeedButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            binding.modLogButton.visibility = if (isMod) View.VISIBLE else View.GONE
                            if (isMod) {
                                activity.activityFeedManager.prefetch(expectedSlug)
                                activity.rewardQueueManager.prefetchData()
                                activity.modLogManager.prefetch()
                            }
                            state.currentPrediction?.let { activity.overlayManager.updatePredictionUI(it) }
                            activity.updateChatLoginState()
                            activity.updateQuickEmoteBar()
                            activity.updateChatroomHint(activity.currentChatroom)
                            val cels = me.celebrations ?: emptyList()
                            if (cels.isNotEmpty()) {
                                activity.chatUiManager.handleCelebrations(cels, expectedSlug)
                            }
                        }
                    }.onFailure { e ->
                        Log.e(TAG, "Failed to fetch channel users/me for status", e)
                        if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != meToken) {
                            return@onFailure
                        }
                        state.isCheckingBanStatus = false
                        activity.isCheckingBanStatus = false
                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != meToken) {
                                return@runOnUiThread
                            }
                            activity.updateChatLoginState()
                        }
                    }
                } catch (e: CancellationException) {
                    capturedUserMeDeferred?.cancel()
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Error initiating user/me check", e)
                    if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != meToken) {
                        return@launch
                    }
                    state.isCheckingBanStatus = false
                    activity.isCheckingBanStatus = false
                    activity.runOnUiThread {
                        if (!isSessionActive(sessionGeneration, expectedSlug) || prefs.authToken != meToken) {
                            return@runOnUiThread
                        }
                        activity.updateChatLoginState()
                    }
                }
            }
        } else {
            capturedUserMeDeferred?.cancel()
        }

        val initAuthToken = prefs.authToken
        chatInitJob = activity.lifecycleScope.launch {
            try {
                sessionGuard.runGuardedChatInit(
                    expectedGeneration = sessionGeneration,
                    expectedSlug = expectedSlug,
                    currentActivitySlug = { activity.currentChannel?.slug },
                    isLivePlayback = { !activity.isVodPlaying },
                    currentAuthToken = { activity.prefs.authToken },
                    fetchChatInfo = {
                        capturedChatInfoDeferred?.await()
                            ?: activity.repository.getChatInfo(expectedSlug, initAuthToken)
                    },
                    channelIdOf = { it.channelId },
                    onChatInfoLoaded = { chatInfo ->
                        // The room ID returned with chatInfo is authoritative for this session.
                        // Install it before the optional settings request can delay or fail.
                        state.bindChatroomForCurrentSession(
                            chatroom = chatInfo.chatroomInfo,
                            chatroomId = chatInfo.chatroomId
                        )
                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread
                            activity.updateChatroomHint(state.currentChatroom)
                        }
                        state.subscriberBadges = chatInfo.subscriberBadges
                        activity.sentMessageRefs.clear() // Clear queue on channel change

                        // Update numeric channel ID for emote locking logic
                        val channelIdLong = chatInfo.channelId
                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread
                            // Show Quick Emote Shimmer (only for logged in users when enabled)
                            activity.quickEmoteBarManager.showLoadingState()
                            activity.emotePanelManager.updateCurrentChannelId(channelIdLong)
                            activity.quickEmoteBarManager.updateCurrentChannelId(channelIdLong)
                        }
                    },
                    fetchChatSettings = { channelId ->
                        activity.repository.getChatSettings(channelId)
                    },
                    onChatSettingsLoaded = { chatInfo, settings ->
                        state.chatSettings = settings
                        val current = chatInfo.chatroomInfo
                        val patched = current?.copy(
                            slowMode = settings.slowMode?.enabled,
                            slowModeInterval = settings.slowMode?.durationSeconds,
                            followersMode = settings.followersOnlyMode?.enabled,
                            followersMinDuration = settings.followersOnlyMode
                                ?.durationSeconds?.let { (it / 60).coerceAtLeast(0) },
                            subscribersMode = settings.subscribersOnlyMode?.enabled,
                            emotesMode = settings.emotesOnlyMode?.enabled
                        )
                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread
                            if (patched != null && patched.id == state.currentChatroomId) {
                                state.updateChatroom(patched)
                                activity.updateChatroomHint(patched)
                            }
                        }
                    },
                    onChatSettingsError = { e ->
                        Log.w(TAG, "Chat settings fetch failed", e)
                    },
                    onSessionReady = { chatInfo ->
                        // Update uptime from chatInfo if available
                        chatInfo.startTimeMillis?.let {
                            activity.playbackStatusManager.streamCreatedAtMillis = it
                            activity.playbackStatusManager.updateUptimeDisplay()
                        }

                        // Follow status from chatInfo (used for updateContextualChannelInfo below);
                        // authoritative value comes from the parallel /me call via activity.currentIsFollowing
                        val isFollowing = chatInfo.isFollowing

                        // If offline and owner, fetch fresh metadata from stream-info API
                        if (!channel.isLive && activity.isChannelOwner) {
                            streamInfoJob?.cancel()
                            streamInfoJob = activity.lifecycleScope.launch {
                                try {
                                    val infoResult = activity.repository.getStreamInfo(expectedSlug, prefs.authToken)
                                    infoResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                                    currentCoroutineContext().ensureActive()
                                    if (!isSessionActive(sessionGeneration, expectedSlug)) return@launch
                                    infoResult.onSuccess { info ->
                                        activity.runOnUiThread {
                                            if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread
                                            val index = activity.allChannels.indexOfFirst { it.slug == expectedSlug }
                                            if (index != -1) {
                                                val old = activity.allChannels[index]
                                                activity.allChannels[index] = old.copy(
                                                    title = info.streamTitle ?: old.title,
                                                    categoryName = info.category?.name ?: old.categoryName,
                                                    categorySlug = info.category?.slug ?: old.categorySlug,
                                                    categoryId = info.category?.id ?: old.categoryId
                                                )
                                                // Update the main UI fields if this is still the current channel
                                                if (activity.currentChannelIndex == index) {
                                                    binding.infoStreamTitle.text = activity.allChannels[index].title
                                                    binding.infoCategoryName.text = activity.allChannels[index].categoryName ?: activity.getString(R.string.off)
                                                }
                                            }
                                        }
                                    }.onFailure { e ->
                                        Log.e(TAG, "Failed to fetch offline stream info in connectToChat", e)
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.e(TAG, "Failed to fetch offline stream info in connectToChat", e)
                                }
                            }
                        }

                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread
                            activity.channelUiManager.updateContextualChannelInfo(
                                channel.username,
                                chatInfo.verified,
                                chatInfo.followersCount,
                                isFollowing,
                                channelSlug = expectedSlug,
                                expectedSessionGeneration = sessionGeneration
                            )
                        }

                        // Load emotes for this channel
                        emoteLoadJob?.cancel()
                        emoteLoadJob = activity.lifecycleScope.launch {
                            if (!isSessionActive(sessionGeneration, expectedSlug)) return@launch
                            activity.emotePanelManager.loadChannelEmotes(expectedSlug)
                        }

                        activity.runOnUiThread {
                            if (!isSessionActive(sessionGeneration, expectedSlug)) return@runOnUiThread

                            // Check subscription status and fetch user identity if logged in
                            // Load chat identity using manager
                            activity.currentChannelId = chatInfo.channelId
                            activity.chatIdentityManager.fetchChatIdentity(chatInfo.channelId)

                            // Reset disconnection state for new channel - don't show messages on first connect
                            activity.chatWasDisconnected = false

                            // Start buffering via Manager
                            activity.chatUiManager.startFlushing()

                            Log.d(TAG, "Initiating chat connection: chatroom=${chatInfo.chatroomId}, channel=${chatInfo.channelId}")
                            activity.chatConnectionManager.connectToChat(
                                token = prefs.authToken ?: "",
                                chatroomId = chatInfo.chatroomId,
                                channelId = chatInfo.channelId,
                                livestreamId = channel.livestreamId,
                                expectedSessionGeneration = sessionGeneration,
                                expectedChannelSlug = expectedSlug
                            )

                            activity.chatAdapter.setSubscriberBadges(state.subscriberBadges)

                            // Load chat history using manager
                            activity.chatUiManager.loadChatHistory(chatInfo.channelId)

                            // Fetch Loyalty Points and Pinned Gifts
                            activity.fetchLoyaltyPoints()
                            activity.overlayManager.fetchPinnedGifts(chatInfo.channelId)

                            // Start Viewer WebSocket
                            activity.startViewerWebSocket(chatInfo.channelId.toString(), expectedSlug, channel.livestreamId?.toString())
                        }
                    }
                )
            } catch (e: CancellationException) {
                capturedChatInfoDeferred?.cancel()
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect to chat", e)
            }
        }
    }
}

/**
 * Pure-Kotlin monotonic session guard for live channel chat initialization.
 * Tracks generation + active channel slug (+ optional auth token) so delayed responses
 * from an earlier channel, account, or A -> B -> A transition can never mutate state
 * or reconnect sockets over the current session.
 */
internal class ChannelSessionGuard {
    private val generationCounter = AtomicLong(0L)

    val generation: Long
        get() = generationCounter.get()

    @Volatile
    var activeChannelSlug: String? = null
        private set

    @Volatile
    var activeAuthToken: String? = null
        private set

    @Synchronized
    fun nextSession(channelSlug: String, authToken: String? = null): Long {
        activeChannelSlug = normalizeSlug(channelSlug)
        activeAuthToken = authToken
        return generationCounter.incrementAndGet()
    }

    @Synchronized
    fun invalidate(): Long {
        activeChannelSlug = null
        activeAuthToken = null
        return generationCounter.incrementAndGet()
    }

    @Synchronized
    fun isSessionActive(
        expectedGeneration: Long,
        expectedSlug: String,
        currentActivityChannelSlug: String?,
        isLivePlayback: Boolean = true,
        currentAuthToken: String? = activeAuthToken
    ): Boolean {
        if (!isLivePlayback) return false
        if (expectedGeneration <= 0L || expectedGeneration != generationCounter.get()) return false
        val normalizedExpected = normalizeSlug(expectedSlug) ?: return false
        val activeSlug = activeChannelSlug ?: return false
        if (!activeSlug.equals(normalizedExpected, ignoreCase = true)) return false
        val currentSlug = normalizeSlug(currentActivityChannelSlug) ?: return false
        if (!currentSlug.equals(normalizedExpected, ignoreCase = true)) return false
        if (currentAuthToken != activeAuthToken) return false
        return true
    }

    companion object {
        private fun normalizeSlug(slug: String?): String? =
            slug?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)
    }
}

/**
 * Runs the channel chat initialization pipeline (chat info -> chat settings -> ready)
 * checking coroutine cancellation and [ChannelSessionGuard.isSessionActive] after every
 * suspension point, before any state mutation, socket connect, or chat history start.
 */
internal suspend fun <ChatInfoT, SettingsT> ChannelSessionGuard.runGuardedChatInit(
    expectedGeneration: Long,
    expectedSlug: String,
    currentActivitySlug: () -> String?,
    isLivePlayback: () -> Boolean = { true },
    currentAuthToken: () -> String? = { activeAuthToken },
    fetchChatInfo: suspend () -> Result<ChatInfoT>,
    channelIdOf: (ChatInfoT) -> Long,
    onChatInfoLoaded: (ChatInfoT) -> Unit,
    fetchChatSettings: suspend (Long) -> Result<SettingsT>,
    onChatSettingsLoaded: (ChatInfoT, SettingsT) -> Unit,
    onChatSettingsError: (Exception) -> Unit = {},
    onSessionReady: (ChatInfoT) -> Unit
): Boolean {
    fun activeNow(): Boolean = isSessionActive(
        expectedGeneration = expectedGeneration,
        expectedSlug = expectedSlug,
        currentActivityChannelSlug = currentActivitySlug(),
        isLivePlayback = isLivePlayback(),
        currentAuthToken = currentAuthToken()
    )

    currentCoroutineContext().ensureActive()
    if (!activeNow()) return false

    val chatInfoResult = fetchChatInfo()
    chatInfoResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
    currentCoroutineContext().ensureActive()
    if (!activeNow()) return false

    val chatInfo = chatInfoResult.getOrNull() ?: return false
    onChatInfoLoaded(chatInfo)

    val channelId = channelIdOf(chatInfo)
    if (channelId > 0L) {
        try {
            val settingsResult = fetchChatSettings(channelId)
            settingsResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            currentCoroutineContext().ensureActive()
            if (!activeNow()) return false

            settingsResult.onSuccess { settings ->
                if (!activeNow()) return false
                onChatSettingsLoaded(chatInfo, settings)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onChatSettingsError(e)
            currentCoroutineContext().ensureActive()
            if (!activeNow()) return false
        }
    }

    currentCoroutineContext().ensureActive()
    if (!activeNow()) return false

    onSessionReady(chatInfo)
    return true
}

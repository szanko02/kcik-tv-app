/**
 * File: ChannelLoadManager.kt
 *
 * Description: Facilitates the loading of channel data by slug. It interfaces with the repository
 * to fetch channel details, converts the response into a usable domain model, and initiates the
 * channel playback or profile view upon successful data retrieval.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.channel

import android.util.Log
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.lifecycle.lifecycleScope
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ChannelUserMeResponse
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ChannelLoadManager(private val activity: MobilePlayerActivity) {

    private var activeLoadJob: Job? = null
    private val prefs get() = activity.prefs
    private val repository get() = activity.repository

    companion object {
        private const val TAG = "ChannelLoadManager"
    }

    internal fun cancelPendingLoads() {
        activeLoadJob?.cancel()
        activeLoadJob = null
    }

    fun loadChannelBySlug(slug: String) {
        val token = prefs.authToken
        val request = ChannelLoadRequest(
            activity.beginContentSelection(), slug, token, prefs.userId, prefs.username
        )
        val job = activity.lifecycleScope.launch(start = CoroutineStart.LAZY) {
            activity.showLoading()
            // Both requests are children of this selection until handed to its chat session.
            val prefetch = ChannelPrefetch(
                request,
                chatInfo = async { repository.getChatInfo(slug, token) },
                userMe = if (prefs.isLoggedIn && token != null) {
                    async { repository.getChannelUserMe(slug, token) }
                } else null
            )
            val result = repository.getChannelDetails(slug)
            if (!isActive || !request.isSelectionCurrent(activity.contentSelectionGeneration) ||
                activity.isFinishing || activity.isDestroyed
            ) {
                prefetch.cancel()
                return@launch
            }

            // playChannel starts the selected content synchronously on the main thread.
            activeLoadJob = null
            val channelDetail = result.getOrElse {
                prefetch.cancel()
                activity.hideLoading()
                AppToast.makeText(
                    activity, activity.getString(R.string.channel_not_found, slug), Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val newChannel = ChannelItem(
                id = (channelDetail.id ?: 0L).toString(),
                slug = channelDetail.slug ?: slug,
                username = channelDetail.user?.username ?: slug,
                title = channelDetail.livestream?.sessionTitle ?: "",
                categoryName = channelDetail.livestream?.categories?.firstOrNull()?.name,
                categorySlug = channelDetail.livestream?.categories?.firstOrNull()?.slug,
                viewerCount = channelDetail.livestream?.viewerCount ?: 0,
                isLive = channelDetail.livestream != null,
                profilePicUrl = channelDetail.user?.profilePic,
                thumbnailUrl = channelDetail.livestream?.thumbnail?.url,
                playbackUrl = channelDetail.playbackUrl,
                language = null
            )
            activity.isSubscriptionEnabled = channelDetail.subscriptionEnabled == true
            activity.playChannel(newChannel, prefetch = prefetch)
        }
        activeLoadJob = job
        job.start()
    }

    /**
     * Replays the current channel.
     */
    fun playCurrentChannel() {
        activity.currentChannel?.let {
            activity.playChannel(it)
        }
    }

    /**
     * Fetches bans for the current channel.
     */
    fun fetchCurrentChannelBans(slug: String) {
        val token = prefs.authToken ?: return
        activity.lifecycleScope.launch {
            repository.getBans(slug, token).onSuccess { bans ->
                activity.currentChannelBans = bans
            }.onFailure {
                Log.e(TAG, "Failed to fetch bans for $slug")
                activity.currentChannelBans = emptyList()
            }
        }
    }
}

internal class ChannelLoadRequest(
    private val selectionGeneration: Long,
    private val slug: String,
    private val authToken: String?,
    private val userId: Long,
    private val username: String?
) {
    fun isSelectionCurrent(currentGeneration: Long) = selectionGeneration == currentGeneration

    fun canUsePrefetch(currentSlug: String, token: String?, id: Long, name: String?): Boolean =
        slug.equals(currentSlug, ignoreCase = true) && authToken == token && userId == id && username == name
}

internal class ChannelPrefetch(
    private val request: ChannelLoadRequest,
    val chatInfo: Deferred<Result<ChannelRepository.ChatInfo>>,
    val userMe: Deferred<Result<ChannelUserMeResponse>>?
) {
    fun forSession(slug: String, token: String?, userId: Long, username: String?): ChannelPrefetch? {
        if (request.canUsePrefetch(slug, token, userId, username)) return this
        cancel()
        return null
    }

    fun cancel() {
        chatInfo.cancel()
        userMe?.cancel()
    }
}

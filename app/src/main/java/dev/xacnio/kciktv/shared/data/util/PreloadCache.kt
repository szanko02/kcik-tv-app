/**
 * File: PreloadCache.kt
 *
 * Description: Implementation of Preload Cache functionality.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.data.util

import dev.xacnio.kciktv.shared.data.model.TopCategory
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.repository.ChannelListData
import java.security.MessageDigest
import java.util.Locale

/**
 * Static cache for preloading data during splash screen.
 * This helps eliminate shimmer/loading delay when entering the main activity.
 */
object PreloadCache {
    var categories: List<TopCategory>? = null
    var featuredStreams: ChannelListData? = null
    var followingStreams: List<ChannelItem>? = null
        set(value) {
            field = value
            followingStreamsOwner = null
        }
    @Volatile var followingStreamsNextCursor: String? = null
    @Volatile var followingStreamsOwner: String? = null
        private set
    var isAuthValid: Boolean? = null

    /**
     * Cross-tab cache: whenever the home page or following tab fetches followed channels it writes
     * the full channel list here alongside its account owner key. The following tab reads it via
     * [getFollowingStreamsForTabForOwner] on first open to show data instantly, then refreshes in
     * the background. Unlike [followingStreams] this is NOT cleared after consumption — it stays
     * until a newer fetch overwrites it or an account change occurs.
     */
    @Volatile var followingStreamsForTab: List<ChannelItem>? = null
        set(value) {
            field = value
            followingStreamsForTabOwner = null
        }
    @Volatile var followingStreamsForTabOwner: String? = null
        private set

    fun accountOwnerKey(userId: Long, username: String?, authToken: String? = null): String? {
        if (userId > 0L) return "id:$userId"
        val cleanUser = username?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (cleanUser != null) return "user:$cleanUser"
        val cleanToken = authToken?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanToken != null) return "tok:${sha256Prefix(cleanToken)}"
        return null
    }

    @Synchronized
    fun setFollowingStreams(
        channels: List<ChannelItem>?,
        nextCursor: String?,
        ownerKey: String?
    ) {
        followingStreams = channels
        followingStreamsNextCursor = nextCursor
        followingStreamsOwner = if (channels != null && !ownerKey.isNullOrBlank()) ownerKey else null
    }

    @Synchronized
    fun getFollowingStreamsForOwner(ownerKey: String?): List<ChannelItem>? {
        if (ownerKey.isNullOrBlank()) return null
        if (followingStreamsOwner != ownerKey) return null
        return followingStreams
    }

    @Synchronized
    fun setFollowingStreamsForTab(channels: List<ChannelItem>?, ownerKey: String?) {
        followingStreamsForTab = channels
        followingStreamsForTabOwner = if (channels != null && !ownerKey.isNullOrBlank()) ownerKey else null
    }

    @Synchronized
    fun getFollowingStreamsForTabForOwner(ownerKey: String?): List<ChannelItem>? {
        if (ownerKey.isNullOrBlank()) return null
        if (followingStreamsForTabOwner != ownerKey) return null
        return followingStreamsForTab
    }

    /**
     * Clears both handoff and cross-tab following caches and their owner metadata.
     * Must be called whenever the active account changes or signs out.
     */
    @Synchronized
    fun clearFollowing() {
        followingStreams = null
        followingStreamsNextCursor = null
        followingStreamsOwner = null
        followingStreamsForTab = null
        followingStreamsForTabOwner = null
    }

    /**
     * Clear cache after consumption to ensure fresh data on next refresh.
     */
    @Synchronized
    fun clear() {
        categories = null
        featuredStreams = null
        followingStreams = null
        followingStreamsNextCursor = null
        followingStreamsOwner = null
        isAuthValid = null
        // followingStreamsForTab is intentionally NOT cleared here — it persists for the
        // lifetime of the session (per owner) so the following tab always has a warm start.
    }

    private fun sha256Prefix(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val b = digest[i].toInt() and 0xFF
            if (b < 0x10) sb.append('0')
            sb.append(Integer.toHexString(b))
        }
        return sb.toString()
    }
}

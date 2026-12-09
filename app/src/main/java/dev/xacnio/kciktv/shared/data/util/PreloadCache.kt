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

/**
 * Static cache for preloading data during splash screen.
 * This helps eliminate shimmer/loading delay when entering the main activity.
 */
object PreloadCache {
    private const val HANDOFF_TTL_MS = 15_000L

    @Volatile
    private var handoffUpdatedAtMs: Long = 0L

    var categories: List<TopCategory>? = null
        set(value) {
            field = value
            if (value != null) handoffUpdatedAtMs = System.currentTimeMillis()
        }
    var featuredStreams: ChannelListData? = null
        set(value) {
            field = value
            if (value != null) handoffUpdatedAtMs = System.currentTimeMillis()
        }
    var followingStreams: List<ChannelItem>? = null
        set(value) {
            field = value
            if (value != null) handoffUpdatedAtMs = System.currentTimeMillis()
        }
    @Volatile var followingStreamsNextCursor: String? = null
    var isAuthValid: Boolean? = null

    /**
     * Cross-tab cache: whenever the home page fetches the followed live streams it writes
     * the full channel list here. The following tab reads it on first open to show data
     * instantly, then refreshes in the background. Unlike [followingStreams] this is NOT
     * cleared after consumption — it stays until a newer fetch overwrites it, giving the
     * following tab a warm start on every visit during the session.
     */
    @Volatile var followingStreamsForTab: List<ChannelItem>? = null

    /**
     * Clear cache after consumption to ensure fresh data on next refresh.
     */
    fun clear() {
        categories = null
        featuredStreams = null
        followingStreams = null
        followingStreamsNextCursor = null
        isAuthValid = null
        handoffUpdatedAtMs = 0L
        // followingStreamsForTab is intentionally NOT cleared here — it persists for the
        // lifetime of the session so the following tab always has a warm start.
    }

    /**
     * Releases session-cached lists under memory pressure (and drops stale >15s handoff data).
     */
    fun trimMemory(nowMs: Long = System.currentTimeMillis()) {
        followingStreamsForTab = null
        val updatedAt = handoffUpdatedAtMs
        if (updatedAt > 0L && nowMs - updatedAt > HANDOFF_TTL_MS) {
            clear()
        }
    }
}

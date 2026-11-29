/**
 * File: LiveStreamNotificationPolicy.kt
 *
 * Description: Pure-Kotlin deduplication and mute-filtering policy for followed
 * live stream notifications. Free of Android runtime dependencies so JVM unit tests
 * can verify all state transitions directly.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.worker

import java.util.Locale

data class LiveChannelSnapshot(
    val slug: String,
    val username: String,
    val title: String,
    val categoryName: String?,
    val livestreamId: Long?
)

data class DiffResult(
    val toNotify: List<LiveChannelSnapshot>,
    val nextNotifiedKeys: Set<String>
)

object LiveStreamNotificationPolicy {
    private const val FALLBACK_LIVE_SUFFIX = "live"

    fun sessionKey(slug: String, livestreamId: Long?): String {
        val normalizedSlug = slug.trim().lowercase(Locale.ROOT)
        return "$normalizedSlug:${livestreamId ?: FALLBACK_LIVE_SUFFIX}"
    }

    fun seedKeys(liveChannels: List<LiveChannelSnapshot>): Set<String> {
        val keys = LinkedHashSet<String>(liveChannels.size)
        for (channel in liveChannels) {
            if (channel.slug.isBlank()) continue
            keys.add(sessionKey(channel.slug, channel.livestreamId))
        }
        return keys
    }

    fun diffNewlyLive(
        liveChannels: List<LiveChannelSnapshot>,
        previouslyNotifiedKeys: Set<String>,
        mutedSlugs: Set<String>
    ): DiffResult {
        val normalizedMuted = mutedSlugs
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

        val normalizedPrevKeys = previouslyNotifiedKeys
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

        val nextNotifiedKeys = LinkedHashSet<String>(liveChannels.size)
        val toNotify = ArrayList<LiveChannelSnapshot>()
        val seenNotifyKeys = HashSet<String>()

        for (channel in liveChannels) {
            val normalizedSlug = channel.slug.trim().lowercase(Locale.ROOT)
            if (normalizedSlug.isEmpty()) continue

            val key = sessionKey(normalizedSlug, channel.livestreamId)
            nextNotifiedKeys.add(key)

            if (normalizedSlug in normalizedMuted) continue

            val alreadyNotified = if (channel.livestreamId == null) {
                val fallbackKey = "$normalizedSlug:$FALLBACK_LIVE_SUFFIX"
                key in normalizedPrevKeys ||
                    fallbackKey in normalizedPrevKeys ||
                    normalizedPrevKeys.any { it.startsWith("$normalizedSlug:") }
            } else {
                key in normalizedPrevKeys
            }

            if (!alreadyNotified && seenNotifyKeys.add(key)) {
                toNotify.add(channel)
            }
        }

        return DiffResult(
            toNotify = toNotify,
            nextNotifiedKeys = nextNotifiedKeys
        )
    }
}

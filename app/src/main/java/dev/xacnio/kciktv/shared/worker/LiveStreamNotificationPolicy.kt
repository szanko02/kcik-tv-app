/**
 * File: LiveStreamNotificationPolicy.kt
 *
 * Description: Pure-Kotlin deduplication, mute-filtering, interval normalization,
 * battery-saver adaptation, and error-backoff policy for followed live stream
 * notifications. Free of Android runtime dependencies so JVM unit tests can
 * verify all state transitions directly.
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

enum class CheckTriggerSource(val wireValue: String) {
    MANUAL("manual"),
    ALARM("alarm"),
    PERIODIC("periodic");

    companion object {
        fun fromWireValue(raw: String?): CheckTriggerSource =
            values().firstOrNull { it.wireValue == raw } ?: PERIODIC
    }
}

enum class SkipReason {
    DISABLED,
    NOT_LOGGED_IN,
    NO_FOLLOWED_CHANNELS,
    BACKOFF_ACTIVE,
    DUPLICATE_COOLDOWN
}

data class PollDecision(
    val shouldPoll: Boolean,
    val skipReason: SkipReason? = null,
    val retryAfterMs: Long = 0L
)

object LiveStreamNotificationPolicy {
    private const val FALLBACK_LIVE_SUFFIX = "live"
    private const val MIN_DUPLICATE_SPACING_MINUTES = 2L
    private const val DUPLICATE_SPACING_NUMERATOR = 3L
    private const val DUPLICATE_SPACING_DENOMINATOR = 5L // 60% of effective interval
    private const val MAX_BACKOFF_STEPS = 8

    const val DEFAULT_INTERVAL_MINUTES = 15
    val VALID_INTERVAL_MINUTES: List<Int> = listOf(5, 10, 15, 30, 60)
    const val WORK_MANAGER_MIN_INTERVAL_MINUTES = 15
    const val MAX_BACKOFF_MINUTES = 120
    const val MILLIS_PER_MINUTE = 60_000L
    const val HAS_FOLLOWED_FALSE_TTL_MS = 24L * 60L * 60L * 1000L

    /**
     * Resolves whether the cached followed-channels flag is still valid.
     * `false` expires after [ttlMs] (or on backward clock skew) so accounts
     * that later follow channels on another device resume polling.
     */
    fun resolveHasFollowedState(
        known: Boolean,
        hasFollowed: Boolean,
        updatedAtMs: Long,
        nowMs: Long,
        ttlMs: Long = HAS_FOLLOWED_FALSE_TTL_MS
    ): Boolean? {
        if (!known) return null
        if (hasFollowed) return true
        if (updatedAtMs <= 0L) return null
        val elapsedMs = nowMs - updatedAtMs
        return if (elapsedMs in 0L..ttlMs) false else null
    }

    fun normalizeIntervalMinutes(rawMinutes: Int): Int =
        if (rawMinutes in VALID_INTERVAL_MINUTES) rawMinutes else DEFAULT_INTERVAL_MINUTES

    /**
     * When Battery Saver is active, relax sub-15-minute intervals to 15 minutes
     * so polling drops back to WorkManager's Doze-friendly periodic window.
     */
    fun effectiveIntervalMinutes(requestedMinutes: Int, isPowerSaveMode: Boolean): Int {
        val normalized = normalizeIntervalMinutes(requestedMinutes)
        return if (isPowerSaveMode && normalized < WORK_MANAGER_MIN_INTERVAL_MINUTES) {
            WORK_MANAGER_MIN_INTERVAL_MINUTES
        } else {
            normalized
        }
    }

    /**
     * True when the effective interval is shorter than WorkManager's 15-minute
     * periodic floor and therefore needs an inexact AlarmManager wakeup chain.
     */
    fun usesFastAlarm(effectiveIntervalMinutes: Int): Boolean =
        normalizeIntervalMinutes(effectiveIntervalMinutes) < WORK_MANAGER_MIN_INTERVAL_MINUTES

    /**
     * Exponential backoff for consecutive network/API errors, capped at 120 minutes.
     */
    fun backoffDelayMinutes(baseIntervalMinutes: Int, consecutiveFailures: Int): Int {
        val base = normalizeIntervalMinutes(baseIntervalMinutes).toLong()
        if (consecutiveFailures <= 0) return base.toInt()
        var delay = base
        val steps = consecutiveFailures.coerceAtMost(MAX_BACKOFF_STEPS)
        for (i in 0 until steps) {
            if (delay >= MAX_BACKOFF_MINUTES) return MAX_BACKOFF_MINUTES
            delay *= 2L
        }
        return delay.coerceAtMost(MAX_BACKOFF_MINUTES.toLong()).toInt()
    }

    fun nextBackoffUntilMs(
        nowMs: Long,
        baseIntervalMinutes: Int,
        consecutiveFailures: Int
    ): Long {
        if (consecutiveFailures <= 0) return 0L
        return nowMs + backoffDelayMinutes(baseIntervalMinutes, consecutiveFailures) * MILLIS_PER_MINUTE
    }

    /**
     * Minimum spacing between automatic polls so overlapping AlarmManager and
     * WorkManager safety-net executions never fire duplicate HTTP requests.
     */
    fun minSpacingMs(effectiveIntervalMinutes: Int): Long {
        val effectiveMs = normalizeIntervalMinutes(effectiveIntervalMinutes).toLong() * MILLIS_PER_MINUTE
        val scaled = (effectiveMs * DUPLICATE_SPACING_NUMERATOR) / DUPLICATE_SPACING_DENOMINATOR
        return scaled.coerceAtLeast(MIN_DUPLICATE_SPACING_MINUTES * MILLIS_PER_MINUTE)
    }

    /**
     * Evaluates whether a notification poll should perform a network call right now.
     * Passing `hasFollowedChannels = null` means unknown (do not suppress).
     */
    fun evaluatePoll(
        enabled: Boolean,
        isLoggedIn: Boolean,
        hasAuthToken: Boolean,
        hasFollowedChannels: Boolean?,
        triggerSource: CheckTriggerSource,
        nowMs: Long,
        lastAttemptMs: Long,
        backoffUntilMs: Long,
        effectiveIntervalMinutes: Int
    ): PollDecision {
        if (!enabled) return PollDecision(false, SkipReason.DISABLED)
        if (!isLoggedIn || !hasAuthToken) return PollDecision(false, SkipReason.NOT_LOGGED_IN)
        if (hasFollowedChannels == false) return PollDecision(false, SkipReason.NO_FOLLOWED_CHANNELS)

        if (triggerSource != CheckTriggerSource.MANUAL) {
            val maxBackoffMs = MAX_BACKOFF_MINUTES * MILLIS_PER_MINUTE
            val rawRemainingBackoff = backoffUntilMs - nowMs
            // Ignore implausibly far future values caused by backward wall-clock jumps.
            if (backoffUntilMs > 0L && rawRemainingBackoff in 1L..maxBackoffMs) {
                return PollDecision(
                    shouldPoll = false,
                    skipReason = SkipReason.BACKOFF_ACTIVE,
                    retryAfterMs = rawRemainingBackoff
                )
            }

            val elapsedSinceLastAttempt = nowMs - lastAttemptMs
            val requiredSpacing = minSpacingMs(effectiveIntervalMinutes)
            if (lastAttemptMs > 0L && elapsedSinceLastAttempt in 0L until requiredSpacing) {
                val intervalMs = normalizeIntervalMinutes(effectiveIntervalMinutes).toLong() * MILLIS_PER_MINUTE
                return PollDecision(
                    shouldPoll = false,
                    skipReason = SkipReason.DUPLICATE_COOLDOWN,
                    retryAfterMs = (intervalMs - elapsedSinceLastAttempt).coerceAtLeast(MILLIS_PER_MINUTE)
                )
            }
        }

        return PollDecision(shouldPoll = true)
    }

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

/**
 * File: SleepTimerPolicy.kt
 *
 * Description: Pure-Kotlin duration validation, elapsed-realtime deadline arithmetic,
 * action-mode normalization, and countdown formatting for the player sleep timer.
 */
package dev.xacnio.kciktv.mobile.ui.player

import java.util.Locale

object SleepTimerPolicy {

    const val ACTION_PAUSE = "pause"
    const val ACTION_CLOSE_APP = "close_app"
    val VALID_ACTION_MODES = setOf(ACTION_PAUSE, ACTION_CLOSE_APP)

    val PRESET_MINUTES = listOf(15, 30, 45, 60, 90, 120)
    const val EXTEND_MINUTES = 15
    const val MIN_DURATION_MINUTES = 1
    const val MAX_DURATION_MINUTES = 720
    const val MAX_CUSTOM_HOURS = 12
    const val MAX_CUSTOM_MINUTES = 59
    const val MILLIS_PER_MINUTE = 60_000L

    fun normalizeActionMode(raw: String?): String =
        if (raw == ACTION_CLOSE_APP) ACTION_CLOSE_APP else ACTION_PAUSE

    fun validateDurationMinutes(minutes: Int): Int? =
        if (minutes in MIN_DURATION_MINUTES..MAX_DURATION_MINUTES) minutes else null

    fun combineHoursAndMinutes(hours: Int, minutes: Int): Int? {
        if (hours < 0 || hours > MAX_CUSTOM_HOURS) return null
        if (minutes < 0 || minutes > MAX_CUSTOM_MINUTES) return null
        return validateDurationMinutes(hours * 60 + minutes)
    }

    fun computeDeadlineElapsedMs(nowElapsedMs: Long, durationMinutes: Int): Long? {
        val valid = validateDurationMinutes(durationMinutes) ?: return null
        return nowElapsedMs + valid * MILLIS_PER_MINUTE
    }

    fun computeRemainingMs(deadlineElapsedMs: Long, nowElapsedMs: Long): Long =
        (deadlineElapsedMs - nowElapsedMs).coerceAtLeast(0L)

    fun isExpired(deadlineElapsedMs: Long, nowElapsedMs: Long): Boolean =
        nowElapsedMs >= deadlineElapsedMs

    fun extendDeadlineElapsedMs(
        currentDeadlineElapsedMs: Long?,
        nowElapsedMs: Long,
        addMinutes: Int = EXTEND_MINUTES
    ): Long {
        val safeAddMinutes = validateDurationMinutes(addMinutes) ?: EXTEND_MINUTES
        val addMs = safeAddMinutes * MILLIS_PER_MINUTE
        val base = if (currentDeadlineElapsedMs != null && currentDeadlineElapsedMs > nowElapsedMs) {
            currentDeadlineElapsedMs
        } else {
            nowElapsedMs
        }
        val maxDeadline = nowElapsedMs + MAX_DURATION_MINUTES * MILLIS_PER_MINUTE
        return minOf(base + addMs, maxDeadline)
    }

    fun formatRemaining(remainingMs: Long): String {
        if (remainingMs <= 0L) return "00:00"
        val totalSeconds = (remainingMs + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun shouldAbortResumeForSleepTimer(
        isClosingAppForSleepTimer: Boolean,
        isFinishing: Boolean,
        isDestroyed: Boolean
    ): Boolean = isClosingAppForSleepTimer || isFinishing || isDestroyed

    fun shouldAutoPlayMainPlayerOnResume(
        isPlayerVisible: Boolean,
        hasStreamUrl: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean
    ): Boolean = isPlayerVisible && hasStreamUrl && !isPausedBySleepTimer && !isClosingAppForSleepTimer

    fun shouldAutoResumeFeedOnResume(
        isFeedVisible: Boolean,
        wasPausedByLifecycle: Boolean,
        isPausedBySleepTimer: Boolean,
        isClosingAppForSleepTimer: Boolean
    ): Boolean = isFeedVisible && wasPausedByLifecycle && !isPausedBySleepTimer && !isClosingAppForSleepTimer
}

/**
 * File: PlayerStallPolicy.kt
 *
 * Description: Pure-Kotlin timeout, exponential backoff, cooldown, and keep-screen-on policy
 * for prolonged buffering stalls and terminal playback states (`AUTO_RELOAD`, `stall_seconds`,
 * `SCREEN_OFF_STALLED`).
 */
package dev.xacnio.kciktv.mobile.ui.player

/**
 * Kept free of Android framework and IVS SDK types so every decision branch can be
 * unit-tested directly on the JVM.
 */
object PlayerStallPolicy {

    const val MIN_STALL_TIMEOUT_SEC = 10
    const val MAX_STALL_TIMEOUT_SEC = 120
    const val DEFAULT_STALL_TIMEOUT_SEC = 20

    const val SCREEN_OFF_STALLED_MS = 30_000L
    const val MIN_RELOAD_COOLDOWN_MS = 10_000L
    const val MAX_BACKOFF_DELAY_MS = 120_000L
    const val MAX_CONSECUTIVE_RELOADS = 4
    const val STABLE_PLAYBACK_RESET_MS = 15_000L

    enum class PlaybackState {
        IDLE,
        READY,
        BUFFERING,
        PLAYING,
        ENDED
    }

    data class AutoReloadDecision(
        val shouldReload: Boolean,
        val delayMs: Long?,
        val reason: String
    )

    fun clampStallTimeoutSec(seconds: Int): Int =
        seconds.coerceIn(MIN_STALL_TIMEOUT_SEC, MAX_STALL_TIMEOUT_SEC)

    fun resolveStallTimeoutMs(seconds: Int): Long =
        clampStallTimeoutSec(seconds) * 1_000L

    /**
     * Computes the exponential-backoff delay before the next auto-reload attempt, or `null`
     * when [consecutiveReloads] has reached [MAX_CONSECUTIVE_RELOADS] to prevent infinite loops.
     */
    fun computeReloadDelayMs(stallTimeoutSec: Int, consecutiveReloads: Int): Long? {
        val attempts = consecutiveReloads.coerceAtLeast(0)
        if (attempts >= MAX_CONSECUTIVE_RELOADS) return null
        val baseMs = resolveStallTimeoutMs(stallTimeoutSec)
        val multiplier = 1L shl attempts
        return (baseMs * multiplier).coerceAtMost(MAX_BACKOFF_DELAY_MS)
    }

    /**
     * Computes how many milliseconds remain in the post-reload cooldown window.
     * Returns `0L` if no reload has occurred yet or if the clock moved backwards.
     */
    fun computeRemainingCooldownMs(
        lastReloadElapsedMs: Long?,
        nowElapsedMs: Long,
        cooldownMs: Long = MIN_RELOAD_COOLDOWN_MS
    ): Long {
        if (lastReloadElapsedMs == null || cooldownMs <= 0L) return 0L
        val elapsedSinceReload = nowElapsedMs - lastReloadElapsedMs
        if (elapsedSinceReload < 0L) return 0L
        return (cooldownMs - elapsedSinceReload).coerceAtLeast(0L)
    }

    /**
     * Evaluates whether an auto-reload should be scheduled right now and after what delay.
     */
    fun evaluateAutoReload(
        autoReloadEnabled: Boolean,
        state: PlaybackState,
        stallTimeoutSec: Int,
        consecutiveReloads: Int,
        lastReloadElapsedMs: Long?,
        nowElapsedMs: Long,
        isPausedBySleepTimer: Boolean = false,
        isErrorStateActive: Boolean = false,
        cooldownMs: Long = MIN_RELOAD_COOLDOWN_MS
    ): AutoReloadDecision {
        if (!autoReloadEnabled) {
            return AutoReloadDecision(shouldReload = false, delayMs = null, reason = "disabled")
        }
        if (isPausedBySleepTimer) {
            return AutoReloadDecision(shouldReload = false, delayMs = null, reason = "sleep_timer_paused")
        }
        if (isErrorStateActive) {
            return AutoReloadDecision(shouldReload = false, delayMs = null, reason = "error_state_active")
        }
        if (state != PlaybackState.BUFFERING) {
            return AutoReloadDecision(shouldReload = false, delayMs = null, reason = "not_buffering")
        }
        val backoffMs = computeReloadDelayMs(stallTimeoutSec, consecutiveReloads)
            ?: return AutoReloadDecision(shouldReload = false, delayMs = null, reason = "max_reloads_reached")
        val remainingCooldownMs = computeRemainingCooldownMs(lastReloadElapsedMs, nowElapsedMs, cooldownMs)
        return AutoReloadDecision(
            shouldReload = true,
            delayMs = maxOf(backoffMs, remainingCooldownMs),
            reason = "scheduled"
        )
    }

    /**
     * Returns `true` only when the player has stayed in `BUFFERING` for at least its current
     * backoff interval AND the post-reload cooldown window has fully elapsed.
     */
    fun shouldTriggerAutoReloadNow(
        autoReloadEnabled: Boolean,
        state: PlaybackState,
        stalledDurationMs: Long,
        stallTimeoutSec: Int,
        consecutiveReloads: Int,
        lastReloadElapsedMs: Long?,
        nowElapsedMs: Long,
        isPausedBySleepTimer: Boolean = false,
        isErrorStateActive: Boolean = false,
        cooldownMs: Long = MIN_RELOAD_COOLDOWN_MS
    ): Boolean {
        if (!autoReloadEnabled || isPausedBySleepTimer || isErrorStateActive || state != PlaybackState.BUFFERING) {
            return false
        }
        val backoffMs = computeReloadDelayMs(stallTimeoutSec, consecutiveReloads) ?: return false
        val remainingCooldownMs = computeRemainingCooldownMs(lastReloadElapsedMs, nowElapsedMs, cooldownMs)
        return stalledDurationMs.coerceAtLeast(0L) >= backoffMs && remainingCooldownMs == 0L
    }

    /**
     * Backoff counters reset only after sustained playback so a flapping stream that briefly
     * enters `PLAYING` and immediately re-stalls cannot bypass reload backoff.
     */
    fun shouldResetReloadBackoff(state: PlaybackState, playingDurationMs: Long): Boolean =
        state == PlaybackState.PLAYING && playingDurationMs >= STABLE_PLAYBACK_RESET_MS

    /**
     * Returns `true` when `FLAG_KEEP_SCREEN_ON` should be cleared:
     * - Always on [PlaybackState.ENDED] or [PlaybackState.IDLE].
     * - On [PlaybackState.BUFFERING] once [stalledDurationMs] >= [SCREEN_OFF_STALLED_MS]
     *   (when [screenOffWhenStalledEnabled] is `true`).
     * - Never on [PlaybackState.PLAYING] or [PlaybackState.READY].
     */
    fun shouldClearKeepScreenOn(
        state: PlaybackState,
        stalledDurationMs: Long,
        screenOffWhenStalledEnabled: Boolean = true
    ): Boolean = when (state) {
        PlaybackState.ENDED, PlaybackState.IDLE -> true
        PlaybackState.BUFFERING -> screenOffWhenStalledEnabled && stalledDurationMs >= SCREEN_OFF_STALLED_MS
        PlaybackState.PLAYING, PlaybackState.READY -> false
    }

    /**
     * Returns the remaining delay until `FLAG_KEEP_SCREEN_ON` should be cleared, `0L` if it
     * should be cleared immediately, or `null` if keep-screen-on should remain active.
     */
    fun remainingMsUntilScreenOff(
        state: PlaybackState,
        stalledDurationMs: Long,
        screenOffWhenStalledEnabled: Boolean = true
    ): Long? = when (state) {
        PlaybackState.ENDED, PlaybackState.IDLE -> 0L
        PlaybackState.BUFFERING -> if (screenOffWhenStalledEnabled) {
            (SCREEN_OFF_STALLED_MS - stalledDurationMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        } else {
            null
        }
        PlaybackState.PLAYING, PlaybackState.READY -> null
    }
}

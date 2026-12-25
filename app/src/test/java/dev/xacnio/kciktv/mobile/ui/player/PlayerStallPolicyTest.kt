package dev.xacnio.kciktv.mobile.ui.player

import dev.xacnio.kciktv.mobile.ui.player.PlayerStallPolicy.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerStallPolicyTest {

    @Test
    fun clampStallTimeoutSec_clampsToRangeAndPreservesDefault() {
        assertEquals(PlayerStallPolicy.MIN_STALL_TIMEOUT_SEC, PlayerStallPolicy.clampStallTimeoutSec(-5))
        assertEquals(PlayerStallPolicy.MIN_STALL_TIMEOUT_SEC, PlayerStallPolicy.clampStallTimeoutSec(0))
        assertEquals(PlayerStallPolicy.MIN_STALL_TIMEOUT_SEC, PlayerStallPolicy.clampStallTimeoutSec(9))
        assertEquals(PlayerStallPolicy.DEFAULT_STALL_TIMEOUT_SEC, PlayerStallPolicy.clampStallTimeoutSec(20))
        assertEquals(45, PlayerStallPolicy.clampStallTimeoutSec(45))
        assertEquals(PlayerStallPolicy.MAX_STALL_TIMEOUT_SEC, PlayerStallPolicy.clampStallTimeoutSec(120))
        assertEquals(PlayerStallPolicy.MAX_STALL_TIMEOUT_SEC, PlayerStallPolicy.clampStallTimeoutSec(999))
    }

    @Test
    fun resolveStallTimeoutMs_convertsClampedSecondsToMillis() {
        assertEquals(10_000L, PlayerStallPolicy.resolveStallTimeoutMs(1))
        assertEquals(20_000L, PlayerStallPolicy.resolveStallTimeoutMs(PlayerStallPolicy.DEFAULT_STALL_TIMEOUT_SEC))
        assertEquals(120_000L, PlayerStallPolicy.resolveStallTimeoutMs(300))
    }

    @Test
    fun computeReloadDelayMs_appliesExponentialBackoffAndStopsAtMaxAttempts() {
        assertEquals(20_000L, PlayerStallPolicy.computeReloadDelayMs(20, 0))
        assertEquals(40_000L, PlayerStallPolicy.computeReloadDelayMs(20, 1))
        assertEquals(80_000L, PlayerStallPolicy.computeReloadDelayMs(20, 2))
        assertEquals(120_000L, PlayerStallPolicy.computeReloadDelayMs(20, 3))
        assertNull(PlayerStallPolicy.computeReloadDelayMs(20, 4))
        assertNull(PlayerStallPolicy.computeReloadDelayMs(20, 10))
    }

    @Test
    fun computeReloadDelayMs_negativeAttemptsTreatedAsZeroAndCapsLargeBase() {
        assertEquals(10_000L, PlayerStallPolicy.computeReloadDelayMs(5, -2))
        assertEquals(120_000L, PlayerStallPolicy.computeReloadDelayMs(120, 0))
        assertEquals(120_000L, PlayerStallPolicy.computeReloadDelayMs(120, 2))
    }

    @Test
    fun computeRemainingCooldownMs_handlesNullElapsedExpiredAndBackwardClock() {
        assertEquals(0L, PlayerStallPolicy.computeRemainingCooldownMs(null, 50_000L))
        assertEquals(0L, PlayerStallPolicy.computeRemainingCooldownMs(10_000L, 10_000L, cooldownMs = 0L))
        assertEquals(6_000L, PlayerStallPolicy.computeRemainingCooldownMs(10_000L, 14_000L, cooldownMs = 10_000L))
        assertEquals(0L, PlayerStallPolicy.computeRemainingCooldownMs(10_000L, 20_000L, cooldownMs = 10_000L))
        assertEquals(0L, PlayerStallPolicy.computeRemainingCooldownMs(10_000L, 25_000L, cooldownMs = 10_000L))
        assertEquals(0L, PlayerStallPolicy.computeRemainingCooldownMs(20_000L, 15_000L, cooldownMs = 10_000L))
    }

    @Test
    fun evaluateAutoReload_disabledPausedErrorOrNonBuffering_neverSchedules() {
        val disabled = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = false,
            state = PlaybackState.BUFFERING,
            stallTimeoutSec = 20,
            consecutiveReloads = 0,
            lastReloadElapsedMs = null,
            nowElapsedMs = 5_000L
        )
        assertFalse(disabled.shouldReload)
        assertNull(disabled.delayMs)
        assertEquals("disabled", disabled.reason)

        val paused = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = true,
            state = PlaybackState.BUFFERING,
            stallTimeoutSec = 20,
            consecutiveReloads = 0,
            lastReloadElapsedMs = null,
            nowElapsedMs = 5_000L,
            isPausedBySleepTimer = true
        )
        assertFalse(paused.shouldReload)
        assertEquals("sleep_timer_paused", paused.reason)

        val errored = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = true,
            state = PlaybackState.BUFFERING,
            stallTimeoutSec = 20,
            consecutiveReloads = 0,
            lastReloadElapsedMs = null,
            nowElapsedMs = 5_000L,
            isErrorStateActive = true
        )
        assertFalse(errored.shouldReload)
        assertEquals("error_state_active", errored.reason)

        for (nonBuffering in listOf(PlaybackState.IDLE, PlaybackState.READY, PlaybackState.PLAYING, PlaybackState.ENDED)) {
            val res = PlayerStallPolicy.evaluateAutoReload(
                autoReloadEnabled = true,
                state = nonBuffering,
                stallTimeoutSec = 20,
                consecutiveReloads = 0,
                lastReloadElapsedMs = null,
                nowElapsedMs = 5_000L
            )
            assertFalse(res.shouldReload)
            assertEquals("not_buffering", res.reason)
        }
    }

    @Test
    fun evaluateAutoReload_respectsCooldownAndMaxAttempts() {
        val cooled = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = true,
            state = PlaybackState.BUFFERING,
            stallTimeoutSec = 10,
            consecutiveReloads = 0,
            lastReloadElapsedMs = 10_000L,
            nowElapsedMs = 11_000L,
            cooldownMs = 15_000L
        )
        assertTrue(cooled.shouldReload)
        assertEquals(14_000L, cooled.delayMs)
        assertEquals("scheduled", cooled.reason)

        val backedOff = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = true,
            state = PlaybackState.BUFFERING,
            stallTimeoutSec = 20,
            consecutiveReloads = 2,
            lastReloadElapsedMs = 10_000L,
            nowElapsedMs = 12_000L
        )
        assertTrue(backedOff.shouldReload)
        assertEquals(80_000L, backedOff.delayMs)

        val capped = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = true,
            state = PlaybackState.BUFFERING,
            stallTimeoutSec = 20,
            consecutiveReloads = PlayerStallPolicy.MAX_CONSECUTIVE_RELOADS,
            lastReloadElapsedMs = 10_000L,
            nowElapsedMs = 500_000L
        )
        assertFalse(capped.shouldReload)
        assertNull(capped.delayMs)
        assertEquals("max_reloads_reached", capped.reason)
    }

    @Test
    fun shouldTriggerAutoReloadNow_requiresBothStallDurationAndElapsedCooldown() {
        // Stall met (10.5s >= 10s), but custom cooldown still active (11s < 15s) -> false
        assertFalse(
            PlayerStallPolicy.shouldTriggerAutoReloadNow(
                autoReloadEnabled = true,
                state = PlaybackState.BUFFERING,
                stalledDurationMs = 10_500L,
                stallTimeoutSec = 10,
                consecutiveReloads = 0,
                lastReloadElapsedMs = 1_000L,
                nowElapsedMs = 12_000L,
                cooldownMs = 15_000L
            )
        )

        // Both satisfied -> true
        assertTrue(
            PlayerStallPolicy.shouldTriggerAutoReloadNow(
                autoReloadEnabled = true,
                state = PlaybackState.BUFFERING,
                stalledDurationMs = 10_500L,
                stallTimeoutSec = 10,
                consecutiveReloads = 0,
                lastReloadElapsedMs = 1_000L,
                nowElapsedMs = 16_000L,
                cooldownMs = 15_000L
            )
        )

        // Cooldown satisfied, but stall duration shorter than backoff -> false
        assertFalse(
            PlayerStallPolicy.shouldTriggerAutoReloadNow(
                autoReloadEnabled = true,
                state = PlaybackState.BUFFERING,
                stalledDurationMs = 39_999L,
                stallTimeoutSec = 20,
                consecutiveReloads = 1,
                lastReloadElapsedMs = 1_000L,
                nowElapsedMs = 100_000L
            )
        )

        // Exact backoff boundary -> true
        assertTrue(
            PlayerStallPolicy.shouldTriggerAutoReloadNow(
                autoReloadEnabled = true,
                state = PlaybackState.BUFFERING,
                stalledDurationMs = 40_000L,
                stallTimeoutSec = 20,
                consecutiveReloads = 1,
                lastReloadElapsedMs = 1_000L,
                nowElapsedMs = 100_000L
            )
        )

        // Disabled -> false
        assertFalse(
            PlayerStallPolicy.shouldTriggerAutoReloadNow(
                autoReloadEnabled = false,
                state = PlaybackState.BUFFERING,
                stalledDurationMs = 120_000L,
                stallTimeoutSec = 10,
                consecutiveReloads = 0,
                lastReloadElapsedMs = null,
                nowElapsedMs = 200_000L
            )
        )
    }

    @Test
    fun shouldResetReloadBackoff_onlyAfterSustainedPlayback() {
        assertFalse(PlayerStallPolicy.shouldResetReloadBackoff(PlaybackState.PLAYING, 0L))
        assertFalse(PlayerStallPolicy.shouldResetReloadBackoff(PlaybackState.PLAYING, 14_999L))
        assertTrue(PlayerStallPolicy.shouldResetReloadBackoff(PlaybackState.PLAYING, 15_000L))
        assertFalse(PlayerStallPolicy.shouldResetReloadBackoff(PlaybackState.BUFFERING, 60_000L))
        assertFalse(PlayerStallPolicy.shouldResetReloadBackoff(PlaybackState.IDLE, 60_000L))
        assertFalse(PlayerStallPolicy.shouldResetReloadBackoff(PlaybackState.ENDED, 60_000L))
    }

    @Test
    fun shouldClearKeepScreenOn_matchesEndedIdleAndBufferingThreshold() {
        assertTrue(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.ENDED, 0L))
        assertTrue(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.IDLE, 0L))
        assertTrue(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.ENDED, 0L, screenOffWhenStalledEnabled = false))
        assertTrue(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.IDLE, 0L, screenOffWhenStalledEnabled = false))

        assertFalse(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.PLAYING, 120_000L))
        assertFalse(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.READY, 120_000L))

        assertFalse(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.BUFFERING, 0L))
        assertFalse(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.BUFFERING, 29_999L))
        assertTrue(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.BUFFERING, 30_000L))
        assertTrue(PlayerStallPolicy.shouldClearKeepScreenOn(PlaybackState.BUFFERING, 60_000L))
        assertFalse(
            PlayerStallPolicy.shouldClearKeepScreenOn(
                PlaybackState.BUFFERING,
                60_000L,
                screenOffWhenStalledEnabled = false
            )
        )
    }

    @Test
    fun remainingMsUntilScreenOff_returnsExactDelayOrNull() {
        assertEquals(0L, PlayerStallPolicy.remainingMsUntilScreenOff(PlaybackState.ENDED, 0L))
        assertEquals(0L, PlayerStallPolicy.remainingMsUntilScreenOff(PlaybackState.IDLE, 5_000L))
        assertEquals(30_000L, PlayerStallPolicy.remainingMsUntilScreenOff(PlaybackState.BUFFERING, -1_000L))
        assertEquals(12_500L, PlayerStallPolicy.remainingMsUntilScreenOff(PlaybackState.BUFFERING, 17_500L))
        assertEquals(0L, PlayerStallPolicy.remainingMsUntilScreenOff(PlaybackState.BUFFERING, 45_000L))
        assertNull(
            PlayerStallPolicy.remainingMsUntilScreenOff(
                PlaybackState.BUFFERING,
                10_000L,
                screenOffWhenStalledEnabled = false
            )
        )
        assertNull(PlayerStallPolicy.remainingMsUntilScreenOff(PlaybackState.PLAYING, 100_000L))
        assertNull(PlayerStallPolicy.remainingMsUntilScreenOff(PlaybackState.READY, 100_000L))
    }
}

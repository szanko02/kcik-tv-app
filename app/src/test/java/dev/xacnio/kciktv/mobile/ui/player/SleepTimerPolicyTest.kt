package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerPolicyTest {

    @Test
    fun presetsContainExpectedDurations() {
        assertEquals(listOf(15, 30, 45, 60, 90, 120), SleepTimerPolicy.PRESET_MINUTES)
    }

    @Test
    fun normalizeActionMode_defaultsToPauseForUnknownOrNull() {
        assertEquals(SleepTimerPolicy.ACTION_PAUSE, SleepTimerPolicy.normalizeActionMode(null))
        assertEquals(SleepTimerPolicy.ACTION_PAUSE, SleepTimerPolicy.normalizeActionMode(""))
        assertEquals(SleepTimerPolicy.ACTION_PAUSE, SleepTimerPolicy.normalizeActionMode("unknown"))
        assertEquals(SleepTimerPolicy.ACTION_PAUSE, SleepTimerPolicy.normalizeActionMode(SleepTimerPolicy.ACTION_PAUSE))
        assertEquals(
            SleepTimerPolicy.ACTION_CLOSE_APP,
            SleepTimerPolicy.normalizeActionMode(SleepTimerPolicy.ACTION_CLOSE_APP)
        )
    }

    @Test
    fun validateDurationMinutes_acceptsInclusiveRangeOnly() {
        assertNull(SleepTimerPolicy.validateDurationMinutes(-10))
        assertNull(SleepTimerPolicy.validateDurationMinutes(0))
        assertEquals(1, SleepTimerPolicy.validateDurationMinutes(1))
        assertEquals(45, SleepTimerPolicy.validateDurationMinutes(45))
        assertEquals(720, SleepTimerPolicy.validateDurationMinutes(720))
        assertNull(SleepTimerPolicy.validateDurationMinutes(721))
    }

    @Test
    fun combineHoursAndMinutes_validatesBoundariesAndTotal() {
        assertNull(SleepTimerPolicy.combineHoursAndMinutes(0, 0))
        assertNull(SleepTimerPolicy.combineHoursAndMinutes(-1, 30))
        assertNull(SleepTimerPolicy.combineHoursAndMinutes(0, -1))
        assertNull(SleepTimerPolicy.combineHoursAndMinutes(0, 60))
        assertNull(SleepTimerPolicy.combineHoursAndMinutes(13, 0))
        assertNull(SleepTimerPolicy.combineHoursAndMinutes(12, 1))

        assertEquals(1, SleepTimerPolicy.combineHoursAndMinutes(0, 1))
        assertEquals(59, SleepTimerPolicy.combineHoursAndMinutes(0, 59))
        assertEquals(90, SleepTimerPolicy.combineHoursAndMinutes(1, 30))
        assertEquals(720, SleepTimerPolicy.combineHoursAndMinutes(12, 0))
    }

    @Test
    fun deadlineRemainingAndExpiryCalculations() {
        val now = 1_000_000L
        assertNull(SleepTimerPolicy.computeDeadlineElapsedMs(now, 0))
        val deadline = SleepTimerPolicy.computeDeadlineElapsedMs(now, 15)!!
        assertEquals(now + 15 * 60_000L, deadline)

        assertEquals(15 * 60_000L, SleepTimerPolicy.computeRemainingMs(deadline, now))
        assertFalse(SleepTimerPolicy.isExpired(deadline, now))
        assertFalse(SleepTimerPolicy.isExpired(deadline, deadline - 1L))

        assertEquals(0L, SleepTimerPolicy.computeRemainingMs(deadline, deadline))
        assertEquals(0L, SleepTimerPolicy.computeRemainingMs(deadline, deadline + 5_000L))
        assertTrue(SleepTimerPolicy.isExpired(deadline, deadline))
        assertTrue(SleepTimerPolicy.isExpired(deadline, deadline + 5_000L))
    }

    @Test
    fun extendDeadlineElapsedMs_extendsActiveCapsAtMaxAndStartsFreshWhenInactive() {
        val now = 500_000L
        val activeDeadline = now + 10 * 60_000L
        assertEquals(
            now + 25 * 60_000L,
            SleepTimerPolicy.extendDeadlineElapsedMs(activeDeadline, now)
        )

        // When null or already expired, extending starts a fresh 15-minute window from now.
        assertEquals(
            now + 15 * 60_000L,
            SleepTimerPolicy.extendDeadlineElapsedMs(null, now)
        )
        assertEquals(
            now + 15 * 60_000L,
            SleepTimerPolicy.extendDeadlineElapsedMs(now - 1_000L, now)
        )

        // Caps at MAX_DURATION_MINUTES from now.
        val nearMaxDeadline = now + (SleepTimerPolicy.MAX_DURATION_MINUTES - 5) * 60_000L
        assertEquals(
            now + SleepTimerPolicy.MAX_DURATION_MINUTES * 60_000L,
            SleepTimerPolicy.extendDeadlineElapsedMs(nearMaxDeadline, now)
        )
    }

    @Test
    fun formatRemaining_formatsMmSsAndHmmSsWithCeilingToSeconds() {
        assertEquals("00:00", SleepTimerPolicy.formatRemaining(-100L))
        assertEquals("00:00", SleepTimerPolicy.formatRemaining(0L))
        assertEquals("00:01", SleepTimerPolicy.formatRemaining(1L))
        assertEquals("00:01", SleepTimerPolicy.formatRemaining(1_000L))
        assertEquals("00:59", SleepTimerPolicy.formatRemaining(59_000L))
        assertEquals("01:00", SleepTimerPolicy.formatRemaining(59_001L))
        assertEquals("15:00", SleepTimerPolicy.formatRemaining(15 * 60_000L))
        assertEquals("1:00:00", SleepTimerPolicy.formatRemaining(3_599_001L))
        assertEquals("1:30:05", SleepTimerPolicy.formatRemaining((90 * 60 + 5) * 1000L))
    }

    @Test
    fun sleepTimerResumeGating_blocksAutoPlayAndFeedResumeWhenPausedOrClosing() {
        // SLEEP-1: Normal resume without sleep timer -> main player and lifecycle-paused feed resume
        assertFalse(
            SleepTimerPolicy.shouldAbortResumeForSleepTimer(
                isClosingAppForSleepTimer = false,
                isFinishing = false,
                isDestroyed = false
            )
        )
        assertTrue(
            SleepTimerPolicy.shouldAutoPlayMainPlayerOnResume(
                isPlayerVisible = true,
                hasStreamUrl = true,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false
            )
        )
        assertTrue(
            SleepTimerPolicy.shouldAutoResumeFeedOnResume(
                isFeedVisible = true,
                wasPausedByLifecycle = true,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false
            )
        )

        // SLEEP-1: Timer expired in ACTION_PAUSE -> repeated lock/unlock MUST NOT auto-play main player or feed
        assertFalse(
            SleepTimerPolicy.shouldAutoPlayMainPlayerOnResume(
                isPlayerVisible = true,
                hasStreamUrl = true,
                isPausedBySleepTimer = true,
                isClosingAppForSleepTimer = false
            )
        )
        assertFalse(
            SleepTimerPolicy.shouldAutoResumeFeedOnResume(
                isFeedVisible = true,
                wasPausedByLifecycle = true,
                isPausedBySleepTimer = true,
                isClosingAppForSleepTimer = false
            )
        )

        // SLEEP-1: Timer expired in ACTION_CLOSE_APP inside onResume() -> abort onResume immediately
        assertTrue(
            SleepTimerPolicy.shouldAbortResumeForSleepTimer(
                isClosingAppForSleepTimer = true,
                isFinishing = false,
                isDestroyed = false
            )
        )
        assertFalse(
            SleepTimerPolicy.shouldAutoPlayMainPlayerOnResume(
                isPlayerVisible = true,
                hasStreamUrl = true,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = true
            )
        )
    }
}

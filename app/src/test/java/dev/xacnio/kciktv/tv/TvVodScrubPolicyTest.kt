package dev.xacnio.kciktv.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvVodScrubPolicyTest {

    @Test
    fun computeStepMs_acceleratesOnLongPressForLongVod() {
        val threeHourVodMs = 3L * 3600L * 1000L
        assertEquals(15_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 0, durationMs = threeHourVodMs))
        assertEquals(15_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 4, durationMs = threeHourVodMs))
        assertEquals(30_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 5, durationMs = threeHourVodMs))
        assertEquals(60_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 13, durationMs = threeHourVodMs))
        assertEquals(120_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 25, durationMs = threeHourVodMs))
    }

    @Test
    fun computeStepMs_capsProportionallyForShortVod() {
        val twoMinVodMs = 120_000L
        assertEquals(12_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 0, durationMs = twoMinVodMs))
        assertEquals(12_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 30, durationMs = twoMinVodMs))

        val thirtySecVodMs = 30_000L
        assertEquals(5_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 0, durationMs = thirtySecVodMs))
    }

    @Test
    fun computeStepMs_handlesUnknownDuration() {
        assertEquals(15_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 0, durationMs = 0L))
        assertEquals(60_000L, TvVodScrubPolicy.computeStepMs(repeatCount = 15, durationMs = 0L))
    }

    @Test
    fun computeNextPositionMs_clampsWithinBounds() {
        assertEquals(0L, TvVodScrubPolicy.computeNextPositionMs(5_000L, -15_000L, 300_000L))
        assertEquals(300_000L, TvVodScrubPolicy.computeNextPositionMs(295_000L, 15_000L, 300_000L))
        assertEquals(75_000L, TvVodScrubPolicy.computeNextPositionMs(60_000L, 15_000L, 300_000L))
        assertEquals(0L, TvVodScrubPolicy.computeNextPositionMs(5_000L, -15_000L, 0L))
        assertEquals(20_000L, TvVodScrubPolicy.computeNextPositionMs(5_000L, 15_000L, 0L))
    }

    @Test
    fun splitTimeMs_breaksIntoHoursMinutesSeconds() {
        assertEquals(Triple(0, 0, 0), TvVodScrubPolicy.splitTimeMs(0L))
        assertEquals(Triple(0, 0, 0), TvVodScrubPolicy.splitTimeMs(-5_000L))
        assertEquals(Triple(4, 34, 12), TvVodScrubPolicy.splitTimeMs(((4 * 3600L) + (34 * 60L) + 12L) * 1000L))
    }

    @Test
    fun computeJumpToTimeMs_clampsToVodDuration() {
        val durationMs = ((4 * 3600L) + (34 * 60L)) * 1000L
        assertEquals(
            ((2 * 3600L) + (15 * 60L) + 30L) * 1000L,
            TvVodScrubPolicy.computeJumpToTimeMs(2, 15, 30, durationMs)
        )
        assertEquals(
            durationMs,
            TvVodScrubPolicy.computeJumpToTimeMs(4, 59, 59, durationMs)
        )
        assertEquals(
            0L,
            TvVodScrubPolicy.computeJumpToTimeMs(-1, -5, -10, durationMs)
        )
        assertEquals(
            ((1 * 3600L) + (20 * 60L) + 5L) * 1000L,
            TvVodScrubPolicy.computeJumpToTimeMs(1, 20, 5, 0L)
        )
    }

    @Test
    fun stepField_wrapsAndClampsCleanly() {
        assertEquals(59, TvVodScrubPolicy.stepField(0, -1, 0, 59, wrap = true))
        assertEquals(55, TvVodScrubPolicy.stepField(0, -5, 0, 59, wrap = true))
        assertEquals(0, TvVodScrubPolicy.stepField(59, 1, 0, 59, wrap = true))
        assertEquals(4, TvVodScrubPolicy.stepField(59, 5, 0, 59, wrap = true))
        assertEquals(0, TvVodScrubPolicy.stepField(0, -1, 0, 4, wrap = false))
        assertEquals(4, TvVodScrubPolicy.stepField(4, 5, 0, 4, wrap = false))
    }

    @Test
    fun resolveInitialDvrSeekMs_waitsUntilDurationKnownAndComputesOffset() {
        assertNull(TvVodScrubPolicy.resolveInitialDvrSeekMs(durationMs = 0L, rewindSeconds = 20, explicitTargetMs = null))
        assertEquals(
            100_000L,
            TvVodScrubPolicy.resolveInitialDvrSeekMs(durationMs = 120_000L, rewindSeconds = 20, explicitTargetMs = null)
        )
        assertEquals(
            0L,
            TvVodScrubPolicy.resolveInitialDvrSeekMs(durationMs = 10_000L, rewindSeconds = 20, explicitTargetMs = null)
        )
        assertEquals(
            45_000L,
            TvVodScrubPolicy.resolveInitialDvrSeekMs(durationMs = 120_000L, rewindSeconds = 20, explicitTargetMs = 45_000L)
        )
    }

    @Test
    fun shouldAutoReturnToLiveFromDvr_respectsGracePauseScrubAndEdge() {
        assertTrue(
            TvVodScrubPolicy.shouldAutoReturnToLiveFromDvr(
                isLiveDvr = true,
                isPaused = false,
                isScrubbing = false,
                hasPendingSeek = false,
                durationMs = 120_000L,
                positionMs = 118_000L,
                elapsedSinceStartMs = 20_000L
            )
        )
        assertFalse(
            TvVodScrubPolicy.shouldAutoReturnToLiveFromDvr(
                isLiveDvr = true,
                isPaused = true,
                isScrubbing = false,
                hasPendingSeek = false,
                durationMs = 120_000L,
                positionMs = 118_000L,
                elapsedSinceStartMs = 20_000L
            )
        )
        assertFalse(
            TvVodScrubPolicy.shouldAutoReturnToLiveFromDvr(
                isLiveDvr = true,
                isPaused = false,
                isScrubbing = false,
                hasPendingSeek = false,
                durationMs = 120_000L,
                positionMs = 118_000L,
                elapsedSinceStartMs = 5_000L
            )
        )
        assertFalse(
            TvVodScrubPolicy.shouldAutoReturnToLiveFromDvr(
                isLiveDvr = true,
                isPaused = false,
                isScrubbing = false,
                hasPendingSeek = false,
                durationMs = 120_000L,
                positionMs = 95_000L,
                elapsedSinceStartMs = 25_000L
            )
        )
    }

    @Test
    fun formatDvrBadgeText_showsBehindLiveOffset() {
        assertEquals("DVR", TvVodScrubPolicy.formatDvrBadgeText("DVR", 0L, 0L))
        assertEquals("DVR", TvVodScrubPolicy.formatDvrBadgeText("DVR", 120_000L, 120_500L))
        assertEquals("DVR • -02:35", TvVodScrubPolicy.formatDvrBadgeText("DVR", 45_000L, 200_000L))
    }
}

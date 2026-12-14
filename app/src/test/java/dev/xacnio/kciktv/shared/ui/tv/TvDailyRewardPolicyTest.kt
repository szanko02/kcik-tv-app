package dev.xacnio.kciktv.shared.ui.tv

import dev.xacnio.kciktv.shared.data.model.ChallengeCondition
import dev.xacnio.kciktv.shared.data.model.ChallengeConsolation
import dev.xacnio.kciktv.shared.data.model.ChallengeDropTableEntry
import dev.xacnio.kciktv.shared.data.model.ChallengeWindow
import dev.xacnio.kciktv.shared.data.model.ChallengeWinner
import dev.xacnio.kciktv.shared.data.model.DailyChallenge
import dev.xacnio.kciktv.shared.data.model.RouletteItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvDailyRewardPolicyTest {

    private fun buildChallenge(
        id: String = "chal-1",
        recurrence: String? = "daily",
        progress: Long = 0L,
        threshold: Long = 60L,
        winner: ChallengeWinner? = null,
        consolation: ChallengeConsolation? = null,
        dropTable: List<ChallengeDropTableEntry> = emptyList()
    ): DailyChallenge = DailyChallenge(
        claimedAt = if (winner != null) "2026-12-13T12:00:00Z" else null,
        condition = ChallengeCondition(progress = progress, threshold = threshold, type = "watch_time"),
        consolation = consolation,
        dropTable = dropTable,
        id = id,
        recurrence = recurrence,
        status = null,
        window = ChallengeWindow(endsAt = "2026-12-14T00:00:00Z", startsAt = "2026-12-13T00:00:00Z"),
        winner = winner
    )

    @Test
    fun resolveState_prioritizesLoginRequiredThenEmptyClaimedReadyLocked() {
        val readyChallenge = buildChallenge(progress = 60L, threshold = 60L, winner = null)
        val claimedChallenge = buildChallenge(
            progress = 60L,
            threshold = 60L,
            winner = ChallengeWinner("https://kick.com/card.png", "card-1", "epic")
        )
        val lockedChallenge = buildChallenge(progress = 15L, threshold = 60L, winner = null)

        assertEquals(
            TvDailyRewardPolicy.RewardState.LOGIN_REQUIRED,
            TvDailyRewardPolicy.resolveState(readyChallenge, isLoggedIn = false)
        )
        assertEquals(
            TvDailyRewardPolicy.RewardState.LOGIN_REQUIRED,
            TvDailyRewardPolicy.resolveState(null, isLoggedIn = false)
        )
        assertEquals(
            TvDailyRewardPolicy.RewardState.EMPTY,
            TvDailyRewardPolicy.resolveState(null, isLoggedIn = true)
        )
        assertEquals(
            TvDailyRewardPolicy.RewardState.CLAIMED,
            TvDailyRewardPolicy.resolveState(claimedChallenge, isLoggedIn = true)
        )
        assertEquals(
            TvDailyRewardPolicy.RewardState.READY,
            TvDailyRewardPolicy.resolveState(readyChallenge, isLoggedIn = true)
        )
        assertEquals(
            TvDailyRewardPolicy.RewardState.READY,
            TvDailyRewardPolicy.resolveState(buildChallenge(progress = 90L, threshold = 60L), isLoggedIn = true)
        )
        assertEquals(
            TvDailyRewardPolicy.RewardState.LOCKED,
            TvDailyRewardPolicy.resolveState(lockedChallenge, isLoggedIn = true)
        )
    }

    @Test
    fun isRewardAvailable_onlyTrueWhenLoggedInAndReady() {
        assertTrue(
            TvDailyRewardPolicy.isRewardAvailable(
                buildChallenge(progress = 60L, threshold = 60L, winner = null),
                isLoggedIn = true
            )
        )
        assertFalse(
            TvDailyRewardPolicy.isRewardAvailable(
                buildChallenge(progress = 60L, threshold = 60L, winner = null),
                isLoggedIn = false
            )
        )
        assertFalse(
            TvDailyRewardPolicy.isRewardAvailable(
                buildChallenge(progress = 30L, threshold = 60L, winner = null),
                isLoggedIn = true
            )
        )
        assertFalse(
            TvDailyRewardPolicy.isRewardAvailable(
                buildChallenge(
                    progress = 60L,
                    threshold = 60L,
                    winner = ChallengeWinner("https://kick.com/card.png", "w1", "rare")
                ),
                isLoggedIn = true
            )
        )
        assertFalse(TvDailyRewardPolicy.isRewardAvailable(null, isLoggedIn = true))
    }

    @Test
    fun selectDailyChallenge_prefersDailyRecurrenceAndFallsBackToFirst() {
        val weekly = buildChallenge(id = "weekly", recurrence = "weekly")
        val daily = buildChallenge(id = "daily", recurrence = "DAILY")

        assertEquals(daily, TvDailyRewardPolicy.selectDailyChallenge(listOf(weekly, daily)))
        assertEquals(weekly, TvDailyRewardPolicy.selectDailyChallenge(listOf(weekly)))
        assertNull(TvDailyRewardPolicy.selectDailyChallenge(emptyList()))
    }

    @Test
    fun computeProgressSummary_andFormattingHandleClampingHoursAndMinutes() {
        val mid = TvDailyRewardPolicy.computeProgressSummary(ChallengeCondition(45L, 120L, "watch"))
        assertEquals(45L, mid.progressMinutes)
        assertEquals(120L, mid.thresholdMinutes)
        assertEquals(75L, mid.remainingMinutes)
        assertEquals(1L, mid.remainingHours)
        assertEquals(15L, mid.remainingRemainderMinutes)
        assertEquals(37, mid.percent)
        assertEquals("1h 15m left", TvDailyRewardPolicy.formatRemainingText(mid.remainingMinutes))

        val subHour = TvDailyRewardPolicy.computeProgressSummary(ChallengeCondition(15L, 60L, "watch"))
        assertEquals(45L, subHour.remainingMinutes)
        assertEquals(25, subHour.percent)
        assertEquals("45m left", TvDailyRewardPolicy.formatRemainingText(subHour.remainingMinutes))

        val overflow = TvDailyRewardPolicy.computeProgressSummary(ChallengeCondition(200L, 60L, "watch"))
        assertEquals(60L, overflow.progressMinutes)
        assertEquals(0L, overflow.remainingMinutes)
        assertEquals(100, overflow.percent)
        assertEquals("0m left", TvDailyRewardPolicy.formatRemainingText(overflow.remainingMinutes))

        val zeroThreshold = TvDailyRewardPolicy.computeProgressSummary(ChallengeCondition(-5L, 0L, "watch"))
        assertEquals(1L, zeroThreshold.thresholdMinutes)
        assertEquals(0L, zeroThreshold.progressMinutes)
        assertEquals(1L, zeroThreshold.remainingMinutes)
        assertEquals(0, zeroThreshold.percent)
        assertEquals("0m left", TvDailyRewardPolicy.formatRemainingText(-10L))
    }

    @Test
    fun shouldAutoAnimateSpin_checksAnimationsEnabledNonBlankIdAndNotYetAnimated() {
        assertTrue(
            TvDailyRewardPolicy.shouldAutoAnimateSpin(
                challengeId = "chal-2",
                lastAnimatedId = "chal-1",
                animationsEnabled = true
            )
        )
        assertTrue(
            TvDailyRewardPolicy.shouldAutoAnimateSpin(
                challengeId = "chal-1",
                lastAnimatedId = null,
                animationsEnabled = true
            )
        )
        assertFalse(
            TvDailyRewardPolicy.shouldAutoAnimateSpin(
                challengeId = "chal-1",
                lastAnimatedId = "chal-1",
                animationsEnabled = true
            )
        )
        assertFalse(
            TvDailyRewardPolicy.shouldAutoAnimateSpin(
                challengeId = "chal-2",
                lastAnimatedId = "chal-1",
                animationsEnabled = false
            )
        )
        assertFalse(
            TvDailyRewardPolicy.shouldAutoAnimateSpin(
                challengeId = null,
                lastAnimatedId = null,
                animationsEnabled = true
            )
        )
        assertFalse(
            TvDailyRewardPolicy.shouldAutoAnimateSpin(
                challengeId = "   ",
                lastAnimatedId = null,
                animationsEnabled = true
            )
        )
    }

    @Test
    fun resolveWinnerIndex_handlesMatchMissingWinnerAndEmptyReel() {
        val reel = listOf(
            RouletteItem(id = "a", itemUrl = "https://kick.com/a.png"),
            RouletteItem(id = "b", itemUrl = "https://kick.com/b.png"),
            RouletteItem(id = "c", itemUrl = "https://kick.com/c.png")
        )

        assertEquals(1, TvDailyRewardPolicy.resolveWinnerIndex(reel, "b"))
        assertEquals(0, TvDailyRewardPolicy.resolveWinnerIndex(reel, "missing"))
        assertEquals(0, TvDailyRewardPolicy.resolveWinnerIndex(reel, null))
        assertEquals(-1, TvDailyRewardPolicy.resolveWinnerIndex(emptyList(), "b"))
    }

    @Test
    fun isDuplicateReward_checksNonNullConsolation() {
        assertFalse(TvDailyRewardPolicy.isDuplicateReward(null))
        assertTrue(
            TvDailyRewardPolicy.isDuplicateReward(
                ChallengeConsolation(nextLevelBadge = null, watchTimeMinutes = 30L)
            )
        )
    }

    @Test
    fun sortDropTable_andFormatPercentOrderRaritiesFromMythicToCommon() {
        val unsorted = listOf(
            ChallengeDropTableEntry("common", 500_000L),
            ChallengeDropTableEntry("mythic", 1_000L),
            ChallengeDropTableEntry("epic", 50_000L)
        )
        val sorted = TvDailyRewardPolicy.sortDropTable(unsorted)
        assertEquals(listOf("mythic", "epic", "common"), sorted.map { it.rarity })
        assertEquals("0.1%", TvDailyRewardPolicy.formatPercent(sorted[0].percent))
        assertEquals("5%", TvDailyRewardPolicy.formatPercent(sorted[1].percent))
        assertEquals("0%", TvDailyRewardPolicy.formatPercent(0.0))
    }
}

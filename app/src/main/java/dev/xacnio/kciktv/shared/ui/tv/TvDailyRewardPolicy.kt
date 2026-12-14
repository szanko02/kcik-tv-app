package dev.xacnio.kciktv.shared.ui.tv

import dev.xacnio.kciktv.shared.data.model.ChallengeCondition
import dev.xacnio.kciktv.shared.data.model.ChallengeConsolation
import dev.xacnio.kciktv.shared.data.model.ChallengeDropTableEntry
import dev.xacnio.kciktv.shared.data.model.DailyChallenge
import dev.xacnio.kciktv.shared.data.model.RouletteItem
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Pure-Kotlin policy for Android TV daily reward challenge state resolution,
 * watch-time progress calculation, spin animation gating, and roulette winner matching.
 */
object TvDailyRewardPolicy {

    enum class RewardState {
        LOGIN_REQUIRED,
        LOCKED,
        READY,
        CLAIMED,
        EMPTY
    }

    data class ProgressSummary(
        val progressMinutes: Long,
        val thresholdMinutes: Long,
        val remainingMinutes: Long,
        val remainingHours: Long,
        val remainingRemainderMinutes: Long,
        val percent: Int
    )

    val RARITY_ORDER = listOf("mythic", "legendary", "epic", "rare", "uncommon", "common")

    /**
     * Resolves the UI state for the TV daily reward overlay from authentication state and challenge data.
     */
    fun resolveState(challenge: DailyChallenge?, isLoggedIn: Boolean): RewardState {
        if (!isLoggedIn) return RewardState.LOGIN_REQUIRED
        if (challenge == null) return RewardState.EMPTY
        if (challenge.isClaimed) return RewardState.CLAIMED
        if (challenge.isUnlocked) return RewardState.READY
        return RewardState.LOCKED
    }

    /**
     * Picks the primary daily challenge from the challenges list, matching Mobile's selection rule.
     */
    fun selectDailyChallenge(challenges: List<DailyChallenge>): DailyChallenge? =
        challenges.firstOrNull { it.recurrence.equals("daily", ignoreCase = true) }
            ?: challenges.firstOrNull()

    /**
     * Returns true only when the user is logged in and a daily reward is unlocked and unclaimed.
     */
    fun isRewardAvailable(challenge: DailyChallenge?, isLoggedIn: Boolean): Boolean =
        resolveState(challenge, isLoggedIn) == RewardState.READY

    /**
     * Computes clamped watch-time progress, remaining minutes/hours, and integer completion percent [0, 100].
     */
    fun computeProgressSummary(condition: ChallengeCondition?): ProgressSummary {
        val threshold = (condition?.threshold ?: 1L).coerceAtLeast(1L)
        val progress = (condition?.progress ?: 0L).coerceIn(0L, threshold)
        val remaining = (threshold - progress).coerceAtLeast(0L)
        val percent = ((progress * 100L) / threshold).toInt().coerceIn(0, 100)
        return ProgressSummary(
            progressMinutes = progress,
            thresholdMinutes = threshold,
            remainingMinutes = remaining,
            remainingHours = remaining / 60L,
            remainingRemainderMinutes = remaining % 60L,
            percent = percent
        )
    }

    fun computeProgressPercent(condition: ChallengeCondition?): Int =
        computeProgressSummary(condition).percent

    fun computeRemainingMinutes(condition: ChallengeCondition?): Long =
        computeProgressSummary(condition).remainingMinutes

    /**
     * Formats a compact pure-Kotlin remaining watch-time string (e.g. `"1h 30m left"`, `"45m left"`).
     */
    fun formatRemainingText(remainingMinutes: Long): String {
        val safeRemaining = remainingMinutes.coerceAtLeast(0L)
        return if (safeRemaining >= 60L) {
            "${safeRemaining / 60L}h ${safeRemaining % 60L}m left"
        } else {
            "${safeRemaining}m left"
        }
    }

    fun formatRemainingText(condition: ChallengeCondition?): String =
        formatRemainingText(computeRemainingMinutes(condition))

    /**
     * Returns true only when animations are enabled, the challenge ID is non-blank,
     * and this challenge has not already played its reveal animation.
     */
    fun shouldAutoAnimateSpin(
        challengeId: String?,
        lastAnimatedId: String?,
        animationsEnabled: Boolean
    ): Boolean {
        if (!animationsEnabled) return false
        val id = challengeId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return id != lastAnimatedId
    }

    /**
     * Resolves the landing index for [winnerId] inside [roulette].
     * Returns `-1` if [roulette] is empty, or `0` when [roulette] is non-empty and [winnerId] is absent.
     */
    fun resolveWinnerIndex(roulette: List<RouletteItem>, winnerId: String?): Int {
        if (roulette.isEmpty()) return -1
        if (winnerId.isNullOrBlank()) return 0
        return roulette.indexOfFirst { it.id == winnerId }.coerceAtLeast(0)
    }

    /**
     * Returns true when a claimed reward produced a consolation watch-time payout (duplicate card).
     */
    fun isDuplicateReward(consolation: ChallengeConsolation?): Boolean = consolation != null

    /**
     * Orders drop-table entries from rarest (`mythic`) to most common (`common`).
     */
    fun sortDropTable(dropTable: List<ChallengeDropTableEntry>): List<ChallengeDropTableEntry> {
        val rankByRarity = RARITY_ORDER.withIndex().associate { it.value to it.index }
        return dropTable.sortedBy { rankByRarity[it.rarity.lowercase(Locale.US)] ?: Int.MAX_VALUE }
    }

    fun formatPercent(value: Double): String {
        if (value <= 0.0) return "0%"
        val trimmed = BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros()
        return "${trimmed.toPlainString()}%"
    }
}

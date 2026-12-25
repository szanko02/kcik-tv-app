package dev.xacnio.kciktv.shared.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

class LiveStreamNotificationPolicyTest {

    private fun snap(
        slug: String,
        username: String = slug,
        title: String = "Live now",
        categoryName: String? = "Just Chatting",
        livestreamId: Long? = 1001L
    ) = LiveChannelSnapshot(
        slug = slug,
        username = username,
        title = title,
        categoryName = categoryName,
        livestreamId = livestreamId
    )

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<String>(code, "".toResponseBody(null)))

    @Test
    fun sessionKey_normalizesSlugToLowercaseAndHandlesNullId() {
        assertEquals("xqc:12345", LiveStreamNotificationPolicy.sessionKey("xQc", 12345L))
        assertEquals("xqc:live", LiveStreamNotificationPolicy.sessionKey("  XQC  ", null))
    }

    @Test
    fun seedKeys_preventsInitialSpamForAlreadyLiveChannels() {
        val currentlyLive = listOf(
            snap(slug = "StreamerA", livestreamId = 101L),
            snap(slug = "StreamerB", livestreamId = null)
        )

        val seeded = LiveStreamNotificationPolicy.seedKeys(currentlyLive)
        assertEquals(setOf("streamera:101", "streamerb:live"), seeded)

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = currentlyLive,
            previouslyNotifiedKeys = seeded,
            mutedSlugs = emptySet()
        )

        assertTrue(diff.toNotify.isEmpty())
        assertEquals(setOf("streamera:101", "streamerb:live"), diff.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_triggersOnceForNewlyLiveChannel() {
        val live = listOf(snap(slug = "trainwreckstv", username = "Trainwreckstv", livestreamId = 555L))

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )

        assertEquals(1, first.toNotify.size)
        assertEquals("trainwreckstv", first.toNotify.first().slug)
        assertEquals(setOf("trainwreckstv:555"), first.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_deduplicatesChannelStayingLive() {
        val live = listOf(snap(slug = "xqc", livestreamId = 9001L))

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(1, first.toNotify.size)

        val second = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = first.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(second.toNotify.isEmpty())
        assertEquals(setOf("xqc:9001"), second.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_prunesOfflineChannelAndRetriggersWhenReturningLive() {
        val channel = snap(slug = "adinross", livestreamId = 700L)

        // Cycle 1: goes live -> notifies once
        val cycle1 = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(channel),
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("adinross"), cycle1.toNotify.map { it.slug })
        assertEquals(setOf("adinross:700"), cycle1.nextNotifiedKeys)

        // Cycle 2: goes offline -> pruned from nextNotifiedKeys
        val cycle2 = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = emptyList(),
            previouslyNotifiedKeys = cycle1.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(cycle2.toNotify.isEmpty())
        assertTrue(cycle2.nextNotifiedKeys.isEmpty())

        // Cycle 3: returns live -> notifies again
        val cycle3 = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(channel),
            previouslyNotifiedKeys = cycle2.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("adinross"), cycle3.toNotify.map { it.slug })
        assertEquals(setOf("adinross:700"), cycle3.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_retriggersOnNewLivestreamIdWithoutObservedOfflineCycle() {
        val session1 = snap(slug = "westcol", livestreamId = 100L)
        val session2 = snap(slug = "westcol", livestreamId = 200L)

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(session1),
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(setOf("westcol:100"), first.nextNotifiedKeys)

        val second = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(session2),
            previouslyNotifiedKeys = first.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertEquals(listOf(session2), second.toNotify)
        assertEquals(setOf("westcol:200"), second.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_filtersMutedSlugsCaseInsensitively() {
        val live = listOf(
            snap(slug = "MutedCreator", livestreamId = 1L),
            snap(slug = "AllowedCreator", livestreamId = 2L),
            snap(slug = "other_muted", livestreamId = 3L)
        )

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = setOf("mutedcreator", "  OTHER_MUTED ")
        )

        assertEquals(listOf("AllowedCreator"), diff.toNotify.map { it.slug })
        // All live channels remain tracked so unmuting mid-stream does not retroactively spam
        assertEquals(
            setOf("mutedcreator:1", "allowedcreator:2", "other_muted:3"),
            diff.nextNotifiedKeys
        )
    }

    @Test
    fun diffNewlyLive_handlesNullLivestreamIdDeduplicationAndOfflineReset() {
        val liveNoId = snap(slug = "fallback_streamer", livestreamId = null)

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("fallback_streamer"), first.toNotify.map { it.slug })
        assertEquals(setOf("fallback_streamer:live"), first.nextNotifiedKeys)

        // Staying live with null id deduplicates via "<slug>:live"
        val stayingLive = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = first.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(stayingLive.toNotify.isEmpty())

        // Fallback poll returning null id while previous poll had numeric id also deduplicates
        val fallbackAfterNumeric = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = setOf("fallback_streamer:999"),
            mutedSlugs = emptySet()
        )
        assertTrue(fallbackAfterNumeric.toNotify.isEmpty())

        // Going offline clears state so next live session notifies again
        val offline = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = emptyList(),
            previouslyNotifiedKeys = stayingLive.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(offline.nextNotifiedKeys.isEmpty())

        val backLive = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = offline.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("fallback_streamer"), backLive.toNotify.map { it.slug })
    }

    @Test
    fun diffNewlyLive_ignoresBlankSlugsAndDeduplicatesBatchEntries() {
        val live = listOf(
            snap(slug = "   ", livestreamId = 1L),
            snap(slug = "dupChannel", livestreamId = 42L),
            snap(slug = "DUPCHANNEL", livestreamId = 42L)
        )

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )

        assertEquals(1, diff.toNotify.size)
        assertEquals("dupChannel", diff.toNotify.first().slug)
        assertEquals(setOf("dupchannel:42"), diff.nextNotifiedKeys)
    }

    @Test
    fun intervalNormalization_supports5To60AndFallsBackToDefault() {
        assertEquals(listOf(5, 10, 15, 30, 60), LiveStreamNotificationPolicy.VALID_INTERVAL_MINUTES)
        for (valid in LiveStreamNotificationPolicy.VALID_INTERVAL_MINUTES) {
            assertEquals(valid, LiveStreamNotificationPolicy.normalizeIntervalMinutes(valid))
        }
        assertEquals(15, LiveStreamNotificationPolicy.normalizeIntervalMinutes(0))
        assertEquals(15, LiveStreamNotificationPolicy.normalizeIntervalMinutes(1))
        assertEquals(15, LiveStreamNotificationPolicy.normalizeIntervalMinutes(7))
        assertEquals(15, LiveStreamNotificationPolicy.normalizeIntervalMinutes(120))
    }

    @Test
    fun effectiveInterval_relaxesSub15MinutesInPowerSaveMode() {
        assertEquals(5, LiveStreamNotificationPolicy.effectiveIntervalMinutes(5, isPowerSaveMode = false))
        assertEquals(10, LiveStreamNotificationPolicy.effectiveIntervalMinutes(10, isPowerSaveMode = false))
        assertEquals(15, LiveStreamNotificationPolicy.effectiveIntervalMinutes(5, isPowerSaveMode = true))
        assertEquals(15, LiveStreamNotificationPolicy.effectiveIntervalMinutes(10, isPowerSaveMode = true))
        assertEquals(15, LiveStreamNotificationPolicy.effectiveIntervalMinutes(15, isPowerSaveMode = true))
        assertEquals(30, LiveStreamNotificationPolicy.effectiveIntervalMinutes(30, isPowerSaveMode = true))
        assertEquals(60, LiveStreamNotificationPolicy.effectiveIntervalMinutes(60, isPowerSaveMode = true))

        assertTrue(LiveStreamNotificationPolicy.usesFastAlarm(5))
        assertTrue(LiveStreamNotificationPolicy.usesFastAlarm(10))
        assertFalse(LiveStreamNotificationPolicy.usesFastAlarm(15))
        assertFalse(LiveStreamNotificationPolicy.usesFastAlarm(30))
        assertFalse(LiveStreamNotificationPolicy.usesFastAlarm(60))
    }

    @Test
    fun backoffDelayMinutes_growsExponentiallyAndCapsAt120() {
        assertEquals(5, LiveStreamNotificationPolicy.backoffDelayMinutes(5, 0))
        assertEquals(10, LiveStreamNotificationPolicy.backoffDelayMinutes(5, 1))
        assertEquals(20, LiveStreamNotificationPolicy.backoffDelayMinutes(5, 2))
        assertEquals(40, LiveStreamNotificationPolicy.backoffDelayMinutes(5, 3))
        assertEquals(80, LiveStreamNotificationPolicy.backoffDelayMinutes(5, 4))
        assertEquals(120, LiveStreamNotificationPolicy.backoffDelayMinutes(5, 5))
        assertEquals(120, LiveStreamNotificationPolicy.backoffDelayMinutes(5, 20))

        assertEquals(15, LiveStreamNotificationPolicy.backoffDelayMinutes(15, 0))
        assertEquals(30, LiveStreamNotificationPolicy.backoffDelayMinutes(15, 1))
        assertEquals(60, LiveStreamNotificationPolicy.backoffDelayMinutes(15, 2))
        assertEquals(120, LiveStreamNotificationPolicy.backoffDelayMinutes(15, 3))
        assertEquals(120, LiveStreamNotificationPolicy.backoffDelayMinutes(60, 4))
        assertEquals(0L, LiveStreamNotificationPolicy.nextBackoffUntilMs(1_000L, 5, 0))
        assertEquals(601_000L, LiveStreamNotificationPolicy.nextBackoffUntilMs(1_000L, 5, 1))
    }

    @Test
    fun evaluatePoll_skipsWhenDisabledLoggedOutOrNoFollowedChannels() {
        val now = 10_000_000L
        assertEquals(
            SkipReason.DISABLED,
            LiveStreamNotificationPolicy.evaluatePoll(
                enabled = false,
                isLoggedIn = true,
                hasAuthToken = true,
                hasFollowedChannels = true,
                triggerSource = CheckTriggerSource.ALARM,
                nowMs = now,
                lastAttemptMs = 0L,
                backoffUntilMs = 0L,
                effectiveIntervalMinutes = 5
            ).skipReason
        )
        assertEquals(
            SkipReason.NOT_LOGGED_IN,
            LiveStreamNotificationPolicy.evaluatePoll(
                enabled = true,
                isLoggedIn = true,
                hasAuthToken = false,
                hasFollowedChannels = true,
                triggerSource = CheckTriggerSource.ALARM,
                nowMs = now,
                lastAttemptMs = 0L,
                backoffUntilMs = 0L,
                effectiveIntervalMinutes = 5
            ).skipReason
        )
        assertEquals(
            SkipReason.NO_FOLLOWED_CHANNELS,
            LiveStreamNotificationPolicy.evaluatePoll(
                enabled = true,
                isLoggedIn = true,
                hasAuthToken = true,
                hasFollowedChannels = false,
                triggerSource = CheckTriggerSource.MANUAL,
                nowMs = now,
                lastAttemptMs = 0L,
                backoffUntilMs = 0L,
                effectiveIntervalMinutes = 5
            ).skipReason
        )
        // Unknown follow state (null) does not suppress polling
        val unknownFollow = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = null,
            triggerSource = CheckTriggerSource.ALARM,
            nowMs = now,
            lastAttemptMs = 0L,
            backoffUntilMs = 0L,
            effectiveIntervalMinutes = 5
        )
        assertTrue(unknownFollow.shouldPoll)
        assertNull(unknownFollow.skipReason)
    }

    @Test
    fun evaluatePoll_enforcesBackoffAndCooldownButAllowsManualOverride() {
        val now = 10_000_000L
        val backoffUntil = now + 10 * 60_000L

        val backedOff = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = true,
            triggerSource = CheckTriggerSource.ALARM,
            nowMs = now,
            lastAttemptMs = now - 60_000L,
            backoffUntilMs = backoffUntil,
            effectiveIntervalMinutes = 5
        )
        assertFalse(backedOff.shouldPoll)
        assertEquals(SkipReason.BACKOFF_ACTIVE, backedOff.skipReason)
        assertEquals(10 * 60_000L, backedOff.retryAfterMs)

        // Duplicate safety-net poll 1 minute after a 5-min check (minSpacing = 3 min) is skipped
        val cooledDown = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = true,
            triggerSource = CheckTriggerSource.PERIODIC,
            nowMs = now,
            lastAttemptMs = now - 60_000L,
            backoffUntilMs = 0L,
            effectiveIntervalMinutes = 5
        )
        assertFalse(cooledDown.shouldPoll)
        assertEquals(SkipReason.DUPLICATE_COOLDOWN, cooledDown.skipReason)
        assertEquals(4 * 60_000L, cooledDown.retryAfterMs)

        // Manual check overrides cooldown and backoff
        val manual = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = true,
            triggerSource = CheckTriggerSource.MANUAL,
            nowMs = now,
            lastAttemptMs = now - 10_000L,
            backoffUntilMs = backoffUntil,
            effectiveIntervalMinutes = 5
        )
        assertTrue(manual.shouldPoll)

        // Implausibly far future backoff from backward clock jump does not permanently stall
        val clockSkew = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = true,
            triggerSource = CheckTriggerSource.ALARM,
            nowMs = now,
            lastAttemptMs = 0L,
            backoffUntilMs = now + 24 * 60 * 60_000L,
            effectiveIntervalMinutes = 5
        )
        assertTrue(clockSkew.shouldPoll)
    }

    @Test
    fun classifyLiveCheckFailure_treats429And408And5xxAndIoAsTransient() {
        assertEquals(LiveCheckFailure.UNAUTHORIZED, classifyLiveCheckFailure(httpError(401)))
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(httpError(408)))
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(httpError(429)))
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(httpError(502)))
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(IOException("timeout")))
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(httpError(400)))
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(httpError(403)))
    }

    @Test
    fun resolveLiveCheckFailureAction_onlyCancelsAllOn401AndKeepsPeriodicOn403() {
        assertEquals(LiveCheckFailureAction.CANCEL_ALL, resolveLiveCheckFailureAction(httpError(401)))
        assertEquals(
            LiveCheckFailureAction.BACKOFF_AND_KEEP_PERIODIC_ONLY,
            resolveLiveCheckFailureAction(httpError(403))
        )
        assertEquals(
            LiveCheckFailureAction.BACKOFF_AND_KEEP_PERIODIC_ONLY,
            resolveLiveCheckFailureAction(IllegalStateException("session valid"))
        )
        assertEquals(
            LiveCheckFailureAction.BACKOFF_AND_RESCHEDULE_ALARM,
            resolveLiveCheckFailureAction(httpError(503))
        )
        assertEquals(
            LiveCheckFailureAction.BACKOFF_AND_RESCHEDULE_ALARM,
            resolveLiveCheckFailureAction(IOException("timeout"))
        )
    }

    @Test
    fun resolveHasFollowedState_expiresFalseAfterTtlAndHandlesClockSkew() {
        val now = 100_000_000L
        val ttl = LiveStreamNotificationPolicy.HAS_FOLLOWED_FALSE_TTL_MS

        assertNull(LiveStreamNotificationPolicy.resolveHasFollowedState(known = false, hasFollowed = false, updatedAtMs = now, nowMs = now))
        assertEquals(true, LiveStreamNotificationPolicy.resolveHasFollowedState(known = true, hasFollowed = true, updatedAtMs = 0L, nowMs = now))
        assertEquals(false, LiveStreamNotificationPolicy.resolveHasFollowedState(known = true, hasFollowed = false, updatedAtMs = now - ttl, nowMs = now))
        assertNull(LiveStreamNotificationPolicy.resolveHasFollowedState(known = true, hasFollowed = false, updatedAtMs = now - ttl - 1L, nowMs = now))
        assertNull(LiveStreamNotificationPolicy.resolveHasFollowedState(known = true, hasFollowed = false, updatedAtMs = 0L, nowMs = now))
        assertNull(LiveStreamNotificationPolicy.resolveHasFollowedState(known = true, hasFollowed = false, updatedAtMs = now + 1000L, nowMs = now))
    }

    @Test
    fun shouldResetOwnerState_resetsWhenOwnerChangesOrMissing() {
        assertFalse(NotificationWorkScheduler.shouldResetOwnerState("id:1", "id:1"))
        assertFalse(NotificationWorkScheduler.shouldResetOwnerState(null, null))
        assertTrue(NotificationWorkScheduler.shouldResetOwnerState("id:1", "id:2"))
        assertTrue(NotificationWorkScheduler.shouldResetOwnerState(null, "id:1"))
        assertTrue(NotificationWorkScheduler.shouldResetOwnerState("id:1", null))
    }
}

package dev.xacnio.kciktv.mobile.ui.channel

import dev.xacnio.kciktv.mobile.ui.following.applyConfirmedChannelUnfollow
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.worker.CheckTriggerSource
import dev.xacnio.kciktv.shared.worker.LiveStreamNotificationPolicy
import dev.xacnio.kciktv.shared.worker.SkipReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelProfileFollowStateTest {

    private fun channel(slug: String, isLive: Boolean = true) = ChannelItem(
        id = slug,
        slug = slug,
        username = slug,
        title = "Stream",
        viewerCount = 100,
        thumbnailUrl = null,
        profilePicUrl = null,
        playbackUrl = null,
        categoryName = "Just Chatting",
        categorySlug = "just-chatting",
        language = "en",
        isLive = isLive
    )

    @Test
    fun viewingUnfollowedChannelB_doesNotOverwriteFollowedProfileA_orUnfollowA() {
        val tracker = ProfileFollowStateTracker()
        val liveFollowing = mutableListOf(channel("channelA"))
        val offlineFollowing = mutableListOf<ChannelItem>()

        // Profile A is opened and bound as followed for account id:11
        tracker.bindProfile(ownerKey = "id:11", channelSlug = "channelA", isFollowing = true)
        assertTrue(tracker.isFollowingFor(ownerKey = "id:11", channelSlug = "channelA"))

        // User closes profile A and plays unfollowed channel B
        val applied = tracker.applyUpdateIfMatching(
            ownerKey = "id:11",
            channelSlug = "channelB",
            isFollowing = false
        )

        assertFalse(applied)
        assertTrue(tracker.isFollowingFor(ownerKey = "id:11", channelSlug = "channelA"))
        assertEquals(1, liveFollowing.size)
        assertEquals("channelA", liveFollowing.single().slug)

        // Notification policy still polls normally since no unfollow occurred
        val decision = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = true,
            triggerSource = CheckTriggerSource.PERIODIC,
            nowMs = 10_000_000L,
            lastAttemptMs = 0L,
            backoffUntilMs = 0L,
            effectiveIntervalMinutes = 5
        )
        assertTrue(decision.shouldPoll)
        assertNull(decision.skipReason)
    }

    @Test
    fun viewingFollowedChannelB_doesNotLeakIntoUnfollowedProfileA_orAllowFavorite() {
        val tracker = ProfileFollowStateTracker()

        // Profile A is opened and bound as NOT followed for account id:11
        tracker.bindProfile(ownerKey = "id:11", channelSlug = "channelA", isFollowing = false)
        assertFalse(tracker.isFollowingFor(ownerKey = "id:11", channelSlug = "channelA"))

        // User closes profile A and plays followed channel B
        val applied = tracker.applyUpdateIfMatching(
            ownerKey = "id:11",
            channelSlug = "channelB",
            isFollowing = true
        )

        assertFalse(applied)
        val profileAIsFollowing = tracker.isFollowingFor(ownerKey = "id:11", channelSlug = "channelA")
        assertFalse(profileAIsFollowing)
        assertFalse(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "channelA",
                isLoggedIn = true,
                isFollowing = profileAIsFollowing,
                isFavorite = false
            )
        )
    }

    @Test
    fun accountOwnerMismatch_andUnattributedUpdates_areRejected() {
        val tracker = ProfileFollowStateTracker()
        tracker.bindProfile(ownerKey = "id:11", channelSlug = "channelA", isFollowing = true)

        assertFalse(tracker.applyUpdateIfMatching(ownerKey = "id:22", channelSlug = "channelA", isFollowing = false))
        assertFalse(tracker.applyUpdateIfMatching(ownerKey = "id:11", channelSlug = null, isFollowing = false))
        assertFalse(tracker.applyUpdateIfMatching(ownerKey = "id:11", channelSlug = "   ", isFollowing = false))
        assertFalse(tracker.applyUpdateIfMatching(ownerKey = null, channelSlug = "channelA", isFollowing = false))

        assertTrue(tracker.isFollowingFor(ownerKey = "id:11", channelSlug = "channelA"))
        assertFalse(tracker.isFollowingFor(ownerKey = "id:22", channelSlug = "channelA"))
    }

    @Test
    fun genuineConfirmedUnfollowOfSoleChannelA_updatesProfileRemovesAAndSignalsNoFollowedChannels() {
        val tracker = ProfileFollowStateTracker()
        tracker.bindProfile(ownerKey = "id:11", channelSlug = "channelA", isFollowing = true)

        val liveFollowing = mutableListOf(channel("channelA"))
        val offlineFollowing = mutableListOf<ChannelItem>()

        // Confirmed unfollow action for (id:11, channelA)
        val outcome = applyConfirmedChannelUnfollow(
            requestOwnerKey = "id:11",
            currentOwnerKey = "id:11",
            slug = "ChannelA",
            liveChannels = liveFollowing,
            offlineChannels = offlineFollowing,
            nextCursor = null,
            lastFetchComplete = true
        )
        assertNotNull(outcome)
        assertEquals(0, outcome!!.removedLiveIndex)
        assertEquals(-1, outcome.removedOfflineIndex)
        assertFalse(outcome.hasRemainingLocalChannels)
        assertTrue(outcome.confirmedNoFollowedChannels)
        assertTrue(liveFollowing.isEmpty())

        // Profile follow button state updates for matching (owner, slug)
        assertTrue(tracker.applyUpdateIfMatching(ownerKey = "id:11", channelSlug = "ChannelA", isFollowing = false))
        assertFalse(tracker.isFollowingFor(ownerKey = "id:11", channelSlug = "channelA"))

        // Scheduler receives confirmed hasFollowedChannels = false -> skips polling with NO_FOLLOWED_CHANNELS
        val decision = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = false,
            triggerSource = CheckTriggerSource.PERIODIC,
            nowMs = 10_000_000L,
            lastAttemptMs = 0L,
            backoffUntilMs = 0L,
            effectiveIntervalMinutes = 5
        )
        assertFalse(decision.shouldPoll)
        assertEquals(SkipReason.NO_FOLLOWED_CHANNELS, decision.skipReason)
    }

    @Test
    fun confirmedUnfollow_ignoresMismatchedOwner_andPreservesPollingWhenMoreChannelsExistOrListIncomplete() {
        val live = mutableListOf(channel("channelA"), channel("channelB"))
        val offline = mutableListOf<ChannelItem>()

        // Mismatched owner does not mutate list
        assertNull(
            applyConfirmedChannelUnfollow(
                requestOwnerKey = "id:11",
                currentOwnerKey = "id:22",
                slug = "channelA",
                liveChannels = live,
                offlineChannels = offline,
                nextCursor = null,
                lastFetchComplete = true
            )
        )
        assertEquals(2, live.size)

        // Removing A when B remains keeps hasRemainingLocalChannels = true
        val firstOutcome = applyConfirmedChannelUnfollow(
            requestOwnerKey = "id:11",
            currentOwnerKey = "id:11",
            slug = "channelA",
            liveChannels = live,
            offlineChannels = offline,
            nextCursor = null,
            lastFetchComplete = true
        )
        assertNotNull(firstOutcome)
        assertTrue(firstOutcome!!.hasRemainingLocalChannels)
        assertFalse(firstOutcome.confirmedNoFollowedChannels)
        assertEquals(listOf("channelB"), live.map { it.slug })

        // Removing B when nextCursor != null does NOT confirm zero followed channels
        val pagedOutcome = applyConfirmedChannelUnfollow(
            requestOwnerKey = "id:11",
            currentOwnerKey = "id:11",
            slug = "channelB",
            liveChannels = live,
            offlineChannels = offline,
            nextCursor = "cursor-page-2",
            lastFetchComplete = true
        )
        assertNotNull(pagedOutcome)
        assertFalse(pagedOutcome!!.hasRemainingLocalChannels)
        assertFalse(pagedOutcome.confirmedNoFollowedChannels)
    }
}

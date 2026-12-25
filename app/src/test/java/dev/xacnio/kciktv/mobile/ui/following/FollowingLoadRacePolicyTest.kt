package dev.xacnio.kciktv.mobile.ui.following

import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.shared.worker.CheckTriggerSource
import dev.xacnio.kciktv.shared.worker.LiveStreamNotificationPolicy
import dev.xacnio.kciktv.shared.worker.SkipReason
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FollowingLoadRacePolicyTest {

    private fun channel(slug: String, isLive: Boolean = true) = ChannelItem(
        id = slug,
        slug = slug,
        username = slug,
        title = "Stream",
        viewerCount = 42,
        thumbnailUrl = null,
        profilePicUrl = null,
        playbackUrl = null,
        categoryName = "Just Chatting",
        categorySlug = "just-chatting",
        language = "en",
        isLive = isLive
    )

    @Before
    fun setUp() {
        PreloadCache.clearFollowing()
    }

    @After
    fun tearDown() {
        PreloadCache.clearFollowing()
    }

    @Test
    fun inFlightEmptyLoad_thenConfirmedFollow_rejectsStaleEmptyResponseAndPreservesNotificationsAndCache() {
        val tracker = FollowingListLoadTracker()
        val owner = "id:11"
        val authToken = "token-a"
        var hasFollowedChannels: Boolean? = null
        val liveList = mutableListOf<ChannelItem>()
        val offlineList = mutableListOf<ChannelItem>()

        // 1. Start full following list load while user has 0 follows
        val staleToken = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)
        assertNotNull(staleToken)
        assertTrue(tracker.isLoading)
        val genBeforeFollow = tracker.activeLoadGeneration

        // 2. Before response arrives, user follows channel X (while away from Following screen)
        val followMutation = tracker.onConfirmedFollow(
            requestOwnerKey = owner,
            currentOwnerKey = owner,
            slug = "channelX",
            isFollowingScreenActive = false
        )
        assertTrue(followMutation.applied)
        assertTrue(followMutation.invalidatedInFlightLoad)
        assertTrue(followMutation.shouldMarkDataStale)
        assertFalse(followMutation.shouldReloadFirstPageNow)
        assertEquals(FollowingHasFollowedUpdate.SET_TRUE, followMutation.hasFollowedUpdate)
        assertTrue(tracker.activeLoadGeneration > genBeforeFollow)
        assertFalse(tracker.isLoading)
        hasFollowedChannels = true

        // 3. Stale empty response from the earlier load arrives last
        val staleDecision = tracker.evaluateLoadResponse(
            token = staleToken!!,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = emptyList(),
            responseNextCursor = null,
            isCompleteFollowingList = true
        )
        assertFalse(staleDecision.shouldApply)
        assertEquals(FollowingHasFollowedUpdate.UNCHANGED, staleDecision.hasFollowedUpdate)
        assertFalse(staleDecision.shouldUpdateTabCache)
        tracker.finishLoadIfCurrent(staleToken.generation)

        // State, cache, and notification polling remain intact
        assertEquals(true, hasFollowedChannels)
        assertNull(PreloadCache.getFollowingStreamsForTabForOwner(owner))
        assertTrue(liveList.isEmpty())
        assertTrue(offlineList.isEmpty())

        val pollDecision = LiveStreamNotificationPolicy.evaluatePoll(
            enabled = true,
            isLoggedIn = true,
            hasAuthToken = true,
            hasFollowedChannels = hasFollowedChannels,
            triggerSource = CheckTriggerSource.PERIODIC,
            nowMs = 10_000_000L,
            lastAttemptMs = 0L,
            backoffUntilMs = 0L,
            effectiveIntervalMinutes = 5
        )
        assertTrue(pollDecision.shouldPoll)
        assertNull(pollDecision.skipReason)
    }

    @Test
    fun inFlightEmptyLoad_thenConfirmedFollowWhileFollowingActive_triggersFreshLoadAndIgnoresStaleEmpty() {
        val tracker = FollowingListLoadTracker()
        val owner = "id:11"
        val authToken = "token-a"

        // 1. Start empty load gen 1
        val staleToken = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!
        assertEquals(1L, staleToken.generation)

        // 2. Confirmed follow while Following screen is active invalidates gen 1 and requests reload
        val followMutation = tracker.onConfirmedFollow(
            requestOwnerKey = owner,
            currentOwnerKey = owner,
            slug = "channelX",
            isFollowingScreenActive = true
        )
        assertTrue(followMutation.applied)
        assertTrue(followMutation.invalidatedInFlightLoad)
        assertTrue(followMutation.shouldReloadFirstPageNow)
        assertFalse(tracker.isLoading)

        // 3. Fresh first-page load starts cleanly (isLoading was reset)
        val freshToken = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!
        assertTrue(freshToken.generation > staleToken.generation)
        assertTrue(tracker.isLoading)

        // 4. Stale empty response from gen 1 arrives -> rejected and does not clear isLoading
        val staleDecision = tracker.evaluateLoadResponse(
            token = staleToken,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = emptyList(),
            responseNextCursor = null,
            isCompleteFollowingList = true
        )
        assertFalse(staleDecision.shouldApply)
        tracker.finishLoadIfCurrent(staleToken.generation)
        assertTrue(tracker.isLoading)

        // 5. Fresh response with channelX arrives -> accepted
        val freshChannels = listOf(channel("channelX"))
        val freshDecision = tracker.evaluateLoadResponse(
            token = freshToken,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = freshChannels,
            responseNextCursor = null,
            isCompleteFollowingList = true
        )
        assertTrue(freshDecision.shouldApply)
        assertEquals(FollowingHasFollowedUpdate.SET_TRUE, freshDecision.hasFollowedUpdate)
        assertTrue(freshDecision.shouldUpdateTabCache)
        tracker.finishLoadIfCurrent(freshToken.generation)
        assertFalse(tracker.isLoading)
    }

    @Test
    fun confirmedUnfollowOfLastChannel_rejectsStaleNonEmptyLoadResponse() {
        val tracker = FollowingListLoadTracker()
        val owner = "id:11"
        val authToken = "token-a"
        val chA = channel("channelA")
        val liveList = mutableListOf(chA)
        val offlineList = mutableListOf<ChannelItem>()

        // Complete initial load with sole channel A
        val initialToken = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!
        val initialDecision = tracker.evaluateLoadResponse(
            token = initialToken,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = listOf(chA),
            responseNextCursor = null,
            isCompleteFollowingList = true
        )
        assertTrue(initialDecision.shouldApply)
        tracker.finishLoadIfCurrent(initialToken.generation)
        PreloadCache.setFollowingStreamsForTab(listOf(chA), owner)

        // Confirmed unfollow of last channel A
        val unfollowMutation = tracker.onConfirmedUnfollow(
            requestOwnerKey = owner,
            currentOwnerKey = owner,
            slug = "channelA",
            liveChannels = liveList,
            offlineChannels = offlineList,
            isFollowingScreenActive = true
        )
        assertTrue(unfollowMutation.applied)
        assertFalse(unfollowMutation.invalidatedInFlightLoad)
        assertFalse(unfollowMutation.shouldReloadFirstPageNow)
        assertEquals(FollowingHasFollowedUpdate.SET_FALSE, unfollowMutation.hasFollowedUpdate)
        assertTrue(unfollowMutation.unfollowOutcome!!.confirmedNoFollowedChannels)
        assertTrue(liveList.isEmpty())
        PreloadCache.setFollowingStreamsForTab(emptyList(), owner)

        // Stale non-empty response from earlier generation arrives -> rejected
        val staleDecision = tracker.evaluateLoadResponse(
            token = initialToken,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = listOf(chA),
            responseNextCursor = null,
            isCompleteFollowingList = true
        )
        assertFalse(staleDecision.shouldApply)
        assertEquals(FollowingHasFollowedUpdate.UNCHANGED, staleDecision.hasFollowedUpdate)
        assertFalse(staleDecision.shouldUpdateTabCache)
        assertTrue(liveList.isEmpty())
        assertEquals(emptyList<ChannelItem>(), PreloadCache.getFollowingStreamsForTabForOwner(owner))

        val pollDecision = LiveStreamNotificationPolicy.evaluatePoll(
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
        assertFalse(pollDecision.shouldPoll)
        assertEquals(SkipReason.NO_FOLLOWED_CHANNELS, pollDecision.skipReason)
    }

    @Test
    fun inFlightRefreshLoad_thenConfirmedUnfollowOfLastChannel_rejectsStaleNonEmptyAndTriggersFreshLoad() {
        val tracker = FollowingListLoadTracker()
        val owner = "id:11"
        val authToken = "token-a"
        val chA = channel("channelA")
        val liveList = mutableListOf(chA)
        val offlineList = mutableListOf<ChannelItem>()

        // Refresh load starts while channelA is still followed on server
        val staleRefreshToken = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!
        assertTrue(tracker.isLoading)

        // User unfollows channelA before refresh response arrives (e.g. via performUnfollow or WebView)
        val unfollowMutation = tracker.onConfirmedUnfollow(
            requestOwnerKey = owner,
            currentOwnerKey = owner,
            slug = "channelA",
            liveChannels = liveList,
            offlineChannels = offlineList,
            isFollowingScreenActive = true
        )
        assertTrue(unfollowMutation.applied)
        assertTrue(unfollowMutation.invalidatedInFlightLoad)
        assertTrue(unfollowMutation.shouldReloadFirstPageNow)
        assertTrue(unfollowMutation.shouldMarkDataStale)
        assertEquals(FollowingHasFollowedUpdate.UNCHANGED, unfollowMutation.hasFollowedUpdate)
        assertFalse(tracker.isLoading)
        assertTrue(liveList.isEmpty())

        // Fresh first-page load starts after invalidation
        val freshToken = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!

        // Stale refresh response containing channelA arrives -> rejected
        val staleDecision = tracker.evaluateLoadResponse(
            token = staleRefreshToken,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = listOf(chA),
            responseNextCursor = null,
            isCompleteFollowingList = true
        )
        assertFalse(staleDecision.shouldApply)
        assertFalse(staleDecision.shouldUpdateTabCache)
        tracker.finishLoadIfCurrent(staleRefreshToken.generation)
        assertTrue(tracker.isLoading)

        // Fresh empty complete response confirms zero followed channels
        val freshDecision = tracker.evaluateLoadResponse(
            token = freshToken,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = emptyList(),
            responseNextCursor = null,
            isCompleteFollowingList = true
        )
        assertTrue(freshDecision.shouldApply)
        assertEquals(FollowingHasFollowedUpdate.SET_FALSE, freshDecision.hasFollowedUpdate)
        assertTrue(freshDecision.shouldUpdateTabCache)
    }

    @Test
    fun incompleteOrPaginatedLists_neverWriteHasFollowedChannelsFalse() {
        val tracker = FollowingListLoadTracker()
        val owner = "id:11"
        val authToken = "token-a"

        // Case 1: Empty first page WITH nextCursor -> must NOT write false or overwrite cache
        val tokenWithCursor = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!
        val decisionWithCursor = tracker.evaluateLoadResponse(
            token = tokenWithCursor,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = emptyList(),
            responseNextCursor = "cursor-page-2",
            isCompleteFollowingList = true
        )
        assertTrue(decisionWithCursor.shouldApply)
        assertEquals(FollowingHasFollowedUpdate.UNCHANGED, decisionWithCursor.hasFollowedUpdate)
        assertFalse(decisionWithCursor.shouldUpdateTabCache)
        assertEquals("cursor-page-2", tracker.nextCursor)
        tracker.finishLoadIfCurrent(tokenWithCursor.generation)

        // Case 2: Empty first page with isCompleteFollowingList = false -> must NOT write false
        val incompleteToken = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!
        val incompleteDecision = tracker.evaluateLoadResponse(
            token = incompleteToken,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = emptyList(),
            responseNextCursor = null,
            isCompleteFollowingList = false
        )
        assertTrue(incompleteDecision.shouldApply)
        assertEquals(FollowingHasFollowedUpdate.UNCHANGED, incompleteDecision.hasFollowedUpdate)
        assertFalse(incompleteDecision.shouldUpdateTabCache)
        assertFalse(tracker.lastFetchComplete)
        tracker.finishLoadIfCurrent(incompleteToken.generation)

        // Case 3: Paginated first page [chA] with cursor -> unfollowing chA does NOT write false and requests reload
        val page1Token = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = false)!!
        val page1Decision = tracker.evaluateLoadResponse(
            token = page1Token,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = listOf(channel("chA")),
            responseNextCursor = "cursor-page-2",
            isCompleteFollowingList = true
        )
        assertEquals(FollowingHasFollowedUpdate.SET_TRUE, page1Decision.hasFollowedUpdate)
        tracker.finishLoadIfCurrent(page1Token.generation)

        // Case 3a: Empty load-more page must NOT write false either
        val page2Token = tracker.beginLoad(ownerKey = owner, authToken = authToken, isLoadMore = true)!!
        val page2Decision = tracker.evaluateLoadResponse(
            token = page2Token,
            currentLoggedIn = true,
            currentOwnerKey = owner,
            currentAuthToken = authToken,
            channels = emptyList(),
            responseNextCursor = null,
            isCompleteFollowingList = false
        )
        assertTrue(page2Decision.shouldApply)
        assertEquals(FollowingHasFollowedUpdate.UNCHANGED, page2Decision.hasFollowedUpdate)
        assertFalse(page2Decision.shouldUpdateTabCache)
        // Because page 2 was incomplete, lastFetchComplete is now false
        assertFalse(tracker.lastFetchComplete)
        tracker.finishLoadIfCurrent(page2Token.generation)

        // Unfollowing chA after incomplete page 2 does NOT write false
        val liveList = mutableListOf(channel("chA"))
        val offlineList = mutableListOf<ChannelItem>()
        val unfollowAfterIncomplete = tracker.onConfirmedUnfollow(
            requestOwnerKey = owner,
            currentOwnerKey = owner,
            slug = "chA",
            liveChannels = liveList,
            offlineChannels = offlineList,
            isFollowingScreenActive = true
        )
        assertTrue(unfollowAfterIncomplete.applied)
        assertFalse(unfollowAfterIncomplete.unfollowOutcome!!.confirmedNoFollowedChannels)
        assertEquals(FollowingHasFollowedUpdate.UNCHANGED, unfollowAfterIncomplete.hasFollowedUpdate)
        assertTrue(unfollowAfterIncomplete.shouldReloadFirstPageNow)
    }

    @Test
    fun mismatchedOwnerOrBlankSlug_doesNotInvalidateActiveLoadOrMutateState() {
        val tracker = FollowingListLoadTracker()
        val ownerA = "id:11"
        val ownerB = "id:22"
        val tokenA = "token-a"
        val liveList = mutableListOf(channel("chA"))
        val offlineList = mutableListOf<ChannelItem>()

        val activeToken = tracker.beginLoad(ownerKey = ownerA, authToken = tokenA, isLoadMore = false)!!
        val activeGen = tracker.activeLoadGeneration

        val wrongOwnerFollow = tracker.onConfirmedFollow(
            requestOwnerKey = ownerB,
            currentOwnerKey = ownerA,
            slug = "chX",
            isFollowingScreenActive = true
        )
        assertFalse(wrongOwnerFollow.applied)
        assertEquals(activeGen, tracker.activeLoadGeneration)
        assertTrue(tracker.isLoading)

        val blankSlugFollow = tracker.onConfirmedFollow(
            requestOwnerKey = ownerA,
            currentOwnerKey = ownerA,
            slug = "   ",
            isFollowingScreenActive = true
        )
        assertFalse(blankSlugFollow.applied)
        assertEquals(activeGen, tracker.activeLoadGeneration)
        assertTrue(tracker.isLoading)

        val wrongOwnerUnfollow = tracker.onConfirmedUnfollow(
            requestOwnerKey = ownerB,
            currentOwnerKey = ownerA,
            slug = "chA",
            liveChannels = liveList,
            offlineChannels = offlineList,
            isFollowingScreenActive = true
        )
        assertFalse(wrongOwnerUnfollow.applied)
        assertEquals(activeGen, tracker.activeLoadGeneration)
        assertTrue(tracker.isLoading)
        assertEquals(1, liveList.size)

        // Response for ownerA is still rejected if account switched or token rotated
        assertFalse(
            tracker.evaluateLoadResponse(
                token = activeToken,
                currentLoggedIn = true,
                currentOwnerKey = ownerB,
                currentAuthToken = "token-b",
                channels = emptyList(),
                responseNextCursor = null,
                isCompleteFollowingList = true
            ).shouldApply
        )
        assertFalse(
            tracker.evaluateLoadResponse(
                token = activeToken,
                currentLoggedIn = true,
                currentOwnerKey = ownerA,
                currentAuthToken = "token-rotated",
                channels = emptyList(),
                responseNextCursor = null,
                isCompleteFollowingList = true
            ).shouldApply
        )
        assertFalse(
            tracker.evaluateLoadResponse(
                token = activeToken,
                currentLoggedIn = false,
                currentOwnerKey = null,
                currentAuthToken = null,
                channels = emptyList(),
                responseNextCursor = null,
                isCompleteFollowingList = true
            ).shouldApply
        )
    }
}

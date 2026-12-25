package dev.xacnio.kciktv.mobile.ui.feed

import dev.xacnio.kciktv.shared.data.model.ChannelItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFeedPolicyTest {

    private fun channel(id: String, category: String?) = ChannelItem(
        id = id,
        slug = "slug-$id",
        username = "user-$id",
        title = "title-$id",
        viewerCount = 100,
        thumbnailUrl = null,
        profilePicUrl = null,
        playbackUrl = null,
        categoryName = category,
        categorySlug = category?.lowercase(),
        language = "en"
    )

    @Test
    fun canApplyFeedSession_requiresMatchingSessionOpenFeedAndStartedActivity() {
        assertTrue(
            StreamFeedPolicy.canApplyFeedSession(
                requestSessionId = 3L,
                currentSessionId = 3L,
                isFeedOpen = true,
                isActivityStarted = true
            )
        )
        assertFalse(
            StreamFeedPolicy.canApplyFeedSession(
                requestSessionId = 2L,
                currentSessionId = 3L,
                isFeedOpen = true,
                isActivityStarted = true
            )
        )
        assertFalse(
            StreamFeedPolicy.canApplyFeedSession(
                requestSessionId = 3L,
                currentSessionId = 3L,
                isFeedOpen = false,
                isActivityStarted = true
            )
        )
        assertFalse(
            StreamFeedPolicy.canApplyFeedSession(
                requestSessionId = 3L,
                currentSessionId = 3L,
                isFeedOpen = true,
                isActivityStarted = false
            )
        )
    }

    @Test
    fun filterBlockedChannels_removesBlockedCategoriesAndExistingIdsAndKeepsNullCategory() {
        val result = StreamFeedPolicy.filterBlockedChannels(
            channels = listOf(
                channel("1", "Slots"),
                channel("2", "Gaming"),
                channel("3", null),
                channel("4", "Just Chatting")
            ),
            blockedCategories = setOf("Slots"),
            existingIds = setOf("4")
        )
        assertEquals(listOf("2", "3"), result.map { it.id })
    }

    @Test
    fun fetchNextVisiblePage_skipsFullyBlockedPagesUntilVisiblePageFound() = runBlocking {
        val pages = mapOf<String?, Pair<List<ChannelItem>, String?>>(
            null to (listOf(channel("1", "Slots"), channel("2", "Slots")) to "c1"),
            "c1" to (listOf(channel("3", "Slots")) to "c2"),
            "c2" to (listOf(channel("4", "Slots"), channel("5", "Gaming")) to "c3")
        )

        val result = StreamFeedPolicy.fetchNextVisiblePage(
            initialCursor = null,
            blockedCategories = setOf("Slots"),
            fetchPage = { cursor -> pages[cursor] }
        )

        assertEquals(listOf("5"), result.channels.map { it.id })
        assertEquals("c3", result.nextCursor)
        assertTrue(result.hasMore)
        assertEquals(3, result.pagesFetched)
    }

    @Test
    fun fetchNextVisiblePage_stopsAtMaxPagesLimit() = runBlocking {
        val requestedCursors = mutableListOf<String?>()
        val result = StreamFeedPolicy.fetchNextVisiblePage(
            initialCursor = null,
            blockedCategories = setOf("Slots"),
            maxPages = 5,
            fetchPage = { cursor ->
                requestedCursors.add(cursor)
                val next = "c${requestedCursors.size}"
                listOf(channel("b${requestedCursors.size}", "Slots")) to next
            }
        )

        assertTrue(result.channels.isEmpty())
        assertFalse(result.hasMore)
        assertEquals(5, result.pagesFetched)
        assertEquals(listOf(null, "c1", "c2", "c3", "c4"), requestedCursors)
    }

    @Test
    fun fetchNextVisiblePage_stopsOnRepeatedOrNullCursor() = runBlocking {
        val repeatResult = StreamFeedPolicy.fetchNextVisiblePage(
            initialCursor = "c1",
            blockedCategories = setOf("Slots"),
            fetchPage = { listOf(channel("1", "Slots")) to "c1" }
        )
        assertTrue(repeatResult.channels.isEmpty())
        assertNull(repeatResult.nextCursor)
        assertFalse(repeatResult.hasMore)
        assertEquals(1, repeatResult.pagesFetched)

        val nullCursorResult = StreamFeedPolicy.fetchNextVisiblePage(
            initialCursor = null,
            blockedCategories = setOf("Slots"),
            fetchPage = { listOf(channel("1", "Slots")) to null }
        )
        assertTrue(nullCursorResult.channels.isEmpty())
        assertNull(nullCursorResult.nextCursor)
        assertFalse(nullCursorResult.hasMore)
        assertEquals(1, nullCursorResult.pagesFetched)
    }

    @Test
    fun fetchNextVisiblePage_stopsWhenVisiblePageRepeatsSeenCursor() = runBlocking {
        val result = StreamFeedPolicy.fetchNextVisiblePage(
            initialCursor = "c1",
            blockedCategories = emptySet(),
            fetchPage = { listOf(channel("1", "Gaming")) to "c1" }
        )
        assertEquals(listOf("1"), result.channels.map { it.id })
        assertNull(result.nextCursor)
        assertFalse(result.hasMore)
        assertEquals(1, result.pagesFetched)
    }

    @Test
    fun resolveSlotFetchAction_rejectedWhileStoppedReleasesOwnedSlotAndRefetchesOnResume() {
        // Activity stopped while slot 1 was fetching position 0 -> must release slot 1
        val stoppedAction = StreamFeedPolicy.resolveSlotFetchAction(
            requestSessionId = 1L,
            currentSessionId = 1L,
            requestToken = 7L,
            currentSlotRequestToken = 7L,
            isSamePlayerInstance = true,
            requestedPosition = 0,
            playerAssignedPosition = 0,
            currentPosition = 0,
            requestedSlug = "slug-1",
            currentSlugAtPosition = "slug-1",
            isFeedVisible = true,
            isActivityStarted = false,
            isPlaybackPermitted = false,
            hasValidUrl = true
        )
        assertEquals(StreamFeedPolicy.SlotFetchAction.REJECT_AND_RELEASE_SLOT, stoppedAction)

        // After slot is released (no slot assigned, no loaded stream), onResume re-fetches position 0
        val resumeAction = StreamFeedPolicy.resolveResumeAction(
            isFeedVisible = true,
            isActivityStarted = true,
            isPlaybackPermitted = true,
            needsReloadOnResume = false,
            isLoadingList = false,
            hasStreams = true,
            currentPosition = 0,
            hasCurrentSlotAssigned = false,
            hasCurrentSlotLoadedStream = false,
            hasCurrentSlotActiveFetch = false,
            shouldResumePausedPlayer = true
        )
        assertEquals(StreamFeedPolicy.ResumeAction.REFETCH_CURRENT_SLOT, resumeAction)

        // Even if a slot stayed assigned without a loaded stream, onResume must still re-fetch
        val unclaimedLoadResume = StreamFeedPolicy.resolveResumeAction(
            isFeedVisible = true,
            isActivityStarted = true,
            isPlaybackPermitted = true,
            needsReloadOnResume = false,
            isLoadingList = false,
            hasStreams = true,
            currentPosition = 0,
            hasCurrentSlotAssigned = true,
            hasCurrentSlotLoadedStream = false,
            hasCurrentSlotActiveFetch = false,
            shouldResumePausedPlayer = false
        )
        assertEquals(StreamFeedPolicy.ResumeAction.REFETCH_CURRENT_SLOT, unclaimedLoadResume)
    }

    @Test
    fun resolveSlotFetchAction_supersededRequestDoesNotReleaseNewSlotAssignment() {
        // Slot was reassigned to a newer request token -> old rejection must IGNORE without releasing
        val newerTokenAction = StreamFeedPolicy.resolveSlotFetchAction(
            requestSessionId = 1L,
            currentSessionId = 1L,
            requestToken = 7L,
            currentSlotRequestToken = 8L,
            isSamePlayerInstance = true,
            requestedPosition = 0,
            playerAssignedPosition = 0,
            currentPosition = 0,
            requestedSlug = "slug-1",
            currentSlugAtPosition = "slug-1",
            isFeedVisible = true,
            isActivityStarted = false,
            isPlaybackPermitted = false,
            hasValidUrl = true
        )
        assertEquals(StreamFeedPolicy.SlotFetchAction.IGNORE_DO_NOT_RELEASE, newerTokenAction)

        // Slot was reassigned to another position -> old rejection must IGNORE without releasing
        val reassignedPosAction = StreamFeedPolicy.resolveSlotFetchAction(
            requestSessionId = 1L,
            currentSessionId = 1L,
            requestToken = 7L,
            currentSlotRequestToken = 7L,
            isSamePlayerInstance = true,
            requestedPosition = 0,
            playerAssignedPosition = 2,
            currentPosition = 2,
            requestedSlug = "slug-1",
            currentSlugAtPosition = "slug-1",
            isFeedVisible = true,
            isActivityStarted = false,
            isPlaybackPermitted = false,
            hasValidUrl = true
        )
        assertEquals(StreamFeedPolicy.SlotFetchAction.IGNORE_DO_NOT_RELEASE, reassignedPosAction)
    }

    @Test
    fun resolveSlotFetchAction_arrivingBetweenOnPauseAndOnStop_doesNotPlay() {
        // Between onPause and onStop: View is visible and Activity is STARTED, but playback is NOT permitted
        val pausedAction = StreamFeedPolicy.resolveSlotFetchAction(
            requestSessionId = 1L,
            currentSessionId = 1L,
            requestToken = 3L,
            currentSlotRequestToken = 3L,
            isSamePlayerInstance = true,
            requestedPosition = 0,
            playerAssignedPosition = 0,
            currentPosition = 0,
            requestedSlug = "slug-1",
            currentSlugAtPosition = "slug-1",
            isFeedVisible = true,
            isActivityStarted = true,
            isPlaybackPermitted = false,
            hasValidUrl = true
        )
        assertEquals(StreamFeedPolicy.SlotFetchAction.REJECT_AND_RELEASE_SLOT, pausedAction)

        // Once Activity is RESUMED and playback permitted, current position plays normally
        val resumedFetchAction = StreamFeedPolicy.resolveSlotFetchAction(
            requestSessionId = 1L,
            currentSessionId = 1L,
            requestToken = 4L,
            currentSlotRequestToken = 4L,
            isSamePlayerInstance = true,
            requestedPosition = 0,
            playerAssignedPosition = 0,
            currentPosition = 0,
            requestedSlug = "slug-1",
            currentSlugAtPosition = "slug-1",
            isFeedVisible = true,
            isActivityStarted = true,
            isPlaybackPermitted = true,
            hasValidUrl = true
        )
        assertEquals(StreamFeedPolicy.SlotFetchAction.PLAY_CURRENT, resumedFetchAction)
    }

    @Test
    fun resolveResumeAction_deferredFilterReloadWithNonEmptyList_reloadsInsteadOfResumingStalePlayer() {
        val action = StreamFeedPolicy.resolveResumeAction(
            isFeedVisible = true,
            isActivityStarted = true,
            isPlaybackPermitted = true,
            needsReloadOnResume = true,
            isLoadingList = false,
            hasStreams = true,
            currentPosition = 0,
            hasCurrentSlotAssigned = true,
            hasCurrentSlotLoadedStream = true,
            hasCurrentSlotActiveFetch = false,
            shouldResumePausedPlayer = true
        )
        assertEquals(StreamFeedPolicy.ResumeAction.RELOAD_FEED, action)

        // Without deferred reload and with a loaded stream, resumes the loaded player cleanly
        val normalResume = StreamFeedPolicy.resolveResumeAction(
            isFeedVisible = true,
            isActivityStarted = true,
            isPlaybackPermitted = true,
            needsReloadOnResume = false,
            isLoadingList = false,
            hasStreams = true,
            currentPosition = 0,
            hasCurrentSlotAssigned = true,
            hasCurrentSlotLoadedStream = true,
            hasCurrentSlotActiveFetch = false,
            shouldResumePausedPlayer = true
        )
        assertEquals(StreamFeedPolicy.ResumeAction.RESUME_LOADED_PLAYER, normalResume)
    }
}

package dev.xacnio.kciktv.mobile.ui.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPlaybackPolicyTest {

    @Test
    fun shouldApplyStreamFetchResult_rejectsLateResponseAfterHideOrSessionBump() {
        // FEED-1: Valid active session matches everything
        assertTrue(
            FeedPlaybackPolicy.shouldApplyStreamFetchResult(
                requestSessionId = 1L,
                currentSessionId = 1L,
                isFeedVisible = true,
                requestedPosition = 2,
                currentPosition = 2,
                requestedSlug = "streamer-a",
                currentSlugAtPosition = "streamer-a",
                isSamePlayerInstance = true,
                isPlayerAssignedToPosition = true
            )
        )

        // FEED-1: Feed hidden & players released (session bumped to 2) -> late response MUST be dropped
        assertFalse(
            FeedPlaybackPolicy.shouldApplyStreamFetchResult(
                requestSessionId = 1L,
                currentSessionId = 2L,
                isFeedVisible = false,
                requestedPosition = 2,
                currentPosition = 2,
                requestedSlug = "streamer-a",
                currentSlugAtPosition = "streamer-a",
                isSamePlayerInstance = false,
                isPlayerAssignedToPosition = false
            )
        )

        // FEED-1: Feed resumed and recreated new Player instance in same slot -> old player ref rejected
        assertFalse(
            FeedPlaybackPolicy.shouldApplyStreamFetchResult(
                requestSessionId = 1L,
                currentSessionId = 2L,
                isFeedVisible = true,
                requestedPosition = 2,
                currentPosition = 2,
                requestedSlug = "streamer-a",
                currentSlugAtPosition = "streamer-a",
                isSamePlayerInstance = false,
                isPlayerAssignedToPosition = true
            )
        )
    }

    @Test
    fun shouldApplyStreamPreloadResult_rejectsStalePlayerOrReassignedSlot() {
        assertTrue(
            FeedPlaybackPolicy.shouldApplyStreamPreloadResult(
                requestSessionId = 3L,
                currentSessionId = 3L,
                isFeedVisible = true,
                requestedPosition = 5,
                requestedSlug = "next-stream",
                currentSlugAtPosition = "next-stream",
                isSamePlayerInstance = true,
                playerAssignedPosition = 5
            )
        )

        // Player reassigned to another position before preload returned
        assertFalse(
            FeedPlaybackPolicy.shouldApplyStreamPreloadResult(
                requestSessionId = 3L,
                currentSessionId = 3L,
                isFeedVisible = true,
                requestedPosition = 5,
                requestedSlug = "next-stream",
                currentSlugAtPosition = "next-stream",
                isSamePlayerInstance = true,
                playerAssignedPosition = 7
            )
        )

        // Session invalidated by releasePlayers()
        assertFalse(
            FeedPlaybackPolicy.shouldApplyStreamPreloadResult(
                requestSessionId = 3L,
                currentSessionId = 4L,
                isFeedVisible = true,
                requestedPosition = 5,
                requestedSlug = "next-stream",
                currentSlugAtPosition = "next-stream",
                isSamePlayerInstance = false,
                playerAssignedPosition = 5
            )
        )
    }

    @Test
    fun clipFeedResumeTracker_savesConsumesOnceAndClearsOnClipSwitchOrClose() {
        val tracker = FeedPlaybackPolicy.ClipFeedResumeTracker()

        // FEED-2: Watch clip-1 to 20s -> pauseAndHideFeed() saves 20_000ms
        tracker.save("clip-1", 20_000L)
        assertEquals("clip-1", tracker.pendingClipId)
        assertEquals(20_000L, tracker.pendingPositionMs)

        // Resume clip-1 -> consumes 20_000ms once, subsequent READY/PLAYING returns null
        assertEquals(20_000L, tracker.consumeForClip("clip-1"))
        assertNull(tracker.consumeForClip("clip-1"))

        // Switching to clip-2 clears saved resume for clip-1
        tracker.save("clip-1", 15_000L)
        tracker.onActiveClipChanged("clip-2")
        assertNull(tracker.consumeForClip("clip-1"))
        assertNull(tracker.consumeForClip("clip-2"))

        // closeFeed() clears any pending resume state
        tracker.save("clip-3", 12_000L)
        tracker.clear()
        assertNull(tracker.consumeForClip("clip-3"))

        // Position 0 or blank clip ID is ignored
        tracker.save("clip-4", 0L)
        assertNull(tracker.pendingClipId)
    }
}

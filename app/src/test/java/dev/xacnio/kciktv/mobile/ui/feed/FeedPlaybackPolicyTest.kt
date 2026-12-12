package dev.xacnio.kciktv.mobile.ui.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedPlaybackPolicyTest {

    private fun loadTarget(
        session: Long = 1L,
        visible: Boolean = true,
        current: Int = 2,
        slug: String? = "streamer-a",
        samePlayer: Boolean = true,
        slotPosition: Int = 2
    ) = FeedPlaybackPolicy.streamLoadTarget(
        requestSessionId = 1L, currentSessionId = session, isFeedVisible = visible,
        requestedPosition = 2, currentPosition = current, requestedSlug = "streamer-a",
        currentSlugAtPosition = slug, isSamePlayerInstance = samePlayer,
        playerAssignedPosition = slotPosition
    )

    @Test
    fun streamFetch_rejectsHiddenReleasedOrReassignedPlayers() {
        val ignore = FeedPlaybackPolicy.StreamLoadTarget.IGNORE
        assertEquals(ignore, loadTarget(visible = false))
        assertEquals(ignore, loadTarget(session = 2L))
        assertEquals(ignore, loadTarget(samePlayer = false))
        assertEquals(ignore, loadTarget(slotPosition = 3))
        assertEquals(ignore, loadTarget(slug = "streamer-b"))
        assertEquals(ignore, loadTarget(slug = null))
    }

    @Test
    fun streamFetch_usesCurrentPageAtCompletionEvenAfterRapidSwipeBack() {
        val playing = FeedPlaybackPolicy.StreamLoadTarget.CURRENT
        val preload = FeedPlaybackPolicy.StreamLoadTarget.PRELOAD
        assertEquals(playing, loadTarget(current = 2))
        assertEquals(preload, loadTarget(current = 3))
        assertEquals(playing, loadTarget(current = 2))
        assertEquals(FeedPlaybackPolicy.StreamLoadTarget.IGNORE, loadTarget(current = 3, session = 2L))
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

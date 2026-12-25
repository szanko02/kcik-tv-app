package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeferredLiveLoadPolicyTest {
    private val live = VodManager.PlaybackMode.LIVE

    @Test
    fun selectingFullVodClearsClipPauseButHonorsAnotherPauseDuringResolution() {
        val controls = PlaybackControlState()
        controls.setUserPaused(true)
        controls.onExplicitPlaybackStarted()
        assertFalse(controls.isUserPaused)

        controls.setUserPaused(true)
        val tracker = InitialPlaybackLoadTracker<String>()
        val vod = VodManager.PlaybackMode.VOD
        val allowed = controls.canStartPlaybackNow(false, false, false, true, false, false)
        assertEquals(
            InitialLoadDecision.DEFER_FOR_RESUME,
            tracker.onResolveCompleted(vod, "video", 1, vod, "video", 1, allowed, "url")
        )
        assertNull(tracker.consumeForResume(vod, "video", 1, allowed))
        controls.setUserPaused(false)
        assertEquals("url", tracker.consumeForResume(vod, "video", 1, !controls.isUserPaused)?.payload)
    }

    private fun pendingLive() = InitialPlaybackLoadTracker<String>().also { tracker ->
        assertEquals(
            InitialLoadDecision.DEFER_FOR_RESUME,
            tracker.onResolveCompleted(live, "a", 12L, live, "a", 12L, false, "url-a")
        )
    }

    @Test
    fun initialLiveUrlSurvivesPauseAndIsConsumedExactlyOnce() {
        val pending = pendingLive()
        assertNull(pending.consumeForResume(live, "a", 12L, false))
        assertEquals("url-a", pending.consumeForResume(live, "a", 12L, true)?.payload)
        assertNull(pending.consumeForResume(live, "a", 12L, true))
    }

    @Test
    fun newSessionChannelModeOrCloseDiscardsDeferredUrl() {
        for ((mode, slug, session) in listOf(
            Triple(live, "a", 13L),
            Triple(live, "b", 12L),
            Triple(VodManager.PlaybackMode.CLIP, "a", 12L)
        )) {
            val pending = pendingLive()
            assertNull(pending.consumeForResume(mode, slug, session, true))
            assertNull(pending.consumeForResume(live, "a", 12L, true))
        }
        val closed = pendingLive()
        closed.clear()
        assertNull(closed.consumeForResume(live, "a", 12L, true))
    }

    @Test
    fun validForegroundResolutionDoesNotArmASecondLoad() {
        val tracker = InitialPlaybackLoadTracker<String>()
        assertEquals(
            InitialLoadDecision.APPLY_NOW,
            tracker.onResolveCompleted(live, "a", 12L, live, "a", 12L, true, "url-a")
        )
        assertNull(tracker.consumeForResume(live, "a", 12L, true))
        assertEquals(
            InitialLoadDecision.DISCARD,
            tracker.onResolveCompleted(live, "a", 12L, live, "b", 13L, false, "url-a")
        )
        assertTrue(tracker.deferredLoad == null)
    }
}

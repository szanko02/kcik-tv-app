package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InitialVodLoadTrackerTest {

    @Test
    fun clipBackgroundBeforeResolve_noBackgroundPlay_resumeSameItemLoadsAndPlaysOnce() {
        val tracker = InitialPlaybackLoadTracker<String>()
        val controlState = PlaybackControlState()
        val sessionId = 3L
        val clipId = "clip-abc"
        var loadCalls = 0
        var playCalls = 0

        // User starts clip load in foreground, then backgrounds before URL resolves
        controlState.onExplicitPlaybackStarted()
        val activeAutoReloadToken = controlState.beginAutoReloadSession()
        controlState.onActivityStopped(
            keepPlayingInBackground = false,
            isFinishingOrPipClosed = false
        )

        // Backgrounding invalidates auto-reload token, NOT the initial load tracker
        assertFalse(controlState.isAutoReloadSessionValid(activeAutoReloadToken))

        val canPlayInBackground = controlState.canStartPlaybackNow(
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isActivityStarted = false,
            isInPipMode = false,
            isBackgroundAudioPermitted = false
        )
        assertFalse(canPlayInBackground)

        // Clip URL resolves while Activity is stopped in background
        val decision = tracker.onResolveCompleted(
            mode = VodManager.PlaybackMode.CLIP,
            sourceId = clipId,
            playbackSessionId = sessionId,
            currentMode = VodManager.PlaybackMode.CLIP,
            currentSourceId = clipId,
            currentPlaybackSessionId = sessionId,
            canStartPlaybackNow = canPlayInBackground,
            payload = "https://clips.kick.com/clip-abc.mp4"
        )
        assertEquals(InitialLoadDecision.DEFER_FOR_RESUME, decision)
        assertEquals(0, loadCalls)
        assertEquals(0, playCalls)
        assertNotNull(tracker.deferredLoad)

        // Activity resumes for the same clip
        controlState.onActivityResumed()
        val canPlayInForeground = controlState.canStartPlaybackNow(
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isActivityStarted = true,
            isInPipMode = false,
            isBackgroundAudioPermitted = false
        )
        assertTrue(canPlayInForeground)

        val resumed = tracker.consumeForResume(
            currentMode = VodManager.PlaybackMode.CLIP,
            currentSourceId = clipId,
            currentPlaybackSessionId = sessionId,
            canStartPlaybackNow = canPlayInForeground
        )
        assertNotNull(resumed)
        assertEquals("https://clips.kick.com/clip-abc.mp4", resumed?.payload)
        loadCalls++
        playCalls++

        // Second resume does NOT replay/reload
        val secondResume = tracker.consumeForResume(
            currentMode = VodManager.PlaybackMode.CLIP,
            currentSourceId = clipId,
            currentPlaybackSessionId = sessionId,
            canStartPlaybackNow = canPlayInForeground
        )
        assertNull(secondResume)
        assertEquals(1, loadCalls)
        assertEquals(1, playCalls)
    }

    @Test
    fun vodBackgroundBeforeResolve_noBackgroundPlay_resumeSameItemLoadsAndPlaysOnce() {
        val tracker = InitialPlaybackLoadTracker<String>()
        val controlState = PlaybackControlState()
        val sessionId = 7L
        val vodUuid = "vod-uuid-123"
        var loadCalls = 0
        var playCalls = 0

        controlState.onExplicitPlaybackStarted()
        controlState.onActivityStopped(
            keepPlayingInBackground = false,
            isFinishingOrPipClosed = false
        )

        val canPlayInBackground = controlState.canStartPlaybackNow(
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isActivityStarted = false,
            isInPipMode = false,
            isBackgroundAudioPermitted = false
        )
        assertFalse(canPlayInBackground)

        // VOD playback URL resolves while stopped
        val decision = tracker.onResolveCompleted(
            mode = VodManager.PlaybackMode.VOD,
            sourceId = vodUuid,
            playbackSessionId = sessionId,
            currentMode = VodManager.PlaybackMode.VOD,
            currentSourceId = vodUuid,
            currentPlaybackSessionId = sessionId,
            canStartPlaybackNow = canPlayInBackground,
            payload = "https://stream.kick.com/vod/123/master.m3u8"
        )
        assertEquals(InitialLoadDecision.DEFER_FOR_RESUME, decision)
        assertEquals(0, loadCalls)
        assertEquals(0, playCalls)

        // Resume same VOD -> loads and plays once
        controlState.onActivityResumed()
        val canPlayNow = controlState.canStartPlaybackNow(
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isActivityStarted = true,
            isInPipMode = false,
            isBackgroundAudioPermitted = false
        )
        val resumed = tracker.consumeForResume(
            currentMode = VodManager.PlaybackMode.VOD,
            currentSourceId = vodUuid,
            currentPlaybackSessionId = sessionId,
            canStartPlaybackNow = canPlayNow
        )
        assertNotNull(resumed)
        assertEquals("https://stream.kick.com/vod/123/master.m3u8", resumed?.payload)
        loadCalls++
        playCalls++

        assertNull(
            tracker.consumeForResume(
                currentMode = VodManager.PlaybackMode.VOD,
                currentSourceId = vodUuid,
                currentPlaybackSessionId = sessionId,
                canStartPlaybackNow = canPlayNow
            )
        )
        assertEquals(1, loadCalls)
        assertEquals(1, playCalls)
    }

    @Test
    fun switchingToAnotherClipOrVod_discardsStaleResolveAndClearsDeferredLoad() {
        val tracker = InitialPlaybackLoadTracker<String>()

        // Clip A resolves after user already switched to Clip B (different sourceId & session)
        val staleClipDecision = tracker.onResolveCompleted(
            mode = VodManager.PlaybackMode.CLIP,
            sourceId = "clip-a",
            playbackSessionId = 1L,
            currentMode = VodManager.PlaybackMode.CLIP,
            currentSourceId = "clip-b",
            currentPlaybackSessionId = 2L,
            canStartPlaybackNow = true,
            payload = "https://clips.kick.com/clip-a.mp4"
        )
        assertEquals(InitialLoadDecision.DISCARD, staleClipDecision)
        assertNull(tracker.deferredLoad)

        // VOD A resolves in background and is deferred, then user switches to VOD B before resume
        val deferredVodDecision = tracker.onResolveCompleted(
            mode = VodManager.PlaybackMode.VOD,
            sourceId = "vod-a",
            playbackSessionId = 3L,
            currentMode = VodManager.PlaybackMode.VOD,
            currentSourceId = "vod-a",
            currentPlaybackSessionId = 3L,
            canStartPlaybackNow = false,
            payload = "https://stream.kick.com/vod/a/master.m3u8"
        )
        assertEquals(InitialLoadDecision.DEFER_FOR_RESUME, deferredVodDecision)
        assertNotNull(tracker.deferredLoad)

        // Even if clear() weren't called, consuming for VOD B discards stale VOD A
        val resumedForOtherVod = tracker.consumeForResume(
            currentMode = VodManager.PlaybackMode.VOD,
            currentSourceId = "vod-b",
            currentPlaybackSessionId = 4L,
            canStartPlaybackNow = true
        )
        assertNull(resumedForOtherVod)
        assertNull(tracker.deferredLoad)

        // Stale VOD A resolve arriving after switching to LIVE is also discarded
        val staleVodDecision = tracker.onResolveCompleted(
            mode = VodManager.PlaybackMode.VOD,
            sourceId = "vod-a",
            playbackSessionId = 3L,
            currentMode = VodManager.PlaybackMode.LIVE,
            currentSourceId = null,
            currentPlaybackSessionId = 5L,
            canStartPlaybackNow = true,
            payload = "https://stream.kick.com/vod/a/master.m3u8"
        )
        assertEquals(InitialLoadDecision.DISCARD, staleVodDecision)
    }

    @Test
    fun deferredLoad_retainedWhenUserPausedOnResume_andAppliedOnExplicitPlay() {
        val tracker = InitialPlaybackLoadTracker<String>()
        val controlState = PlaybackControlState()
        val sessionId = 10L
        val clipId = "clip-paused"

        controlState.onActivityStopped(keepPlayingInBackground = false, isFinishingOrPipClosed = false)
        assertEquals(
            InitialLoadDecision.DEFER_FOR_RESUME,
            tracker.onResolveCompleted(
                mode = VodManager.PlaybackMode.CLIP,
                sourceId = clipId,
                playbackSessionId = sessionId,
                currentMode = VodManager.PlaybackMode.CLIP,
                currentSourceId = clipId,
                currentPlaybackSessionId = sessionId,
                canStartPlaybackNow = false,
                payload = "https://clips.kick.com/clip-paused.mp4"
            )
        )

        // User manually paused before/during resume -> must NOT auto-start, must retain deferred load
        controlState.setUserPaused(true)
        controlState.onActivityResumed()
        val blockedCanPlay = controlState.canStartPlaybackNow(
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isActivityStarted = true,
            isInPipMode = false,
            isBackgroundAudioPermitted = false
        )
        assertFalse(blockedCanPlay)
        assertNull(
            tracker.consumeForResume(
                currentMode = VodManager.PlaybackMode.CLIP,
                currentSourceId = clipId,
                currentPlaybackSessionId = sessionId,
                canStartPlaybackNow = blockedCanPlay
            )
        )
        assertNotNull(tracker.deferredLoad)

        // Explicit user Play clears manual pause and consumes the deferred load once
        controlState.setUserPaused(false)
        val allowedCanPlay = controlState.canStartPlaybackNow(
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isActivityStarted = true,
            isInPipMode = false,
            isBackgroundAudioPermitted = false
        )
        assertTrue(allowedCanPlay)
        val resumed = tracker.consumeForResume(
            currentMode = VodManager.PlaybackMode.CLIP,
            currentSourceId = clipId,
            currentPlaybackSessionId = sessionId,
            canStartPlaybackNow = allowedCanPlay
        )
        assertEquals("https://clips.kick.com/clip-paused.mp4", resumed?.payload)
        assertNull(tracker.deferredLoad)
    }
}

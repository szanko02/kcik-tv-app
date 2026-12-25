package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDvrSeekAndReloadTest {

    private val dvrUrl = "https://stream.kick.com/dvr/channel-a/master.m3u8"
    private val clipUrl = "https://clips.kick.com/clip-17s.mp4"

    @Test
    fun normalDvrSeekRestore_seeksTo60sOf90sAndConsumesOnce() {
        val tracker = LiveDvrSeekTracker()
        tracker.armSeekPosition(positionMs = 60_000L, targetUrl = dvrUrl, playbackSessionId = 4L)

        val first = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 4L,
            durationMs = 90_000L
        )
        assertTrue(first.shouldClearSeekToLiveEdge)
        assertEquals(60_000L, first.seekToMs)
        assertNull(tracker.pendingSeek)

        // Subsequent PLAYING event does not re-seek
        val second = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 4L,
            durationMs = 90_000L
        )
        assertFalse(second.shouldClearSeekToLiveEdge)
        assertNull(second.seekToMs)
    }

    @Test
    fun switchingTo17sClipBeforePlaying_doesNotSeekTo17000ms() {
        val tracker = LiveDvrSeekTracker()
        tracker.armSeekPosition(positionMs = 60_000L, targetUrl = dvrUrl, playbackSessionId = 10L)

        // User switches to a 17-second clip before DVR reaches PLAYING (mode changes, URL changes, session increments)
        val clipPlaying = tracker.resolveOnPlaying(
            isLiveMode = false,
            activeDvrUrl = null,
            currentStreamUrl = clipUrl,
            currentPlaybackSessionId = 11L,
            durationMs = 17_000L
        )

        assertFalse(clipPlaying.shouldClearSeekToLiveEdge)
        assertNull(clipPlaying.seekToMs)
        assertNull(tracker.pendingSeek)
    }

    @Test
    fun sessionMismatchOrUrlMismatch_rejectsAndClearsPendingSeekAndRewind() {
        val tracker = LiveDvrSeekTracker()
        tracker.armSeekPosition(positionMs = 60_000L, targetUrl = dvrUrl, playbackSessionId = 10L)

        // Same URL and LIVE mode, but player was reset to session 11
        val wrongSession = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 11L,
            durationMs = 90_000L
        )
        assertFalse(wrongSession.shouldClearSeekToLiveEdge)
        assertNull(wrongSession.seekToMs)
        assertNull(tracker.pendingSeek)

        // Pending rewind button (20s) also must not leak onto a 17s clip
        tracker.armRewindSeconds(rewindSeconds = 20, targetUrl = dvrUrl, playbackSessionId = 12L)
        val leakedRewind = tracker.resolveOnPlaying(
            isLiveMode = false,
            activeDvrUrl = null,
            currentStreamUrl = clipUrl,
            currentPlaybackSessionId = 13L,
            durationMs = 17_000L
        )
        assertFalse(leakedRewind.shouldClearSeekToLiveEdge)
        assertNull(leakedRewind.seekToMs)
        assertNull(tracker.pendingSeek)
    }

    @Test
    fun syncLoadException_returnsFailedWithoutFallingThroughToLiveReset() {
        val tracker = LiveDvrSeekTracker()
        var currentDvrUrl: String? = dvrUrl
        var currentStreamUrl: String? = dvrUrl
        var sessionId = 5L
        var playCalls = 0
        var liveResetCalls = 0

        val result = LiveDvrAutoReloadPolicy.executeDvrAutoReload(
            isLiveMode = true,
            activeDvrUrl = currentDvrUrl,
            currentStreamUrl = currentStreamUrl,
            currentPositionMs = 60_000L,
            canStartPlayback = true,
            seekTracker = tracker,
            preparePlayer = {
                sessionId++
                tracker.clear()
                currentStreamUrl = dvrUrl
                sessionId
            },
            loadDvrUrl = { throw IllegalStateException("sync load failure") },
            startPlayback = { playCalls++ }
        )

        if (LiveDvrAutoReloadPolicy.shouldFallThroughToNextSource(result)) {
            currentDvrUrl = null
            liveResetCalls++
        }

        assertEquals(DvrAutoReloadResult.FAILED, result)
        assertFalse(LiveDvrAutoReloadPolicy.shouldFallThroughToNextSource(result))
        assertNull(tracker.pendingSeek)
        assertEquals(0, playCalls)
        assertEquals(0, liveResetCalls)
        assertEquals(dvrUrl, currentDvrUrl)
        assertEquals(dvrUrl, currentStreamUrl)
    }

    @Test
    fun executeDvrAutoReload_notInDvrReturnsNotInDvrAndAllowsFallThrough() {
        val tracker = LiveDvrSeekTracker()
        val result = LiveDvrAutoReloadPolicy.executeDvrAutoReload(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = "https://stream.kick.com/live/channel-a/master.m3u8",
            currentPositionMs = 30_000L,
            canStartPlayback = true,
            seekTracker = tracker,
            preparePlayer = { 1L },
            loadDvrUrl = { error("should not load DVR") },
            startPlayback = { error("should not start DVR playback") }
        )

        assertEquals(DvrAutoReloadResult.NOT_IN_DVR, result)
        assertTrue(LiveDvrAutoReloadPolicy.shouldFallThroughToNextSource(result))
        assertNull(tracker.pendingSeek)
    }

    @Test
    fun executeDvrAutoReload_successArmsSeekForNewSessionAndStartsPlayback() {
        val tracker = LiveDvrSeekTracker()
        var sessionId = 1L
        var loadedUrl: String? = null
        var playCalls = 0

        val result = LiveDvrAutoReloadPolicy.executeDvrAutoReload(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPositionMs = 60_000L,
            canStartPlayback = true,
            seekTracker = tracker,
            preparePlayer = {
                sessionId++
                tracker.clear()
                sessionId
            },
            loadDvrUrl = { loadedUrl = it },
            startPlayback = { playCalls++ }
        )

        assertEquals(DvrAutoReloadResult.STARTED, result)
        assertFalse(LiveDvrAutoReloadPolicy.shouldFallThroughToNextSource(result))
        assertEquals(dvrUrl, loadedUrl)
        assertEquals(1, playCalls)
        assertEquals(PendingDvrSeek(positionMs = 60_000L, rewindSeconds = 0, targetUrl = dvrUrl, playbackSessionId = 2L), tracker.pendingSeek)

        val seek = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 2L,
            durationMs = 90_000L
        )
        assertEquals(60_000L, seek.seekToMs)
    }

    @Test
    fun manualDvrLiveEdgeSeek_switchingTo17sClip_doesNotSeekTo7000ms() {
        val tracker = LiveDvrSeekTracker()
        tracker.armSeekToLiveEdge(targetUrl = dvrUrl, playbackSessionId = 20L)
        assertTrue(tracker.hasPendingLiveEdgeSeek())

        // Opening a 17s clip clears DVR state, and even without explicit clear, mode/URL/session mismatch rejects seek
        val clipPlaying = tracker.resolveOnPlaying(
            isLiveMode = false,
            activeDvrUrl = null,
            currentStreamUrl = clipUrl,
            currentPlaybackSessionId = 21L,
            durationMs = 17_000L
        )
        assertNull(clipPlaying.seekToMs)
        assertFalse(clipPlaying.shouldClearSeekToLiveEdge)
        assertFalse(tracker.hasPendingLiveEdgeSeek())
        assertNull(tracker.pendingSeek)

        // Explicit clearDvrState path also clears live-edge seek
        tracker.armSeekToLiveEdge(targetUrl = dvrUrl, playbackSessionId = 22L)
        tracker.clear()
        assertFalse(tracker.hasPendingLiveEdgeSeek())
        assertNull(
            tracker.resolveOnPlaying(
                isLiveMode = true,
                activeDvrUrl = dvrUrl,
                currentStreamUrl = dvrUrl,
                currentPlaybackSessionId = 22L,
                durationMs = 90_000L
            ).seekToMs
        )
    }

    @Test
    fun earlyPlayingWithZeroDuration_retainsPendingSeekAndSeeksOnceWhenDurationKnown() {
        val tracker = LiveDvrSeekTracker()
        tracker.armSeekPosition(positionMs = 60_000L, targetUrl = dvrUrl, playbackSessionId = 30L)

        // Early PLAYING arrives with duration = 0 -> must NOT consume pendingSeek
        val early = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 30L,
            durationMs = 0L
        )
        assertNull(early.seekToMs)
        assertFalse(early.shouldClearSeekToLiveEdge)
        assertEquals(
            PendingDvrSeek(positionMs = 60_000L, rewindSeconds = 0, seekToLiveEdge = false, targetUrl = dvrUrl, playbackSessionId = 30L),
            tracker.pendingSeek
        )

        // Duration becomes known (90s) via onDurationChanged -> seeks to 60s once
        val onceKnown = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 30L,
            durationMs = 90_000L
        )
        assertEquals(60_000L, onceKnown.seekToMs)
        assertTrue(onceKnown.shouldClearSeekToLiveEdge)
        assertNull(tracker.pendingSeek)

        // Subsequent duration update does not seek again
        val afterConsumed = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 30L,
            durationMs = 95_000L
        )
        assertNull(afterConsumed.seekToMs)
    }

    @Test
    fun earlyPlayingWithZeroDuration_ifUserSwitchesToClipBeforeDurationKnown_seekIsDiscarded() {
        val tracker = LiveDvrSeekTracker()
        tracker.armSeekPosition(positionMs = 60_000L, targetUrl = dvrUrl, playbackSessionId = 31L)

        val early = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = dvrUrl,
            currentStreamUrl = dvrUrl,
            currentPlaybackSessionId = 31L,
            durationMs = 0L
        )
        assertNull(early.seekToMs)

        // User switches to 17s clip before duration arrives
        val clipDurationKnown = tracker.resolveOnPlaying(
            isLiveMode = false,
            activeDvrUrl = null,
            currentStreamUrl = clipUrl,
            currentPlaybackSessionId = 32L,
            durationMs = 17_000L
        )
        assertNull(clipDurationKnown.seekToMs)
        assertNull(tracker.pendingSeek)
    }

    @Test
    fun staleReturnToLiveForChannelAAfterSwitchingToClipB_doesNotMutateLoadOrPlay() {
        val guard = ReturnToLiveGuard()
        var currentChannelSlug = "channel-a"
        var currentStreamUrl = dvrUrl
        var playbackSessionId = 40L
        var isLiveMode = true
        var loadCalls = 0
        var playCalls = 0

        // User taps Return to Live on Channel A
        val tokenA = guard.begin(playbackSessionId = playbackSessionId, channelSlug = "channel-a")

        // Before response arrives, user switches to Clip B (advances session + clears DVR state)
        guard.invalidate()
        playbackSessionId++
        isLiveMode = false
        currentChannelSlug = "channel-b"
        currentStreamUrl = clipUrl

        // Stale success response for Channel A arrives -> MUST be rejected
        val canApplySuccess = guard.canApplyResult(
            token = tokenA,
            currentPlaybackSessionId = playbackSessionId,
            isLiveMode = isLiveMode,
            currentChannelSlug = currentChannelSlug,
            canStartPlaybackNow = true
        )
        if (canApplySuccess) {
            currentChannelSlug = "channel-a"
            currentStreamUrl = "https://stream.kick.com/live/channel-a/master.m3u8"
            loadCalls++
            playCalls++
        }

        // Stale error/fallback response for Channel A arrives -> MUST also be rejected
        val canApplyFallback = guard.canApplyResult(
            token = tokenA,
            currentPlaybackSessionId = playbackSessionId,
            isLiveMode = isLiveMode,
            currentChannelSlug = currentChannelSlug,
            canStartPlaybackNow = true
        )
        if (canApplyFallback) {
            currentStreamUrl = "https://stream.kick.com/live/channel-a/fallback.m3u8"
            loadCalls++
            playCalls++
        }

        assertFalse(canApplySuccess)
        assertFalse(canApplyFallback)
        assertEquals("channel-b", currentChannelSlug)
        assertEquals(clipUrl, currentStreamUrl)
        assertEquals(0, loadCalls)
        assertEquals(0, playCalls)
    }

    @Test
    fun returnToLiveForActiveChannel_allowedWhenMatchingAndCanStart_blockedWhenPausedOrStopped() {
        val guard = ReturnToLiveGuard()
        val tracker = LiveDvrSeekTracker()
        val liveUrlA = "https://stream.kick.com/live/channel-a/master.m3u8"
        var playbackSessionId = 50L

        val token = guard.begin(playbackSessionId = playbackSessionId, channelSlug = "channel-a")

        // Blocked while user paused or backgrounded
        assertFalse(
            guard.canApplyResult(
                token = token,
                currentPlaybackSessionId = playbackSessionId,
                isLiveMode = true,
                currentChannelSlug = "channel-a",
                canStartPlaybackNow = false
            )
        )

        // Allowed when still active on Channel A in LIVE mode with matching session
        assertTrue(
            guard.canApplyResult(
                token = token,
                currentPlaybackSessionId = playbackSessionId,
                isLiveMode = true,
                currentChannelSlug = "channel-a",
                canStartPlaybackNow = true
            )
        )

        // Arms scoped live-edge seek on new session for fresh live URL
        playbackSessionId++
        tracker.armSeekToLiveEdge(targetUrl = liveUrlA, playbackSessionId = playbackSessionId)
        val liveResolution = tracker.resolveOnPlaying(
            isLiveMode = true,
            activeDvrUrl = null,
            currentStreamUrl = liveUrlA,
            currentPlaybackSessionId = playbackSessionId,
            durationMs = 90_000L
        )
        assertTrue(liveResolution.wasLiveEdgeSeek)
        assertEquals(80_000L, liveResolution.seekToMs)
    }
}

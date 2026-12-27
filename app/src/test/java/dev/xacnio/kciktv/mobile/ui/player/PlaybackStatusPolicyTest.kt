package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStatusPolicyTest {

    @Test
    fun behindLiveInDvr_showsDvrStateEvenWhenUsingMetadataTime() {
        val now = 1_000_000L
        val created = now - 120_000L // 120s live elapsed
        val state = PlaybackStatusPolicy.compute(
            isDvrActive = true,
            isReturningToLive = false,
            isUsingMetadataTime = true,
            streamCreatedAtMillis = created,
            nowMs = now,
            positionMs = 90_000L, // 30s behind live (> 10s tolerance)
            durationMs = 120_000L
        )

        assertTrue(state.isBehindLive)
        assertFalse(state.shouldReturnToLive)
        assertFalse(state.shouldUpdateLiveUptimeFromClock)
        assertFalse(state.shouldUpdateLiveUptimeFromMetadata)
    }

    @Test
    fun nearLiveEdgeInDvr_triggersReturnToLiveEvenWhenUsingMetadataTime() {
        val now = 1_000_000L
        val created = now - 120_000L
        val state = PlaybackStatusPolicy.compute(
            isDvrActive = true,
            isReturningToLive = false,
            isUsingMetadataTime = true,
            streamCreatedAtMillis = created,
            nowMs = now,
            positionMs = 118_000L, // 2s buffer left (< 5s), duration 120s (> 30s)
            durationMs = 120_000L
        )

        assertFalse(state.isBehindLive)
        assertTrue(state.shouldReturnToLive)
        assertFalse(state.shouldUpdateLiveUptimeFromClock)
        assertTrue(state.shouldUpdateLiveUptimeFromMetadata)
    }

    @Test
    fun nearLiveEdgeInDvr_doesNotRetriggerWhileAlreadyReturning() {
        val now = 1_000_000L
        val created = now - 120_000L
        val state = PlaybackStatusPolicy.compute(
            isDvrActive = true,
            isReturningToLive = true,
            isUsingMetadataTime = true,
            streamCreatedAtMillis = created,
            nowMs = now,
            positionMs = 118_000L,
            durationMs = 120_000L
        )

        assertFalse(state.isBehindLive)
        assertFalse(state.shouldReturnToLive)
    }

    @Test
    fun nearLiveEdgeInDvr_preservesManualPause() {
        val now = 1_000_000L
        val state = PlaybackStatusPolicy.compute(
            isDvrActive = true,
            isReturningToLive = false,
            isUsingMetadataTime = false,
            streamCreatedAtMillis = now - 120_000L,
            nowMs = now,
            positionMs = 118_000L,
            durationMs = 120_000L,
            isPlaybackPaused = true
        )

        assertTrue(state.showDvrControls)
        assertFalse(state.shouldReturnToLive)
        assertFalse(state.shouldUpdateLiveUptimeFromClock)
        assertFalse(state.shouldUpdateLiveUptimeFromMetadata)
    }

    @Test
    fun liveMode_clockUpdatesOnlyWhenNotUsingMetadataTime() {
        val now = 1_000_000L
        val created = now - 60_000L

        val withClock = PlaybackStatusPolicy.compute(
            isDvrActive = false,
            isReturningToLive = false,
            isUsingMetadataTime = false,
            streamCreatedAtMillis = created,
            nowMs = now,
            positionMs = 60_000L,
            durationMs = 60_000L
        )
        assertFalse(withClock.isBehindLive)
        assertFalse(withClock.shouldReturnToLive)
        assertTrue(withClock.shouldUpdateLiveUptimeFromClock)
        assertTrue(withClock.shouldUpdateLiveUptimeFromMetadata)

        val withMetadata = PlaybackStatusPolicy.compute(
            isDvrActive = false,
            isReturningToLive = false,
            isUsingMetadataTime = true,
            streamCreatedAtMillis = created,
            nowMs = now,
            positionMs = 60_000L,
            durationMs = 60_000L
        )
        assertFalse(withMetadata.isBehindLive)
        assertFalse(withMetadata.shouldReturnToLive)
        assertFalse(withMetadata.shouldUpdateLiveUptimeFromClock)
        assertTrue(withMetadata.shouldUpdateLiveUptimeFromMetadata)
    }

    @Test
    fun constants_matchExpectedThresholds() {
        assertEquals(10_000L, PlaybackStatusPolicy.LIVE_EDGE_TOLERANCE_MS)
        assertEquals(5_000L, PlaybackStatusPolicy.RETURN_TO_LIVE_BUFFER_MS)
        assertEquals(30_000L, PlaybackStatusPolicy.MIN_DVR_AUTO_RETURN_DURATION_MS)
        assertEquals(1_000L, PlaybackStatusPolicy.LATENCY_UPDATE_INTERVAL_MS)
    }

    @Test
    fun formatLiveLatency_formatsValidAndRejectsNegative() {
        assertNull(PlaybackStatusPolicy.formatLiveLatency(-1L))
        assertNull(PlaybackStatusPolicy.formatLiveLatency(-500L))
        assertEquals("0.0s", PlaybackStatusPolicy.formatLiveLatency(0L))
        assertEquals("1.8s", PlaybackStatusPolicy.formatLiveLatency(1_840L))
        assertEquals("2.4s", PlaybackStatusPolicy.formatLiveLatency(2_400L))
        assertEquals("12.5s", PlaybackStatusPolicy.formatLiveLatency(12_500L))
    }

    @Test
    fun computeLatencyState_pollsAndShowsInActiveTrueLiveMode() {
        val state = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = true,
            isTrueLive = true,
            isVodPlaying = false,
            isMiniPlayer = false,
            isInPip = false,
            isTheatreMode = false,
            isStreamActive = true,
            isPlaybackPaused = false,
            isHostActive = true,
            liveLatencyMs = 2_420L
        )

        assertTrue(state.shouldPoll)
        assertTrue(state.shouldShow)
        assertEquals("2.4s", state.formattedText)
    }

    @Test
    fun computeLatencyState_keepsPollingWhileWaitingForInitialLatencySample() {
        val state = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = true,
            isTrueLive = true,
            isVodPlaying = false,
            isMiniPlayer = false,
            isInPip = false,
            isTheatreMode = false,
            isStreamActive = true,
            isPlaybackPaused = false,
            isHostActive = true,
            liveLatencyMs = -1L
        )

        assertTrue(state.shouldPoll)
        assertFalse(state.shouldShow)
        assertNull(state.formattedText)
    }

    @Test
    fun computeLatencyState_stopsPollingAndHidesOnPauseVodDvrOrBackground() {
        val paused = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = true,
            isTrueLive = true,
            isVodPlaying = false,
            isMiniPlayer = false,
            isInPip = false,
            isTheatreMode = false,
            isStreamActive = true,
            isPlaybackPaused = true,
            isHostActive = true,
            liveLatencyMs = 2_100L
        )
        assertFalse(paused.shouldPoll)
        assertFalse(paused.shouldShow)

        val vod = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = true,
            isTrueLive = false,
            isVodPlaying = true,
            isMiniPlayer = false,
            isInPip = false,
            isTheatreMode = false,
            isStreamActive = true,
            isPlaybackPaused = false,
            isHostActive = true,
            liveLatencyMs = 2_100L
        )
        assertFalse(vod.shouldPoll)
        assertFalse(vod.shouldShow)

        val dvr = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = true,
            isTrueLive = false,
            isVodPlaying = false,
            isMiniPlayer = false,
            isInPip = false,
            isTheatreMode = false,
            isStreamActive = true,
            isPlaybackPaused = false,
            isHostActive = true,
            liveLatencyMs = 2_100L
        )
        assertFalse(dvr.shouldPoll)
        assertFalse(dvr.shouldShow)

        val stoppedHost = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = true,
            isTrueLive = true,
            isVodPlaying = false,
            isMiniPlayer = false,
            isInPip = false,
            isTheatreMode = false,
            isStreamActive = true,
            isPlaybackPaused = false,
            isHostActive = false,
            liveLatencyMs = 2_100L
        )
        assertFalse(stoppedHost.shouldPoll)
        assertFalse(stoppedHost.shouldShow)

        val disabled = PlaybackStatusPolicy.computeLatencyState(
            latencyLabelEnabled = false,
            isTrueLive = true,
            isVodPlaying = false,
            isMiniPlayer = false,
            isInPip = false,
            isTheatreMode = false,
            isStreamActive = true,
            isPlaybackPaused = false,
            isHostActive = true,
            liveLatencyMs = 2_100L
        )
        assertFalse(disabled.shouldPoll)
        assertFalse(disabled.shouldShow)
    }

    @Test
    fun shouldShowReturnToLiveForVod_onlyForLiveInProgressVodOnLiveChannel() {
        assertTrue(
            PlaybackStatusPolicy.shouldShowReturnToLiveForVod(
                isVodMode = true,
                videoIsLive = true,
                channelIsLive = true
            )
        )
        // Offline channel with stale videoIsLive=true -> MUST be hidden
        assertFalse(
            PlaybackStatusPolicy.shouldShowReturnToLiveForVod(
                isVodMode = true,
                videoIsLive = true,
                channelIsLive = false
            )
        )
        // Finished past VOD on a live channel -> MUST be hidden
        assertFalse(
            PlaybackStatusPolicy.shouldShowReturnToLiveForVod(
                isVodMode = true,
                videoIsLive = false,
                channelIsLive = true
            )
        )
        // Finished VOD on offline channel -> MUST be hidden
        assertFalse(
            PlaybackStatusPolicy.shouldShowReturnToLiveForVod(
                isVodMode = true,
                videoIsLive = false,
                channelIsLive = false
            )
        )
        // Clip mode -> MUST be hidden
        assertFalse(
            PlaybackStatusPolicy.shouldShowReturnToLiveForVod(
                isVodMode = false,
                videoIsLive = true,
                channelIsLive = true
            )
        )
    }
}

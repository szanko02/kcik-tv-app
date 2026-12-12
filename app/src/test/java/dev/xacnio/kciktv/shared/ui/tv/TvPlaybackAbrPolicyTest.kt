package dev.xacnio.kciktv.shared.ui.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPlaybackAbrPolicyTest {

    @Test
    fun isMeteredMobileOrHotspot_detectsCellularAndMeteredWifiHotspot() {
        // Direct cellular SIM data
        assertTrue(
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = true,
                isActiveNetworkMetered = true,
                hasNotMeteredCapability = false
            )
        )
        assertTrue(
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = true,
                isActiveNetworkMetered = false,
                hasNotMeteredCapability = true
            )
        )

        // Android TV connected over Wi-Fi to an Android/iOS mobile hotspot (ANDROID_METERED)
        assertTrue(
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = false,
                isActiveNetworkMetered = true,
                hasNotMeteredCapability = false
            )
        )
        assertTrue(
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = false,
                isActiveNetworkMetered = true,
                hasNotMeteredCapability = true
            )
        )
        assertTrue(
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = false,
                isActiveNetworkMetered = false,
                hasNotMeteredCapability = false
            )
        )

        // Normal unmetered home Wi-Fi or Ethernet
        assertFalse(
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = false,
                isActiveNetworkMetered = false,
                hasNotMeteredCapability = true
            )
        )
    }

    @Test
    fun parseQualityLimitHeight_normalizesTvAndMobileFormats() {
        assertEquals(1080, TvPlaybackAbrPolicy.parseQualityLimitHeight("1080"))
        assertEquals(1080, TvPlaybackAbrPolicy.parseQualityLimitHeight("1080p"))
        assertEquals(720, TvPlaybackAbrPolicy.parseQualityLimitHeight("720"))
        assertEquals(720, TvPlaybackAbrPolicy.parseQualityLimitHeight(" 720P "))
        assertEquals(480, TvPlaybackAbrPolicy.parseQualityLimitHeight("480p"))
        assertEquals(360, TvPlaybackAbrPolicy.parseQualityLimitHeight("360"))

        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight(null))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight(""))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("   "))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("none"))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("NONE"))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("unlimited"))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("auto"))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("-1"))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("0"))
        assertNull(TvPlaybackAbrPolicy.parseQualityLimitHeight("corrupt"))
    }

    @Test
    fun pruneAndCountRecentRebuffers_evictsExpiredAndCountsRollingWindow() {
        val timestamps = mutableListOf(1_000L, 10_000L, 30_000L)
        val countAt50s = TvPlaybackAbrPolicy.pruneAndCountRecentRebuffers(
            timestampsMs = timestamps,
            nowElapsedMs = 50_000L,
            windowMs = 45_000L
        )
        // 1_000L is older than 50_000 - 45_000 = 5_000L, so only 10_000L and 30_000L remain
        assertEquals(2, countAt50s)
        assertEquals(listOf(10_000L, 30_000L), timestamps)
    }

    @Test
    fun shouldUseHighStabilityBuffer_activatesOnMeteredHotspotOrRepeatedRebuffers() {
        // Unmetered link with 0 or 1 transient rebuffer stays in standard low-latency mode
        assertFalse(TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(isMeteredHotspot = false, recentRebufferCount = 0))
        assertFalse(TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(isMeteredHotspot = false, recentRebufferCount = 1))

        // Unmarked 4G/LTE router hitting >= 2 rebuffers in rolling window promotes to high stability
        assertTrue(TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(isMeteredHotspot = false, recentRebufferCount = 2))
        assertTrue(TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(isMeteredHotspot = false, recentRebufferCount = 4))

        // Metered phone hotspot starts in high stability immediately (0 rebuffers required)
        assertTrue(TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(isMeteredHotspot = true, recentRebufferCount = 0))
    }

    @Test
    fun resolveLiveBufferConfig_neverUsesRebufferToLiveAndAdjustsBufferAndLowLatency() {
        val standard = TvPlaybackAbrPolicy.resolveLiveBufferConfig(highStability = false)
        assertFalse("rebufferToLive must be false to prevent HLS source teardown on underrun", standard.rebufferToLive)
        assertTrue(standard.liveLowLatencyEnabled)
        assertEquals(2_000L, standard.initialBufferDurationMs)
        assertTrue(standard.resumeNetworkRecovery)

        val hotspot = TvPlaybackAbrPolicy.resolveLiveBufferConfig(highStability = true)
        assertFalse("rebufferToLive must be false on hotspot", hotspot.rebufferToLive)
        assertFalse("liveLowLatencyEnabled must be disabled on hotspot/jittery sessions", hotspot.liveLowLatencyEnabled)
        assertEquals(3_500L, hotspot.initialBufferDurationMs)
        assertTrue(hotspot.resumeNetworkRecovery)

        // IVS 1.52.0 JNI bounds check: setInitialBufferDuration accepts [100ms, 5000ms]
        assertTrue(standard.initialBufferDurationMs in 100L..5_000L)
        assertTrue(hotspot.initialBufferDurationMs in 100L..5_000L)
    }

    @Test
    fun computeCatchUpPlaybackRate_disablesSpeedUpOnHotspotOrThinBufferAndUsesGentleRate() {
        // High-stability (hotspot) always stays at 1.0f regardless of latency or buffer
        assertEquals(
            1.0f,
            TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                catchUpMode = "high",
                highStability = true,
                liveLatencyMs = 9_000L,
                bufferHealthMs = 6_000L,
                currentRate = 1.04f
            ),
            0.0001f
        )

        // Mode "off" always returns 1.0f
        assertEquals(
            1.0f,
            TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                catchUpMode = "off",
                highStability = false,
                liveLatencyMs = 12_000L,
                bufferHealthMs = 8_000L,
                currentRate = 1.0f
            ),
            0.0001f
        )

        // High latency with thin buffer (< 4.0s) must NOT start speeding up
        assertEquals(
            1.0f,
            TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                catchUpMode = "low",
                highStability = false,
                liveLatencyMs = 8_000L,
                bufferHealthMs = 2_500L,
                currentRate = 1.0f
            ),
            0.0001f
        )

        // Active catch-up immediately drops to 1.0f when buffer drops below 2.0s safety floor
        assertEquals(
            1.0f,
            TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                catchUpMode = "low",
                highStability = false,
                liveLatencyMs = 7_500L,
                bufferHealthMs = 1_500L,
                currentRate = 1.04f
            ),
            0.0001f
        )

        // High latency + healthy buffer (>= 4.0s) uses gentle 1.04f (not 1.10f)
        assertEquals(
            1.04f,
            TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                catchUpMode = "low",
                highStability = false,
                liveLatencyMs = 7_500L,
                bufferHealthMs = 4_500L,
                currentRate = 1.0f
            ),
            0.0001f
        )

        // Hysteresis: keeps 1.04f between stop (3.0s) and start (6.0s) while buffer >= 2.0s
        assertEquals(
            1.04f,
            TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                catchUpMode = "low",
                highStability = false,
                liveLatencyMs = 4_200L,
                bufferHealthMs = 2_800L,
                currentRate = 1.04f
            ),
            0.0001f
        )

        // Returns to 1.0f once caught up below stopThreshold (< 3.0s)
        assertEquals(
            1.0f,
            TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                catchUpMode = "low",
                highStability = false,
                liveLatencyMs = 2_500L,
                bufferHealthMs = 2_500L,
                currentRate = 1.04f
            ),
            0.0001f
        )
    }

    @Test
    fun shouldTriggerStallRetry_firesOnlyOnSustainedZeroFrameAndZeroPositionFreeze() {
        // Advancing decoded frames -> never stalled even if position delta is 0
        assertFalse(
            TvPlaybackAbrPolicy.shouldTriggerStallRetry(
                isPlayingState = true,
                decodedFramesDelta = 30,
                renderedFramesDelta = 30,
                positionDeltaMs = 0L,
                consecutiveStallTicks = 20
            )
        )

        // Audio-only or transient 0-decoded-video where playhead position advances -> never stalled
        assertFalse(
            TvPlaybackAbrPolicy.shouldTriggerStallRetry(
                isPlayingState = true,
                decodedFramesDelta = 0,
                renderedFramesDelta = 0,
                positionDeltaMs = 980L,
                consecutiveStallTicks = 20
            )
        )

        // Non-PLAYING state (e.g. BUFFERING / READY) -> IVS is handling rebuffer itself, do not force retry
        assertFalse(
            TvPlaybackAbrPolicy.shouldTriggerStallRetry(
                isPlayingState = false,
                decodedFramesDelta = 0,
                renderedFramesDelta = 0,
                positionDeltaMs = 0L,
                consecutiveStallTicks = 20
            )
        )

        // Frozen below threshold -> wait
        assertFalse(
            TvPlaybackAbrPolicy.shouldTriggerStallRetry(
                isPlayingState = true,
                decodedFramesDelta = 0,
                renderedFramesDelta = 0,
                positionDeltaMs = 0L,
                consecutiveStallTicks = 11,
                maxStallTicks = 12
            )
        )

        // Genuine freeze at/above threshold -> trigger retry
        assertTrue(
            TvPlaybackAbrPolicy.shouldTriggerStallRetry(
                isPlayingState = true,
                decodedFramesDelta = 0,
                renderedFramesDelta = 0,
                positionDeltaMs = 0L,
                consecutiveStallTicks = 12,
                maxStallTicks = 12
            )
        )
    }

    @Test
    fun selectVideoAutoMaxQuality_neverSelectsAudioOnlyZeroByZeroTrack() {
        // TV-5: Manifest contains 0x0 audio-only + 480p + 720p while limit is 360p -> must pick 480p, never 0x0
        val audioOnly = TvPlaybackAbrPolicy.QualityCandidate("audio_only", 0, 0, 128_000, 0f)
        val q480 = TvPlaybackAbrPolicy.QualityCandidate("480p", 854, 480, 1_200_000, 30f)
        val q720 = TvPlaybackAbrPolicy.QualityCandidate("720p", 1280, 720, 2_800_000, 60f)

        val selected = TvPlaybackAbrPolicy.selectVideoAutoMaxQuality(listOf(audioOnly, q480, q720), limitHeight = 360)
        assertEquals(q480, selected)

        // If only audio-only exists, return null rather than pinning 0x0
        assertNull(TvPlaybackAbrPolicy.selectVideoAutoMaxQuality(listOf(audioOnly), limitHeight = 720))

        // Vertical 720x1280 stream has short edge 720, so it fits within 720p limit
        val vertical720 = TvPlaybackAbrPolicy.QualityCandidate("720p", 720, 1280, 2_500_000, 60f)
        assertEquals(
            vertical720,
            TvPlaybackAbrPolicy.selectVideoAutoMaxQuality(listOf(audioOnly, q480, vertical720), limitHeight = 720)
        )
    }

    @Test
    fun formatQualityBadge_usesShortEdgeForVerticalStreamsAndNullForAudioOnly() {
        // TV-5: Vertical 720x1280 must display 720P (not 1080P), and 0x0 must return null
        assertEquals("720P", TvPlaybackAbrPolicy.formatQualityBadge(720, 1280))
        assertEquals("1080P", TvPlaybackAbrPolicy.formatQualityBadge(1920, 1080))
        assertEquals("480P", TvPlaybackAbrPolicy.formatQualityBadge(480, 854))
        assertNull(TvPlaybackAbrPolicy.formatQualityBadge(0, 0))
        assertNull(TvPlaybackAbrPolicy.formatQualityBadge(0, 720))
    }

    @Test
    fun qualityIdentityKey_distinguishesSameNameAcrossDifferentManifests() {
        // TV-4: Two streams with identical "720p" name but different bitrate/fps must produce different keys
        val streamA720 = TvPlaybackAbrPolicy.QualityCandidate("720p", 1280, 720, 2_500_000, 30f)
        val streamB720 = TvPlaybackAbrPolicy.QualityCandidate("720p", 1280, 720, 4_200_000, 60f)
        assertFalse(
            TvPlaybackAbrPolicy.qualityIdentityKey(streamA720) ==
                TvPlaybackAbrPolicy.qualityIdentityKey(streamB720)
        )
    }

    @Test
    fun resolveManualQuality_reappliesMatchingRenditionOrReturnsNullForAutoFallback() {
        // TV-4: Manual 1080p60 reapplied after retry/source change; returns null if new source lacks 1080p
        val pref1080p60 = TvPlaybackAbrPolicy.ManualQualityPreference("1080p60", shortEdge = 1080, framerate = 60f)
        val manifestWith1080 = listOf(
            TvPlaybackAbrPolicy.QualityCandidate("audio_only", 0, 0, 128_000, 0f),
            TvPlaybackAbrPolicy.QualityCandidate("720p60", 1280, 720, 3_000_000, 60f),
            TvPlaybackAbrPolicy.QualityCandidate("1080p", 1920, 1080, 6_000_000, 60f)
        )
        assertEquals(
            manifestWith1080[2],
            TvPlaybackAbrPolicy.resolveManualQuality(manifestWith1080, pref1080p60)
        )

        val manifestMax720 = listOf(
            TvPlaybackAbrPolicy.QualityCandidate("audio_only", 0, 0, 128_000, 0f),
            TvPlaybackAbrPolicy.QualityCandidate("720p", 1280, 720, 2_800_000, 30f)
        )
        assertNull(TvPlaybackAbrPolicy.resolveManualQuality(manifestMax720, pref1080p60))
    }

    @Test
    fun manualQuality_keepsResolutionWhenSourceLabelMovesToAnotherRendition() {
        val chosen = TvPlaybackAbrPolicy.ManualQualityPreference("Source", 1080, 60f)
        val source = TvPlaybackAbrPolicy.QualityCandidate("Source", 1280, 720, 2_500_000, 60f)
        val hd = TvPlaybackAbrPolicy.QualityCandidate("1080p60", 1920, 1080, 5_000_000, 60f)
        val slower = hd.copy(name = "Source", framerate = 30f)

        assertEquals(hd, TvPlaybackAbrPolicy.resolveManualQuality(listOf(source, hd), chosen))
        assertEquals(hd, TvPlaybackAbrPolicy.resolveManualQuality(listOf(slower, hd), chosen))
        assertNull(TvPlaybackAbrPolicy.resolveManualQuality(listOf(source), chosen))
    }

    @Test
    fun canonicalMobileQualityLimit_normalizesTvLegacyValuesForMobileSettings() {
        // TV-6: TV writes "720", Mobile expects "720p"
        assertEquals("720p", TvPlaybackAbrPolicy.canonicalMobileQualityLimit("720"))
        assertEquals("720p", TvPlaybackAbrPolicy.canonicalMobileQualityLimit("720p"))
        assertEquals("480p", TvPlaybackAbrPolicy.canonicalMobileQualityLimit(" 480P "))
        assertEquals("none", TvPlaybackAbrPolicy.canonicalMobileQualityLimit("none"))
        assertEquals("none", TvPlaybackAbrPolicy.canonicalMobileQualityLimit(null))
        assertEquals("none", TvPlaybackAbrPolicy.canonicalMobileQualityLimit("unlimited"))
    }
}

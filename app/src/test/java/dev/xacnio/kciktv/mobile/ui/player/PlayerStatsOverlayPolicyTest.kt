package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerStatsOverlayPolicyTest {

    @Test
    fun computeSafeBounds_portrait_alignsTopWithVideoAndAllowsDraggingIntoPaddedContainer() {
        val bounds = PlayerStatsOverlayPolicy.computeSafeBounds(
            mode = PlayerStatsOverlayPolicy.LayoutMode.PORTRAIT,
            containerWidth = 1080,
            containerHeight = 2400,
            containerPaddingLeft = 0,
            containerPaddingTop = 96,
            containerPaddingRight = 0,
            containerPaddingBottom = 72,
            marginPx = 24,
            videoTopPx = 96
        )

        assertEquals(24, bounds.left)
        assertEquals(120, bounds.top)
        assertEquals(1056, bounds.right)
        assertEquals(2304, bounds.bottom)
    }

    @Test
    fun computeSafeBounds_landscapeDockedSideChat_clampsRightEdgeToVideoContainer() {
        val bounds = PlayerStatsOverlayPolicy.computeSafeBounds(
            mode = PlayerStatsOverlayPolicy.LayoutMode.LANDSCAPE_FULLSCREEN,
            containerWidth = 2400,
            containerHeight = 1080,
            containerPaddingLeft = 0,
            containerPaddingTop = 0,
            containerPaddingRight = 0,
            containerPaddingBottom = 0,
            marginPx = 24,
            videoRightPx = 1600,
            isDockedSideChatActive = true,
            drawUnderCutout = true,
            cutoutLeft = 90,
            cutoutTop = 0,
            cutoutRight = 40,
            cutoutBottom = 0
        )

        assertEquals(114, bounds.left)
        assertEquals(24, bounds.top)
        assertEquals(1576, bounds.right)
        assertEquals(1056, bounds.bottom)
    }

    @Test
    fun computeSafeBounds_landscapeOverlayChat_usesFullWidthMinusCutout() {
        val bounds = PlayerStatsOverlayPolicy.computeSafeBounds(
            mode = PlayerStatsOverlayPolicy.LayoutMode.LANDSCAPE_FULLSCREEN,
            containerWidth = 2400,
            containerHeight = 1080,
            containerPaddingLeft = 0,
            containerPaddingTop = 0,
            containerPaddingRight = 0,
            containerPaddingBottom = 0,
            marginPx = 24,
            videoRightPx = 2400,
            isDockedSideChatActive = false,
            drawUnderCutout = true,
            cutoutLeft = 80,
            cutoutTop = 10,
            cutoutRight = 60,
            cutoutBottom = 20
        )

        assertEquals(104, bounds.left)
        assertEquals(34, bounds.top)
        assertEquals(2316, bounds.right)
        assertEquals(1036, bounds.bottom)
    }

    @Test
    fun computeSafeBounds_landscapeWithoutDrawUnderCutout_ignoresCutoutInsets() {
        val bounds = PlayerStatsOverlayPolicy.computeSafeBounds(
            mode = PlayerStatsOverlayPolicy.LayoutMode.LANDSCAPE_FULLSCREEN,
            containerWidth = 2300,
            containerHeight = 1080,
            containerPaddingLeft = 0,
            containerPaddingTop = 0,
            containerPaddingRight = 0,
            containerPaddingBottom = 0,
            marginPx = 24,
            isDockedSideChatActive = false,
            drawUnderCutout = false,
            cutoutLeft = 100,
            cutoutRight = 100
        )

        assertEquals(24, bounds.left)
        assertEquals(24, bounds.top)
        assertEquals(2276, bounds.right)
        assertEquals(1056, bounds.bottom)
    }

    @Test
    fun computeSafeBounds_theatreMode_startsBelowTheatreTopBarAndCutout() {
        val bounds = PlayerStatsOverlayPolicy.computeSafeBounds(
            mode = PlayerStatsOverlayPolicy.LayoutMode.THEATRE,
            containerWidth = 1080,
            containerHeight = 2400,
            containerPaddingLeft = 0,
            containerPaddingTop = 0,
            containerPaddingRight = 0,
            containerPaddingBottom = 72,
            marginPx = 24,
            cutoutTop = 88,
            theatreTopBarBottomPx = 152
        )

        assertEquals(24, bounds.left)
        assertEquals(176, bounds.top)
        assertEquals(1056, bounds.right)
        assertEquals(2304, bounds.bottom)
    }

    @Test
    fun clampPosition_and_positionFromNormalized_keepCardInsideBoundsAcrossResize() {
        val wideBounds = PlayerStatsOverlayPolicy.SafeBounds(left = 20, top = 20, right = 1020, bottom = 620)
        val cardW = 200
        val cardH = 150

        // Drag past right/bottom edge clamps cleanly to max valid top-left
        val clamped = PlayerStatsOverlayPolicy.clampPosition(
            rawX = 950f,
            rawY = 600f,
            cardWidth = cardW,
            cardHeight = cardH,
            bounds = wideBounds
        )
        assertEquals(820f, clamped.x, 0.01f)
        assertEquals(470f, clamped.y, 0.01f)
        assertEquals(1f, clamped.normX, 0.001f)
        assertEquals(1f, clamped.normY, 0.001f)

        // When docked side chat narrows bounds, normalized (1f, 1f) remaps safely to new right/bottom
        val dockedBounds = PlayerStatsOverlayPolicy.SafeBounds(left = 20, top = 20, right = 620, bottom = 620)
        val remapped = PlayerStatsOverlayPolicy.positionFromNormalized(
            normX = clamped.normX,
            normY = clamped.normY,
            cardWidth = cardW,
            cardHeight = cardH,
            bounds = dockedBounds
        )
        assertEquals(420f, remapped.x, 0.01f)
        assertEquals(470f, remapped.y, 0.01f)
    }

    @Test
    fun positionFromNormalized_defaultZeroZero_spawnsAtTopStartOfBounds() {
        val bounds = PlayerStatsOverlayPolicy.SafeBounds(left = 104, top = 176, right = 1056, bottom = 2304)
        val pos = PlayerStatsOverlayPolicy.positionFromNormalized(0f, 0f, 200, 150, bounds)
        assertEquals(104f, pos.x, 0.01f)
        assertEquals(176f, pos.y, 0.01f)
    }

    @Test
    fun computeElevationPx_staysAboveSideChatAndTheatreTopBarAndBelowSettingsModal() {
        for (density in listOf(1.0f, 1.5f, 2.0f, 2.625f, 3.0f, 3.5f, 4.0f)) {
            val z = PlayerStatsOverlayPolicy.computeElevationPx(density)
            val sideChatBadgeZ = 195f * density
            val theatreTopBarZ = 160f
            val videoSettingsScrimZ = maxOf(1150f, 230f * density)
            val chatSettingsScrimZ = maxOf(1200f, 240f * density)

            assertTrue("Expected z=$z > theatreTopBarZ=$theatreTopBarZ at d=$density", z > theatreTopBarZ)
            assertTrue("Expected z=$z > sideChatBadgeZ=$sideChatBadgeZ at d=$density", z > sideChatBadgeZ)
            assertTrue("Expected z=$z < videoSettingsScrimZ=$videoSettingsScrimZ at d=$density", z < videoSettingsScrimZ)
            assertTrue("Expected z=$z < chatSettingsScrimZ=$chatSettingsScrimZ at d=$density", z < chatSettingsScrimZ)
        }
    }

    @Test
    fun shouldBeVisible_respectsUserToggleAndHostSuppressions() {
        assertFalse(PlayerStatsOverlayPolicy.shouldBeVisible(false, emptySet()))
        assertTrue(PlayerStatsOverlayPolicy.shouldBeVisible(true, emptySet()))
        assertFalse(
            PlayerStatsOverlayPolicy.shouldBeVisible(
                true,
                setOf(PlayerStatsOverlayPolicy.HostSuppressionReason.PIP)
            )
        )
        assertFalse(
            PlayerStatsOverlayPolicy.shouldBeVisible(
                true,
                setOf(PlayerStatsOverlayPolicy.HostSuppressionReason.MINI_PLAYER)
            )
        )
    }

    @Test
    fun formatStats_liveLowLatencyAutoQuality_formatsAllRows() {
        val formatted = PlayerStatsOverlayPolicy.formatStats(
            sample = PlayerStatsOverlayPolicy.RawStatsSample(
                qualityWidth = 1920,
                qualityHeight = 1080,
                isAutoQualityMode = true,
                frameRate = 60,
                videoBitRateBps = 6_240_000L,
                isLiveMode = true,
                isDvrMode = false,
                liveLatencyMs = 2140L,
                isLiveLowLatency = true,
                bufferedPositionMs = 15_850L,
                positionMs = 14_000L,
                bandwidthEstimateBps = 24_500_000L,
                decodedFrames = 995L,
                droppedFrames = 5L,
                playerStateName = "PLAYING",
                playbackRate = 1.0f
            ),
            autoSuffix = "auto",
            lowLatencySuffix = "low"
        )

        assertEquals("1920x1080 (auto)", formatted.resolution)
        assertEquals("60 fps", formatted.fps)
        assertEquals("6.24 Mbps", formatted.bitrate)
        assertTrue(formatted.showLatency)
        assertEquals("2.14s (low)", formatted.latency)
        assertEquals("1.85s", formatted.buffer)
        assertEquals("24.5 Mbps", formatted.network)
        assertEquals("5 / 995 (0.50%)", formatted.droppedFrames)
        assertEquals("PLAYING", formatted.state)
    }

    @Test
    fun formatStats_vodAndUnavailableMetrics_handlesPlaceholdersAndPlaybackSpeed() {
        val formatted = PlayerStatsOverlayPolicy.formatStats(
            sample = PlayerStatsOverlayPolicy.RawStatsSample(
                qualityWidth = 0,
                qualityHeight = 0,
                isAutoQualityMode = false,
                frameRate = 0,
                videoBitRateBps = 0L,
                averageBitRateBps = 0L,
                isLiveMode = false,
                isDvrMode = false,
                liveLatencyMs = -1L,
                isLiveLowLatency = false,
                bufferedPositionMs = 1000L,
                positionMs = 2000L,
                bandwidthEstimateBps = 0L,
                decodedFrames = 0L,
                droppedFrames = 0L,
                playerStateName = "PLAYING",
                playbackRate = 1.5f
            ),
            autoSuffix = "auto",
            lowLatencySuffix = "low"
        )

        assertEquals("--", formatted.resolution)
        assertEquals("--", formatted.fps)
        assertEquals("--", formatted.bitrate)
        assertFalse(formatted.showLatency)
        assertEquals("--", formatted.latency)
        assertEquals("0.00s", formatted.buffer)
        assertEquals("--", formatted.network)
        assertEquals("0 / 0 (0.00%)", formatted.droppedFrames)
        assertEquals("PLAYING • 1.5x", formatted.state)
    }

    @Test
    fun formatStats_dvrMode_hidesLatencyEvenWhenLiveModeFlagTrue() {
        val formatted = PlayerStatsOverlayPolicy.formatStats(
            sample = PlayerStatsOverlayPolicy.RawStatsSample(
                qualityWidth = 1280,
                qualityHeight = 720,
                isAutoQualityMode = false,
                frameRate = 30,
                videoBitRateBps = 0L,
                averageBitRateBps = 3_500_000L,
                isLiveMode = true,
                isDvrMode = true,
                liveLatencyMs = 4200L,
                isLiveLowLatency = false,
                bufferedPositionMs = 5000L,
                positionMs = 3000L,
                bandwidthEstimateBps = 12_000_000L,
                decodedFrames = 100L,
                droppedFrames = 0L,
                playerStateName = "READY",
                playbackRate = 1.0f
            ),
            autoSuffix = "auto",
            lowLatencySuffix = "low"
        )

        assertEquals("1280x720", formatted.resolution)
        assertEquals("3.50 Mbps", formatted.bitrate)
        assertFalse(formatted.showLatency)
        assertEquals("READY", formatted.state)
    }
}

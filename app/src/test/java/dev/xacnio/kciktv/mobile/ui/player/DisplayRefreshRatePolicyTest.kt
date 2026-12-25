package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayRefreshRatePolicyTest {

    @Test
    fun selectHighestRefreshRateMode_picks120Over60And90AtSameResolution() {
        val modes = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 60f),
            DisplayModeInfo(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 90f),
            DisplayModeInfo(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 120f)
        )

        val selected = DisplayRefreshRatePolicy.selectHighestRefreshRateMode(modes, 1080, 2400)
        assertEquals(3, selected?.modeId)
        assertEquals(120f, selected?.refreshRate ?: 0f, 0.01f)
    }

    @Test
    fun selectHighestRefreshRateMode_picks144HzWhenAvailableAtSameResolution() {
        val modes = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 60f),
            DisplayModeInfo(modeId = 2, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 120f),
            DisplayModeInfo(modeId = 3, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 144f)
        )

        val selected = DisplayRefreshRatePolicy.selectHighestRefreshRateMode(modes, 1440, 3200)
        assertEquals(3, selected?.modeId)
        assertEquals(144f, selected?.refreshRate ?: 0f, 0.01f)
    }

    @Test
    fun selectHighestRefreshRateMode_ignoresHigherRefreshRateAtMismatchedResolution() {
        val modes = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 60f),
            DisplayModeInfo(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 120f),
            DisplayModeInfo(modeId = 3, physicalWidth = 720, physicalHeight = 1600, refreshRate = 144f),
            DisplayModeInfo(modeId = 4, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 144f)
        )

        val selected = DisplayRefreshRatePolicy.selectHighestRefreshRateMode(modes, 1080, 2400)
        assertEquals(2, selected?.modeId)
        assertEquals(120f, selected?.refreshRate ?: 0f, 0.01f)
    }

    @Test
    fun selectHighestRefreshRateMode_handlesEmptyNoMatchAndInvalidRatesSafely() {
        assertNull(DisplayRefreshRatePolicy.selectHighestRefreshRateMode(emptyList(), 1080, 2400))

        val mismatched = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 120f)
        )
        assertNull(DisplayRefreshRatePolicy.selectHighestRefreshRateMode(mismatched, 1080, 2400))
        assertNull(DisplayRefreshRatePolicy.selectHighestRefreshRateMode(mismatched, 0, 2400))

        val invalidRates = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRate = Float.NaN),
            DisplayModeInfo(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRate = Float.POSITIVE_INFINITY),
            DisplayModeInfo(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 0f),
            DisplayModeInfo(modeId = 4, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 90f)
        )
        val selected = DisplayRefreshRatePolicy.selectHighestRefreshRateMode(invalidRates, 1080, 2400)
        assertEquals(4, selected?.modeId)
    }

    @Test
    fun selectCappedRefreshRateMode_respectsCapAndToleranceAndResolution() {
        val modes = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 60.02f),
            DisplayModeInfo(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 120f),
            DisplayModeInfo(modeId = 3, physicalWidth = 720, physicalHeight = 1600, refreshRate = 60f)
        )

        val capped60 = DisplayRefreshRatePolicy.selectCappedRefreshRateMode(modes, 1080, 2400, 60f)
        assertEquals(1, capped60?.modeId)

        // When panel minimum is above requested cap (e.g. 30Hz cap on 60/120Hz panel), fall back to lowest matching res
        val capped30 = DisplayRefreshRatePolicy.selectCappedRefreshRateMode(modes, 1080, 2400, 30f)
        assertEquals(1, capped30?.modeId)
    }

    @Test
    fun resolveStrategy_keepsMaxHzDuringNormalPlaybackAndCapsOnlyInLowBattery() {
        // Normal playback on 120Hz phone with chat visible must prefer highest refresh rate
        val normalPlaying = DisplayRefreshRatePolicy.resolveStrategy(
            isTv = false,
            isInPipMode = false,
            isVideoPlaying = true,
            isMiniPlayer = false,
            lowBatteryModeEnabled = false,
            batterySaverLimitQuality = false,
            streamFps = 60f
        )
        assertEquals(RefreshRateStrategy.PREFER_HIGHEST, normalPlaying.strategy)

        // Low battery mode during full playback caps to stream fps (60Hz for 60fps, 30Hz for 30fps+limit)
        val lowBattery60 = DisplayRefreshRatePolicy.resolveStrategy(
            isTv = false,
            isInPipMode = false,
            isVideoPlaying = true,
            isMiniPlayer = false,
            lowBatteryModeEnabled = true,
            batterySaverLimitQuality = true,
            streamFps = 60f
        )
        assertEquals(RefreshRateStrategy.CAP_TO_CONTENT, lowBattery60.strategy)
        assertEquals(60f, lowBattery60.capRateHz, 0.01f)

        val lowBattery30 = DisplayRefreshRatePolicy.resolveStrategy(
            isTv = false,
            isInPipMode = false,
            isVideoPlaying = true,
            isMiniPlayer = false,
            lowBatteryModeEnabled = true,
            batterySaverLimitQuality = true,
            streamFps = 30f
        )
        assertEquals(RefreshRateStrategy.CAP_TO_CONTENT, lowBattery30.strategy)
        assertEquals(30f, lowBattery30.capRateHz, 0.01f)

        // Mini-player keeps high refresh rate for scrolling home/browse even in low battery mode
        val lowBatteryMini = DisplayRefreshRatePolicy.resolveStrategy(
            isTv = false,
            isInPipMode = false,
            isVideoPlaying = true,
            isMiniPlayer = true,
            lowBatteryModeEnabled = true,
            batterySaverLimitQuality = true,
            streamFps = 30f
        )
        assertEquals(RefreshRateStrategy.PREFER_HIGHEST, lowBatteryMini.strategy)

        // TV and PiP keep system default
        val tv = DisplayRefreshRatePolicy.resolveStrategy(
            isTv = true,
            isInPipMode = false,
            isVideoPlaying = true,
            isMiniPlayer = false,
            lowBatteryModeEnabled = false,
            batterySaverLimitQuality = false,
            streamFps = 60f
        )
        assertEquals(RefreshRateStrategy.KEEP_SYSTEM_DEFAULT, tv.strategy)

        val pip = DisplayRefreshRatePolicy.resolveStrategy(
            isTv = false,
            isInPipMode = true,
            isVideoPlaying = true,
            isMiniPlayer = false,
            lowBatteryModeEnabled = false,
            batterySaverLimitQuality = false,
            streamFps = 60f
        )
        assertEquals(RefreshRateStrategy.KEEP_SYSTEM_DEFAULT, pip.strategy)
    }

    @Test
    fun resolveWindowRefreshParams_clearsSurfaceVoteForPreferHighestAndFallsBackOnEmpty() {
        val modes = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 60f),
            DisplayModeInfo(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 120f)
        )

        val highParams = DisplayRefreshRatePolicy.resolveWindowRefreshParams(
            RefreshRateTarget(RefreshRateStrategy.PREFER_HIGHEST),
            modes,
            1080,
            2400
        )
        assertEquals(2, highParams?.preferredDisplayModeId)
        assertEquals(120f, highParams?.preferredRefreshRate ?: 0f, 0.01f)
        assertEquals(0f, highParams?.surfaceFrameRateHz ?: -1f, 0.01f)

        val fallbackEmpty = DisplayRefreshRatePolicy.resolveWindowRefreshParams(
            RefreshRateTarget(RefreshRateStrategy.PREFER_HIGHEST),
            emptyList(),
            1080,
            2400
        )
        assertEquals(0, fallbackEmpty?.preferredDisplayModeId)
        assertEquals(0f, fallbackEmpty?.preferredRefreshRate ?: -1f, 0.01f)
        assertEquals(0f, fallbackEmpty?.surfaceFrameRateHz ?: -1f, 0.01f)

        assertNull(
            DisplayRefreshRatePolicy.resolveWindowRefreshParams(
                RefreshRateTarget(RefreshRateStrategy.KEEP_SYSTEM_DEFAULT),
                modes,
                1080,
                2400
            )
        )
    }
}

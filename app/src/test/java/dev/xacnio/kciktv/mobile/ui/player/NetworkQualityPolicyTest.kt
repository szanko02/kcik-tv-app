package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkQualityPolicyTest {

    @Test
    fun normalize_acceptsAllAllowedValuesWithCaseWhitespaceAndSuffix() {
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize("auto"))
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize(" AUTO "))
        assertEquals(NetworkQualityPolicy.MAX, NetworkQualityPolicy.normalize("max"))
        assertEquals(NetworkQualityPolicy.MAX, NetworkQualityPolicy.normalize(" Max "))
        assertEquals(NetworkQualityPolicy.Q_1080, NetworkQualityPolicy.normalize("1080"))
        assertEquals(NetworkQualityPolicy.Q_1080, NetworkQualityPolicy.normalize("1080p"))
        assertEquals(NetworkQualityPolicy.Q_720, NetworkQualityPolicy.normalize(" 720P "))
        assertEquals(NetworkQualityPolicy.Q_480, NetworkQualityPolicy.normalize("480"))
        assertEquals(NetworkQualityPolicy.Q_360, NetworkQualityPolicy.normalize("360p"))
        assertEquals(NetworkQualityPolicy.Q_160, NetworkQualityPolicy.normalize("160"))
    }

    @Test
    fun normalize_fallsBackToAutoForUnknownOrBlankValues() {
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize(null))
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize(""))
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize("   "))
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize("source"))
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize("4k"))
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize("999"))
        assertEquals(NetworkQualityPolicy.AUTO, NetworkQualityPolicy.normalize("none"))
    }

    @Test
    fun resolveTargetHeight_selectsWifiOrCellularPreference() {
        assertNull(NetworkQualityPolicy.resolveTargetHeight(isCellular = false, wifiPref = "auto", cellularPref = "360"))
        assertEquals(
            Int.MAX_VALUE,
            NetworkQualityPolicy.resolveTargetHeight(isCellular = false, wifiPref = "max", cellularPref = "360")
        )
        assertEquals(
            1080,
            NetworkQualityPolicy.resolveTargetHeight(isCellular = false, wifiPref = "1080", cellularPref = "480")
        )
        assertEquals(
            480,
            NetworkQualityPolicy.resolveTargetHeight(isCellular = true, wifiPref = "1080", cellularPref = "480")
        )
        assertEquals(
            720,
            NetworkQualityPolicy.resolveTargetHeight(isCellular = true, wifiPref = "auto", cellularPref = "720p")
        )
        assertEquals(
            160,
            NetworkQualityPolicy.resolveTargetHeight(isCellular = true, wifiPref = "max", cellularPref = "160")
        )
        assertNull(
            NetworkQualityPolicy.resolveTargetHeight(isCellular = true, wifiPref = "max", cellularPref = "invalid")
        )
        assertEquals(
            Int.MAX_VALUE,
            NetworkQualityPolicy.resolveTargetHeight(isCellular = true, wifiPref = "360", cellularPref = "MAX")
        )
    }

    @Test
    fun effectiveResolution_usesShortSideForLandscapePortraitSingleDimAndAudioOnly() {
        // Landscape
        assertEquals(720, NetworkQualityPolicy.effectiveResolution(1280, 720))
        assertEquals(1080, NetworkQualityPolicy.effectiveResolution(1920, 1080))
        // Portrait
        assertEquals(720, NetworkQualityPolicy.effectiveResolution(720, 1280))
        assertEquals(1080, NetworkQualityPolicy.effectiveResolution(1080, 1920))
        assertEquals(360, NetworkQualityPolicy.effectiveResolution(360, 640))
        // Single positive dimension
        assertEquals(720, NetworkQualityPolicy.effectiveResolution(0, 720))
        assertEquals(720, NetworkQualityPolicy.effectiveResolution(720, 0))
        // Audio-only (0x0) or invalid
        assertEquals(0, NetworkQualityPolicy.effectiveResolution(0, 0))
        assertEquals(0, NetworkQualityPolicy.effectiveResolution(-1, -1))
    }

    @Test
    fun exceedsLimit_handlesPortraitLandscapeSingleDimAndAudioOnlyConsistently() {
        // 720p cap allows both 1280x720 landscape and 720x1280 portrait
        assertFalse(NetworkQualityPolicy.exceedsLimit(1280, 720, 720))
        assertFalse(NetworkQualityPolicy.exceedsLimit(720, 1280, 720))
        // 720p cap rejects both 1920x1080 landscape and 1080x1920 portrait
        assertTrue(NetworkQualityPolicy.exceedsLimit(1920, 1080, 720))
        assertTrue(NetworkQualityPolicy.exceedsLimit(1080, 1920, 720))
        // Lower cap rejects 360x640 portrait at 160p, allows at 360p
        assertTrue(NetworkQualityPolicy.exceedsLimit(360, 640, 160))
        assertFalse(NetworkQualityPolicy.exceedsLimit(360, 640, 360))
        // Single positive dimension
        assertFalse(NetworkQualityPolicy.exceedsLimit(0, 720, 720))
        assertTrue(NetworkQualityPolicy.exceedsLimit(0, 1080, 720))
        assertFalse(NetworkQualityPolicy.exceedsLimit(720, 0, 720))
        // Audio-only never exceeds any video cap
        assertFalse(NetworkQualityPolicy.exceedsLimit(0, 0, 160))
        assertFalse(NetworkQualityPolicy.exceedsLimit(0, 0, 720))
    }
}

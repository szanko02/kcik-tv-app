package dev.xacnio.kciktv.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginUserAgentHelperTest {

    @Test
    fun buildProfile_android7Chrome51WebView_stripsMarkersAndMatchesVersion() {
        val raw =
            "Mozilla/5.0 (Linux; Android 7.0; SM-G930F Build/NRD90M; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/51.0.2704.90 Mobile Safari/537.36"

        val profile = LoginUserAgentHelper.buildProfile(raw)

        assertEquals(
            "Mozilla/5.0 (Linux; Android 7.0; SM-G930F Build/NRD90M) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/51.0.2704.90 Mobile Safari/537.36",
            profile.userAgent
        )
        assertEquals(51, profile.chromeMajorVersion)
        assertEquals(
            "\"Chromium\";v=\"51\", \"Google Chrome\";v=\"51\", \"Not_A Brand\";v=\"24\"",
            profile.secChUa
        )
        assertFalse(profile.userAgent.contains("; wv"))
        assertFalse(profile.userAgent.contains("Version/4.0"))
        assertFalse(profile.secChUa.contains("Android WebView"))
    }

    @Test
    fun buildProfile_android7Chrome83WebView_stripsMarkersAndMatchesVersion() {
        val raw =
            "Mozilla/5.0 (Linux; Android 7.1.1; Nexus 5X Build/N4F26I; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/83.0.4103.106 Mobile Safari/537.36"

        val profile = LoginUserAgentHelper.buildProfile(raw)

        assertEquals(
            "Mozilla/5.0 (Linux; Android 7.1.1; Nexus 5X Build/N4F26I) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/83.0.4103.106 Mobile Safari/537.36",
            profile.userAgent
        )
        assertEquals(83, profile.chromeMajorVersion)
        assertEquals(
            "\"Chromium\";v=\"83\", \"Google Chrome\";v=\"83\", \"Not_A Brand\";v=\"24\"",
            profile.secChUa
        )
    }

    @Test
    fun buildProfile_android7Chrome119WebView_stripsMarkersAndMatchesVersion() {
        val raw =
            "Mozilla/5.0 (Linux; Android 7.0; Redmi Note 4 Build/NRD90M; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/119.0.6045.193 Mobile Safari/537.36"

        val profile = LoginUserAgentHelper.buildProfile(raw)

        assertEquals(
            "Mozilla/5.0 (Linux; Android 7.0; Redmi Note 4 Build/NRD90M) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/119.0.6045.193 Mobile Safari/537.36",
            profile.userAgent
        )
        assertEquals(119, profile.chromeMajorVersion)
        assertEquals(
            "\"Chromium\";v=\"119\", \"Google Chrome\";v=\"119\", \"Not_A Brand\";v=\"24\"",
            profile.secChUa
        )
    }

    @Test
    fun buildProfile_modernChrome132WebView_stripsMarkersAndMatchesVersion() {
        val raw =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240805.005; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/132.0.6834.163 Mobile Safari/537.36"

        val profile = LoginUserAgentHelper.buildProfile(raw)

        assertEquals(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240805.005) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.6834.163 Mobile Safari/537.36",
            profile.userAgent
        )
        assertEquals(132, profile.chromeMajorVersion)
        assertEquals(
            "\"Chromium\";v=\"132\", \"Google Chrome\";v=\"132\", \"Not_A Brand\";v=\"24\"",
            profile.secChUa
        )
    }

    @Test
    fun buildProfile_nonChromeAndBlankFallbacks_useFallbackChrome132() {
        val nonChromeUa =
            "Mozilla/5.0 (Android 7.0; Mobile; rv:68.0) Gecko/68.0 Firefox/68.0"
        val nonChromeProfile = LoginUserAgentHelper.buildProfile(nonChromeUa)
        assertEquals(nonChromeUa, nonChromeProfile.userAgent)
        assertEquals(LoginUserAgentHelper.FALLBACK_CHROME_MAJOR, nonChromeProfile.chromeMajorVersion)
        assertEquals(
            "\"Chromium\";v=\"132\", \"Google Chrome\";v=\"132\", \"Not_A Brand\";v=\"24\"",
            nonChromeProfile.secChUa
        )

        val webkitNoChrome =
            "Mozilla/5.0 (Linux; Android 7.0; Device; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Mobile Safari/537.36"
        val webkitProfile = LoginUserAgentHelper.buildProfile(webkitNoChrome)
        assertEquals(
            "Mozilla/5.0 (Linux; Android 7.0; Device) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36",
            webkitProfile.userAgent
        )
        assertEquals(132, webkitProfile.chromeMajorVersion)

        val nullProfile = LoginUserAgentHelper.buildProfile(null)
        assertEquals(LoginUserAgentHelper.FALLBACK_USER_AGENT, nullProfile.userAgent)
        assertEquals(132, nullProfile.chromeMajorVersion)

        val blankProfile = LoginUserAgentHelper.buildProfile("   ")
        assertEquals(LoginUserAgentHelper.FALLBACK_USER_AGENT, blankProfile.userAgent)
        assertEquals(132, blankProfile.chromeMajorVersion)
    }

    @Test
    fun sanitizeUserAgent_handlesMidParenWvAndCaseInsensitivity() {
        val raw =
            "Mozilla/5.0 (Linux; Android 7.0; WV; SM-G930F) AppleWebKit/537.36 (KHTML, like Gecko) version/4.0 Chrome/95.0.4638.74 Mobile Safari/537.36"

        val profile = LoginUserAgentHelper.buildProfile(raw)

        assertEquals(
            "Mozilla/5.0 (Linux; Android 7.0; SM-G930F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/95.0.4638.74 Mobile Safari/537.36",
            profile.userAgent
        )
        assertEquals(95, profile.chromeMajorVersion)
        assertFalse(profile.userAgent.contains("  "))
    }

    @Test
    fun buildSecChUa_isConsistentWithExtractedMajorAndNeverAdvertisesWebView() {
        val samples = listOf(
            "Mozilla/5.0 (Linux; Android 7.0; SM-G930F; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/51.0.2704.90 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 7.1.2; Pixel; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/83.0.4103.106 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 7.0; Redmi; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/119.0.6045.193 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.6834.163 Mobile Safari/537.36",
            "CustomBrowser/1.0"
        )

        for (raw in samples) {
            val profile = LoginUserAgentHelper.buildProfile(raw)
            assertEquals(LoginUserAgentHelper.buildSecChUa(profile.chromeMajorVersion), profile.secChUa)
            assertTrue(profile.secChUa.contains("\"Chromium\";v=\"${profile.chromeMajorVersion}\""))
            assertTrue(profile.secChUa.contains("\"Google Chrome\";v=\"${profile.chromeMajorVersion}\""))
            assertFalse(profile.secChUa.contains("Android WebView"))
        }

        assertEquals(
            "\"Chromium\";v=\"132\", \"Google Chrome\";v=\"132\", \"Not_A Brand\";v=\"24\"",
            LoginUserAgentHelper.buildSecChUa(0)
        )
        assertEquals(
            "\"Chromium\";v=\"132\", \"Google Chrome\";v=\"132\", \"Not_A Brand\";v=\"24\"",
            LoginUserAgentHelper.buildSecChUa(-5)
        )
    }
}

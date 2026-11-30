package dev.xacnio.kciktv.shared.ui.theme

import android.content.pm.PackageManager
import dev.xacnio.kciktv.mobile.isAllowedLoginNavigation
import dev.xacnio.kciktv.mobile.isBlerpExtensionTarget
import dev.xacnio.kciktv.mobile.isKickLoginEndpoint
import dev.xacnio.kciktv.mobile.ui.settings.isTrustedOtaDownloadUrl
import dev.xacnio.kciktv.shared.data.repository.selectFollowingFailure
import dev.xacnio.kciktv.shared.worker.LiveCheckFailure
import dev.xacnio.kciktv.shared.worker.classifyLiveCheckFailure
import java.io.IOException
import java.net.URI
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import retrofit2.HttpException
import retrofit2.Response
import org.junit.Test

class AppIconManagerTest {

    @Test
    fun effectivelyEnabledRespectsTheManifestDefaultAndAllDisabledStates() {
        for (variant in AppIconVariant.entries) {
            assertTrue(AppIconManager.isStateEffectivelyEnabled(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, variant))
            assertEquals(
                variant == AppIconVariant.GREEN,
                AppIconManager.isStateEffectivelyEnabled(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, variant)
            )
            for (state in listOf(
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
            )) {
                assertFalse(AppIconManager.isStateEffectivelyEnabled(state, variant))
            }
        }
    }

    @Test
    fun explicitModeReturnsSelectedVariant() {
        assertEquals(
            AppIconVariant.ROSE,
            AppIconManager.resolveVariant("rose", systemPaletteEnabled = false, systemPaletteSeed = "", sdkInt = 34)
        )
        assertEquals(
            AppIconVariant.GREEN,
            AppIconManager.resolveVariant("green", systemPaletteEnabled = true, systemPaletteSeed = "#76549A", sdkInt = 34)
        )
    }

    @Test
    fun explicitDynamicFallsBackToBlueBelowApi31() {
        assertEquals(
            AppIconVariant.DYNAMIC,
            AppIconManager.resolveVariant("dynamic", systemPaletteEnabled = false, systemPaletteSeed = "", sdkInt = 31)
        )
        assertEquals(
            AppIconVariant.BLUE,
            AppIconManager.resolveVariant("dynamic", systemPaletteEnabled = false, systemPaletteSeed = "", sdkInt = 30)
        )
    }

    @Test
    fun followThemeUsesGreenWhenMaterialYouDisabled() {
        assertEquals(
            AppIconVariant.GREEN,
            AppIconManager.resolveVariant(AppIconManager.MODE_FOLLOW_THEME, systemPaletteEnabled = false, systemPaletteSeed = "#76549A", sdkInt = 34)
        )
    }

    @Test
    fun followThemeUsesDynamicOrBlueForWallpaperSeed() {
        assertEquals(
            AppIconVariant.DYNAMIC,
            AppIconManager.resolveVariant(AppIconManager.MODE_FOLLOW_THEME, systemPaletteEnabled = true, systemPaletteSeed = "", sdkInt = 34)
        )
        assertEquals(
            AppIconVariant.BLUE,
            AppIconManager.resolveVariant(AppIconManager.MODE_FOLLOW_THEME, systemPaletteEnabled = true, systemPaletteSeed = "", sdkInt = 29)
        )
    }

    @Test
    fun followThemeMatchesExactPresets() {
        assertEquals(AppIconVariant.BLUE, AppIconManager.resolveVariant("follow_theme", true, "#3861A7", 34))
        assertEquals(AppIconVariant.TEAL, AppIconManager.resolveVariant("follow_theme", true, "#00796B", 34))
        assertEquals(AppIconVariant.AMBER, AppIconManager.resolveVariant("follow_theme", true, "#AA5727", 34))
        assertEquals(AppIconVariant.ROSE, AppIconManager.resolveVariant("follow_theme", true, "#B14860", 34))
        assertEquals(AppIconVariant.LILAC, AppIconManager.resolveVariant("follow_theme", true, "#76549A", 34))
    }

    @Test
    fun followThemeMapsCustomHexToNearestPreset() {
        assertEquals(AppIconVariant.LILAC, AppIconManager.resolveVariant("follow_theme", true, "#8A56AC", 34))
        assertEquals(AppIconVariant.ROSE, AppIconManager.resolveVariant("follow_theme", true, "#C23B5A", 34))
        assertEquals(AppIconVariant.TEAL, AppIconManager.resolveVariant("follow_theme", true, "#0A8A78", 34))
    }
}

class WebUrlGuardTest {
    @Test
    fun blerpExtensionRequiresHttpsTrustedHostAndExtensionPath() {
        fun allowed(url: String): Boolean = URI(url).let { isBlerpExtensionTarget(it.scheme, it.host, it.path) }
        assertTrue(allowed("https://blerp.com/x/123"))
        assertTrue(allowed("https://www.blerp.com/x/123"))
        assertFalse(allowed("https://unrelated.example/blerp.com/x/123"))
        assertFalse(allowed("https://blerp.com.unrelated.example/x/123"))
        assertFalse(allowed("https://notblerp.com/x/123"))
        assertFalse(allowed("https://blerp.com/help?next=/x/123"))
        assertFalse(allowed("http://blerp.com/x/123"))
    }

    @Test
    fun nativeLoginInterceptsOnlyTheKickHttpsEndpoint() {
        fun matches(url: String): Boolean =
            URI(url).let { isKickLoginEndpoint(it.scheme, it.host, it.path, it.port) }
        assertTrue(matches("https://kick.com/mobile/login"))
        assertFalse(matches("https://evil.example/kick.com/mobile/login"))
        assertFalse(matches("https://kick.com.evil.example/mobile/login"))
        assertFalse(matches("https://web.kick.com/mobile/login"))
        assertFalse(matches("https://kick.com/mobile/login/extra"))
        assertFalse(matches("https://kick.com:444/mobile/login"))
        assertFalse(matches("http://kick.com/mobile/login"))
    }

    @Test
    fun loginNavigationAllowsOnlyHttpsAndListedDomains() {
        fun allowed(url: String): Boolean = URI(url).let { isAllowedLoginNavigation(it.scheme, it.host) }
        assertTrue(allowed("https://web.kick.com/"))
        assertTrue(allowed("https://accounts.google.com/"))
        assertTrue(allowed("https://appleid.apple.com/"))
        assertTrue(allowed("https://newassets.hcaptcha.com/"))
        assertFalse(allowed("https://notkick.com/"))
        assertFalse(allowed("https://accounts.google.com.evil.example/"))
        assertFalse(allowed("http://kick.com/"))
        assertFalse(allowed("file:///kick.com/"))
        assertFalse(allowed("content://kick.com/"))
        assertFalse(allowed("intent://kick.com/"))
    }

    @Test
    fun otaRequiresHttpsAndGitHubAssetDomains() {
        assertTrue(isTrustedOtaDownloadUrl("https://github.com/owner/repo/releases/download/v1/app.apk".toHttpUrl()))
        assertTrue(isTrustedOtaDownloadUrl("https://release-assets.githubusercontent.com/app.apk".toHttpUrl()))
        assertFalse(isTrustedOtaDownloadUrl("http://github.com/app.apk".toHttpUrl()))
        assertFalse(isTrustedOtaDownloadUrl("https://github.com.evil.example/app.apk".toHttpUrl()))
        assertFalse(isTrustedOtaDownloadUrl("https://github.com@evil.example/app.apk".toHttpUrl()))
    }
}

class LiveCheckFailureTest {
    private fun httpError(code: Int) = HttpException(Response.error<Unit>(code, "".toResponseBody()))

    @Test
    fun unauthorizedFailureSurvivesFallbackAndStopsPolling() {
        val unauthorized = httpError(401)
        val failure = selectFollowingFailure(listOf(IOException("timeout"), unauthorized))
        assertSame(unauthorized, failure)
        assertEquals(LiveCheckFailure.UNAUTHORIZED, classifyLiveCheckFailure(failure))
    }

    @Test
    fun networkAndServerFailuresAreRetriable() {
        val unavailable = httpError(503)
        val failure = selectFollowingFailure(listOf(httpError(404), unavailable))
        assertSame(unavailable, failure)
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(failure))
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(IOException("timeout")))
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(httpError(403)))
    }
}

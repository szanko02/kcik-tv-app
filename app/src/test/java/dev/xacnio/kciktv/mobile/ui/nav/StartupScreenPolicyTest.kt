package dev.xacnio.kciktv.mobile.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupScreenPolicyTest {

    @Test
    fun normalize_supportedKeys_returnsCanonicalKey() {
        assertEquals(StartupScreenPolicy.SCREEN_HOME, StartupScreenPolicy.normalize("home"))
        assertEquals(StartupScreenPolicy.SCREEN_FOLLOWING, StartupScreenPolicy.normalize("following"))
        assertEquals(StartupScreenPolicy.SCREEN_BROWSE, StartupScreenPolicy.normalize("browse"))
        assertEquals(StartupScreenPolicy.SCREEN_BROWSE_CATEGORIES, StartupScreenPolicy.normalize("browse_categories"))
        assertEquals(StartupScreenPolicy.SCREEN_BROWSE_CLIPS, StartupScreenPolicy.normalize("browse_clips"))
        assertEquals(StartupScreenPolicy.SCREEN_FEED, StartupScreenPolicy.normalize("feed"))
    }

    @Test
    fun normalize_trimsAndLowercasesValidKeys() {
        assertEquals(StartupScreenPolicy.SCREEN_FOLLOWING, StartupScreenPolicy.normalize("  FOLLOWING  "))
        assertEquals(StartupScreenPolicy.SCREEN_BROWSE_CATEGORIES, StartupScreenPolicy.normalize("Browse_Categories"))
        assertEquals(StartupScreenPolicy.SCREEN_FEED, StartupScreenPolicy.normalize("\tFeed\n"))
    }

    @Test
    fun normalize_nullBlankUnknownOrOverlayKeys_fallsBackToHome() {
        assertEquals(StartupScreenPolicy.SCREEN_HOME, StartupScreenPolicy.normalize(null))
        assertEquals(StartupScreenPolicy.SCREEN_HOME, StartupScreenPolicy.normalize(""))
        assertEquals(StartupScreenPolicy.SCREEN_HOME, StartupScreenPolicy.normalize("   "))
        assertEquals(StartupScreenPolicy.SCREEN_HOME, StartupScreenPolicy.normalize("search"))
        assertEquals(StartupScreenPolicy.SCREEN_HOME, StartupScreenPolicy.normalize("profile"))
        assertEquals(StartupScreenPolicy.SCREEN_HOME, StartupScreenPolicy.normalize("unknown_tab"))
    }

    @Test
    fun availableScreens_excludesFeedWhenDisabledAndIncludesWhenEnabled() {
        val disabled = StartupScreenPolicy.availableScreens(isStreamFeedEnabled = false)
        assertEquals(
            listOf(
                StartupScreenPolicy.SCREEN_HOME,
                StartupScreenPolicy.SCREEN_FOLLOWING,
                StartupScreenPolicy.SCREEN_BROWSE,
                StartupScreenPolicy.SCREEN_BROWSE_CATEGORIES,
                StartupScreenPolicy.SCREEN_BROWSE_CLIPS
            ),
            disabled
        )
        assertFalse(StartupScreenPolicy.SCREEN_FEED in disabled)

        val enabled = StartupScreenPolicy.availableScreens(isStreamFeedEnabled = true)
        assertEquals(StartupScreenPolicy.SUPPORTED_SCREENS, enabled)
        assertTrue(StartupScreenPolicy.SCREEN_FEED in enabled)
    }

    @Test
    fun resolveInitialScreen_withExplicitLaunchIntent_alwaysReturnsNull() {
        val keys = listOf(
            null,
            "",
            StartupScreenPolicy.SCREEN_HOME,
            StartupScreenPolicy.SCREEN_FOLLOWING,
            StartupScreenPolicy.SCREEN_BROWSE,
            StartupScreenPolicy.SCREEN_BROWSE_CATEGORIES,
            StartupScreenPolicy.SCREEN_BROWSE_CLIPS,
            StartupScreenPolicy.SCREEN_FEED,
            "invalid"
        )
        for (key in keys) {
            assertNull(
                "Expected null for key=$key when streamFeed=false",
                StartupScreenPolicy.resolveInitialScreen(
                    configuredKey = key,
                    hasExplicitLaunchIntent = true,
                    isStreamFeedEnabled = false
                )
            )
            assertNull(
                "Expected null for key=$key when streamFeed=true",
                StartupScreenPolicy.resolveInitialScreen(
                    configuredKey = key,
                    hasExplicitLaunchIntent = true,
                    isStreamFeedEnabled = true
                )
            )
        }
    }

    @Test
    fun resolveInitialScreen_normalLaunch_resolvesConfiguredTab() {
        assertEquals(
            StartupScreenPolicy.SCREEN_HOME,
            StartupScreenPolicy.resolveInitialScreen(null, hasExplicitLaunchIntent = false, isStreamFeedEnabled = false)
        )
        assertEquals(
            StartupScreenPolicy.SCREEN_FOLLOWING,
            StartupScreenPolicy.resolveInitialScreen("following", hasExplicitLaunchIntent = false, isStreamFeedEnabled = false)
        )
        assertEquals(
            StartupScreenPolicy.SCREEN_BROWSE,
            StartupScreenPolicy.resolveInitialScreen("browse", hasExplicitLaunchIntent = false, isStreamFeedEnabled = false)
        )
        assertEquals(
            StartupScreenPolicy.SCREEN_BROWSE_CATEGORIES,
            StartupScreenPolicy.resolveInitialScreen("browse_categories", hasExplicitLaunchIntent = false, isStreamFeedEnabled = false)
        )
        assertEquals(
            StartupScreenPolicy.SCREEN_BROWSE_CLIPS,
            StartupScreenPolicy.resolveInitialScreen("browse_clips", hasExplicitLaunchIntent = false, isStreamFeedEnabled = false)
        )
    }

    @Test
    fun resolveInitialScreen_feedConfigured_respectsStreamFeedEnabledFlag() {
        assertEquals(
            StartupScreenPolicy.SCREEN_HOME,
            StartupScreenPolicy.resolveInitialScreen(
                configuredKey = StartupScreenPolicy.SCREEN_FEED,
                hasExplicitLaunchIntent = false,
                isStreamFeedEnabled = false
            )
        )
        assertEquals(
            StartupScreenPolicy.SCREEN_FEED,
            StartupScreenPolicy.resolveInitialScreen(
                configuredKey = StartupScreenPolicy.SCREEN_FEED,
                hasExplicitLaunchIntent = false,
                isStreamFeedEnabled = true
            )
        )
        assertEquals(
            StartupScreenPolicy.SCREEN_HOME,
            StartupScreenPolicy.effectiveScreen("  FEED ", isStreamFeedEnabled = false)
        )
        assertEquals(
            StartupScreenPolicy.SCREEN_FEED,
            StartupScreenPolicy.effectiveScreen("  FEED ", isStreamFeedEnabled = true)
        )
    }

    @Test
    fun hasExplicitLaunchIntent_detectsChannelDeepLinkAndActionViewOnly() {
        assertFalse(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = null,
                dataString = null,
                deepLinkUrl = null,
                openChannelSlug = null
            )
        )
        assertFalse(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = "android.intent.action.MAIN",
                dataString = null,
                deepLinkUrl = "   ",
                openChannelSlug = ""
            )
        )
        assertFalse(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = "android.intent.action.VIEW",
                dataString = "   ",
                deepLinkUrl = null,
                openChannelSlug = null
            )
        )
        assertFalse(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = "android.intent.action.MAIN",
                dataString = "https://kick.com/xqc",
                deepLinkUrl = null,
                openChannelSlug = null
            )
        )

        assertTrue(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = null,
                dataString = null,
                deepLinkUrl = null,
                openChannelSlug = "xqc"
            )
        )
        assertTrue(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = null,
                dataString = null,
                deepLinkUrl = "https://kick.com/xqc",
                openChannelSlug = null
            )
        )
        assertTrue(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = "android.intent.action.VIEW",
                dataString = "https://kick.com/browse",
                deepLinkUrl = null,
                openChannelSlug = null
            )
        )
        assertTrue(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = null,
                dataString = null,
                deepLinkUrl = null,
                openChannelSlug = null,
                openMentions = true
            )
        )
        assertTrue(
            StartupScreenPolicy.hasExplicitLaunchIntent(
                action = null,
                dataString = null,
                deepLinkUrl = null,
                openChannelSlug = null,
                openUpdateCheck = true
            )
        )
    }
}

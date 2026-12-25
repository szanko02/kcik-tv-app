package dev.xacnio.kciktv.mobile.util

import dev.xacnio.kciktv.shared.util.KickDeepLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KickLinkRoutingHelperTest {

    @Test
    fun resolveKickLinkAction_channelAndProfileTabs_routeAsOpenChannel() {
        assertEquals(
            KickLinkAction.OpenChannel("streamer", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickLinkRoutingHelper.resolveKickLinkAction("https://kick.com/streamer")
        )
        assertEquals(
            "streamer",
            KickLinkRoutingHelper.extractKickChannelSlug("https://kick.com/streamer")
        )
        assertEquals(
            KickLinkAction.OpenChannel("streamer", KickDeepLink.ChannelTab.ABOUT),
            KickLinkRoutingHelper.resolveKickLinkAction("https://www.kick.com/streamer/about")
        )
        assertEquals(
            "streamer",
            KickLinkRoutingHelper.extractKickChannelSlug("https://www.kick.com/streamer/about")
        )
    }

    @Test
    fun resolveKickLinkAction_clipsAndSections_doNotMisrouteAsChannels() {
        val clipUrl = "https://kick.com/streamer/clips/clip_123"
        assertEquals(
            KickLinkAction.OpenDeepLink(
                KickDeepLink.Clip(clipId = "clip_123", channelSlug = "streamer"),
                clipUrl
            ),
            KickLinkRoutingHelper.resolveKickLinkAction(clipUrl)
        )
        assertNull(KickLinkRoutingHelper.extractKickChannelSlug(clipUrl))

        val followingUrl = "https://kick.com/following"
        assertEquals(
            KickLinkAction.OpenDeepLink(KickDeepLink.Following, followingUrl),
            KickLinkRoutingHelper.resolveKickLinkAction(followingUrl)
        )
        assertNull(KickLinkRoutingHelper.extractKickChannelSlug(followingUrl))

        val videoUrl = "https://kick.com/streamer/videos/987?t=90"
        assertEquals(
            KickLinkAction.OpenDeepLink(
                KickDeepLink.Video(videoId = "987", channelSlug = "streamer", startTimeMs = 90_000L),
                videoUrl
            ),
            KickLinkRoutingHelper.resolveKickLinkAction(videoUrl)
        )
        assertNull(KickLinkRoutingHelper.extractKickChannelSlug(videoUrl))

        val categoryUrl = "https://kick.com/categories/just-chatting"
        assertEquals(
            KickLinkAction.OpenDeepLink(
                KickDeepLink.Category("just-chatting"),
                categoryUrl
            ),
            KickLinkRoutingHelper.resolveKickLinkAction(categoryUrl)
        )
        assertNull(KickLinkRoutingHelper.extractKickChannelSlug(categoryUrl))
    }

    @Test
    fun resolveKickLinkAction_unsupportedAndExternalUrls_preserveFullUrlExternally() {
        val loginUrl = "https://kick.com/login"
        assertEquals(
            KickLinkAction.OpenExternal(loginUrl),
            KickLinkRoutingHelper.resolveKickLinkAction(loginUrl)
        )
        assertNull(KickLinkRoutingHelper.extractKickChannelSlug(loginUrl))

        val unknownSubpath = "https://kick.com/streamer/unknown/subpath?a=1"
        assertEquals(
            KickLinkAction.OpenExternal(unknownSubpath),
            KickLinkRoutingHelper.resolveKickLinkAction(unknownSubpath)
        )
        assertNull(KickLinkRoutingHelper.extractKickChannelSlug(unknownSubpath))

        val externalUrl = "https://example.com/foo/bar?x=2"
        assertEquals(
            KickLinkAction.OpenExternal(externalUrl),
            KickLinkRoutingHelper.resolveKickLinkAction(externalUrl)
        )
        assertNull(KickLinkRoutingHelper.extractKickChannelSlug(externalUrl))
    }
}

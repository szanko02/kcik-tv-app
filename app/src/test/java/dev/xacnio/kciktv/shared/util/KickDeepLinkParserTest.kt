package dev.xacnio.kciktv.shared.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KickDeepLinkParserTest {

    @Test
    fun parse_nullBlankAndNonKickUrls_returnsNull() {
        assertNull(KickDeepLinkParser.parse(null))
        assertNull(KickDeepLinkParser.parse(""))
        assertNull(KickDeepLinkParser.parse("   "))
        assertNull(KickDeepLinkParser.parse("kick.com/xqc"))
        assertNull(KickDeepLinkParser.parse("https://twitch.tv/xqc"))
        assertNull(KickDeepLinkParser.parse("https://youtube.com/watch?v=123"))
        assertNull(KickDeepLinkParser.parse("https://evilkick.com/xqc"))
        assertNull(KickDeepLinkParser.parse("https://sub.kick.com/xqc"))
        assertNull(KickDeepLinkParser.parse("ftp://kick.com/xqc"))
        assertNull(KickDeepLinkParser.parse("mailto:test@kick.com"))
    }

    @Test
    fun parse_homeAndSchemesAndHosts() {
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("https://kick.com"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("https://kick.com/"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("http://kick.com/"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("https://www.kick.com/"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("https://m.kick.com/"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("https://player.kick.com/"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("HTTPS://WWW.KICK.COM/"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("kciktv://"))
        assertEquals(KickDeepLink.Home, KickDeepLinkParser.parse("kciktv://home"))
    }

    @Test
    fun parse_followingRoutes() {
        assertEquals(KickDeepLink.Following, KickDeepLinkParser.parse("https://kick.com/following"))
        assertEquals(KickDeepLink.Following, KickDeepLinkParser.parse("https://kick.com/following/"))
        assertEquals(KickDeepLink.Following, KickDeepLinkParser.parse("https://www.kick.com/following/live"))
        assertEquals(KickDeepLink.Following, KickDeepLinkParser.parse("https://m.kick.com/following/categories"))
        assertEquals(KickDeepLink.Following, KickDeepLinkParser.parse("http://kick.com/following/channels/"))
        assertEquals(KickDeepLink.Following, KickDeepLinkParser.parse("kciktv://following"))
    }

    @Test
    fun parse_browseAndDropsRoutes() {
        assertEquals(KickDeepLink.Browse(0), KickDeepLinkParser.parse("https://kick.com/browse"))
        assertEquals(KickDeepLink.Browse(0), KickDeepLinkParser.parse("https://kick.com/browse/"))
        assertEquals(KickDeepLink.Browse(0), KickDeepLinkParser.parse("https://kick.com/browse/live"))
        assertEquals(KickDeepLink.Browse(1), KickDeepLinkParser.parse("https://kick.com/browse/categories"))
        assertEquals(KickDeepLink.Browse(1), KickDeepLinkParser.parse("https://kick.com/categories/"))
        assertEquals(KickDeepLink.Browse(2), KickDeepLinkParser.parse("https://kick.com/browse/clips"))
        assertEquals(KickDeepLink.Browse(2), KickDeepLinkParser.parse("https://kick.com/clips"))
        assertEquals(KickDeepLink.Browse(0), KickDeepLinkParser.parse("https://kick.com/drops"))
        assertEquals(KickDeepLink.Browse(1), KickDeepLinkParser.parse("kciktv://browse/categories"))
        assertEquals(KickDeepLink.Browse(2), KickDeepLinkParser.parse("kciktv://browse/clips"))
    }

    @Test
    fun parse_categoryRoutes() {
        assertEquals(
            KickDeepLink.Category("just-chatting"),
            KickDeepLinkParser.parse("https://kick.com/category/just-chatting")
        )
        assertEquals(
            KickDeepLink.Category("just-chatting"),
            KickDeepLinkParser.parse("https://www.kick.com/categories/just-chatting/")
        )
        assertEquals(
            KickDeepLink.Category("valorant"),
            KickDeepLinkParser.parse("https://kick.com/categories/games/valorant")
        )
        assertEquals(
            KickDeepLink.Category("irl"),
            KickDeepLinkParser.parse("kciktv://category/irl")
        )
    }

    @Test
    fun parse_searchRoutes() {
        assertEquals(
            KickDeepLink.Search("gta rp"),
            KickDeepLinkParser.parse("https://kick.com/search?query=gta+rp")
        )
        assertEquals(
            KickDeepLink.Search("just chatting"),
            KickDeepLinkParser.parse("https://kick.com/search?q=just%20chatting")
        )
        assertEquals(
            KickDeepLink.Search("xqc"),
            KickDeepLinkParser.parse("https://m.kick.com/search/xqc/")
        )
        assertEquals(
            KickDeepLink.Search("valorant esports"),
            KickDeepLinkParser.parse("https://kick.com/search/valorant%20esports")
        )
        assertEquals(
            KickDeepLink.Browse(0),
            KickDeepLinkParser.parse("https://kick.com/search")
        )
        assertEquals(
            KickDeepLink.Browse(0),
            KickDeepLinkParser.parse("https://kick.com/search?q=%20")
        )
        assertEquals(
            KickDeepLink.Search("chess"),
            KickDeepLinkParser.parse("kciktv://search?q=chess")
        )
    }

    @Test
    fun parse_clipRoutes() {
        assertEquals(
            KickDeepLink.Clip(clipId = "clip_01ABC", channelSlug = null),
            KickDeepLinkParser.parse("https://kick.com/clips/clip_01ABC")
        )
        assertEquals(
            KickDeepLink.Clip(clipId = "clip_01ABC", channelSlug = null),
            KickDeepLinkParser.parse("https://kick.com/clip/clip_01ABC/")
        )
        assertEquals(
            KickDeepLink.Clip(clipId = "clip_01XYZ", channelSlug = "xqc"),
            KickDeepLinkParser.parse("https://kick.com/xqc/clips/clip_01XYZ")
        )
        assertEquals(
            KickDeepLink.Clip(clipId = "clip_999", channelSlug = "trainwreckstv"),
            KickDeepLinkParser.parse("https://www.kick.com/trainwreckstv?clip=clip_999")
        )
        assertEquals(
            KickDeepLink.Clip(clipId = "clip_888", channelSlug = "xqc"),
            KickDeepLinkParser.parse("https://m.kick.com/xqc/?clip=clip_888")
        )
        assertEquals(
            KickDeepLink.Clip(clipId = "clip_kcik", channelSlug = null),
            KickDeepLinkParser.parse("kciktv://clip/clip_kcik")
        )
    }

    @Test
    fun parse_videoRoutesWithTimestamps() {
        assertEquals(
            KickDeepLink.Video(videoId = "uuid-1234", channelSlug = null, startTimeMs = 0L),
            KickDeepLinkParser.parse("https://kick.com/video/uuid-1234")
        )
        assertEquals(
            KickDeepLink.Video(videoId = "uuid-1234", channelSlug = null, startTimeMs = 95_000L),
            KickDeepLinkParser.parse("https://kick.com/videos/uuid-1234?t=95")
        )
        assertEquals(
            KickDeepLink.Video(videoId = "vod-abc", channelSlug = "xqc", startTimeMs = 3_723_000L),
            KickDeepLinkParser.parse("https://kick.com/xqc/videos/vod-abc?t=1h2m3s")
        )
        assertEquals(
            KickDeepLink.Video(videoId = "vod-def", channelSlug = "adinross", startTimeMs = 310_000L),
            KickDeepLinkParser.parse("http://m.kick.com/adinross/videos/vod-def/?t=05:10")
        )
        assertEquals(
            KickDeepLink.Video(videoId = "vod-kcik", channelSlug = null, startTimeMs = 150_000L),
            KickDeepLinkParser.parse("kciktv://video/vod-kcik?t=2m30s")
        )
    }

    @Test
    fun parse_channelAndTabsAndPlayerAndChatRoutes() {
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickDeepLinkParser.parse("https://kick.com/xqc")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickDeepLinkParser.parse("https://www.kick.com/xqc/")
        )
        assertEquals(
            KickDeepLink.Channel("xqc_123-tv", KickDeepLink.ChannelTab.HOME),
            KickDeepLinkParser.parse("https://kick.com/xqc_123-tv/home")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.ABOUT),
            KickDeepLinkParser.parse("https://kick.com/xqc/about")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.VIDEOS),
            KickDeepLinkParser.parse("https://kick.com/xqc/videos")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.CLIPS),
            KickDeepLinkParser.parse("https://kick.com/xqc/clips")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickDeepLinkParser.parse("https://player.kick.com/xqc")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickDeepLinkParser.parse("https://kick.com/popout/xqc/chat")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickDeepLinkParser.parse("https://kick.com/xqc/chatroom")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickDeepLinkParser.parse("kciktv://channel/xqc")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.LIVE_OR_PROFILE),
            KickDeepLinkParser.parse("kciktv://xqc")
        )
        assertEquals(
            KickDeepLink.Channel("xqc", KickDeepLink.ChannelTab.VIDEOS),
            KickDeepLinkParser.parse("kciktv://channel/xqc/videos")
        )
    }

    @Test
    fun parse_reservedAndInvalidSlugs_returnsWebFallback() {
        val reservedPaths = listOf(
            "login", "register", "signup", "sign-up", "auth", "oauth",
            "settings", "dashboard", "creator-dashboard", "transactions",
            "subscriptions", "wallet", "terms-of-service", "privacy-policy",
            "community-guidelines", "dmca-policy", "help", "support", "blog",
            "press", "careers", "api", "cdn-cgi", "embed", "inventory",
            "notifications", "messages", "account", "profile", "leaderboard",
            "partner", "affiliate", "download", "app", "status", "security",
            "cookies", "legal", "about", "contact", "faq"
        )
        for (segment in reservedPaths) {
            val url = "https://kick.com/$segment"
            assertEquals(
                "Expected WebFallback for reserved path /$segment",
                KickDeepLink.WebFallback(url),
                KickDeepLinkParser.parse(url)
            )
        }

        // Invalid channel slugs -> WebFallback
        val tooShort = "https://kick.com/a"
        assertEquals(KickDeepLink.WebFallback(tooShort), KickDeepLinkParser.parse(tooShort))

        val tooLong = "https://kick.com/" + "a".repeat(41)
        assertEquals(KickDeepLink.WebFallback(tooLong), KickDeepLinkParser.parse(tooLong))

        val badChars = "https://kick.com/bad.slug"
        assertEquals(KickDeepLink.WebFallback(badChars), KickDeepLinkParser.parse(badChars))

        val unknownSubpath = "https://kick.com/xqc/unknown-tab"
        assertEquals(KickDeepLink.WebFallback(unknownSubpath), KickDeepLinkParser.parse(unknownSubpath))
    }

    @Test
    fun parseTimestampMs_parsesAllSupportedFormats() {
        assertEquals(0L, KickDeepLinkParser.parseTimestampMs(null))
        assertEquals(0L, KickDeepLinkParser.parseTimestampMs(""))
        assertEquals(0L, KickDeepLinkParser.parseTimestampMs("   "))
        assertEquals(90_000L, KickDeepLinkParser.parseTimestampMs("90"))
        assertEquals(95_000L, KickDeepLinkParser.parseTimestampMs("95"))
        assertEquals(3_723_000L, KickDeepLinkParser.parseTimestampMs("1h2m3s"))
        assertEquals(150_000L, KickDeepLinkParser.parseTimestampMs("2m30s"))
        assertEquals(3_600_000L, KickDeepLinkParser.parseTimestampMs("1h"))
        assertEquals(45_000L, KickDeepLinkParser.parseTimestampMs("45s"))
        assertEquals(754_000L, KickDeepLinkParser.parseTimestampMs("12:34"))
        assertEquals(310_000L, KickDeepLinkParser.parseTimestampMs("05:10"))
        assertEquals(3_723_000L, KickDeepLinkParser.parseTimestampMs("1:02:03"))
        assertEquals(0L, KickDeepLinkParser.parseTimestampMs("-10"))
        assertEquals(0L, KickDeepLinkParser.parseTimestampMs("invalid"))
        assertEquals(0L, KickDeepLinkParser.parseTimestampMs("12:99"))
    }
}

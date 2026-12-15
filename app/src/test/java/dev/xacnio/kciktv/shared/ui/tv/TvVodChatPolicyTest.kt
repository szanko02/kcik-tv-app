package dev.xacnio.kciktv.shared.ui.tv

import dev.xacnio.kciktv.shared.ui.tv.TvVodChatPolicy.PlayerStateKind
import dev.xacnio.kciktv.shared.ui.tv.TvVodChatPolicy.TickMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class TvVodChatPolicyTest {

    @Test
    fun policyConstantsMatchTvBounds() {
        assertEquals(200, TvVodChatPolicy.TV_CHAT_MESSAGE_LIMIT)
        assertEquals(16, TvVodChatPolicy.TV_VOD_MAX_PAGES)
        assertEquals(5_000L, TvVodChatPolicy.HLS_PROBE_TIMEOUT_MS)
        assertEquals(262_144, TvVodChatPolicy.HLS_MAX_MANIFEST_BYTES)
    }

    @Test
    fun resolveChannelIdFollowsPriorityAndIgnoresInvalidValues() {
        // 1. videoChannelId wins when positive
        assertEquals(
            101L,
            TvVodChatPolicy.resolveChannelId(
                videoChannelId = 101L,
                nestedChannelId = 202L,
                channelItemId = "303",
                chatInfoChannelId = 404L
            )
        )
        // 2. nestedChannelId used when videoChannelId is missing or non-positive
        assertEquals(
            202L,
            TvVodChatPolicy.resolveChannelId(
                videoChannelId = 0L,
                nestedChannelId = 202L,
                channelItemId = "303",
                chatInfoChannelId = 404L
            )
        )
        // 3. authoritative chatInfoChannelId preferred over string channelItemId
        assertEquals(
            404L,
            TvVodChatPolicy.resolveChannelId(
                videoChannelId = null,
                nestedChannelId = -5L,
                channelItemId = "303",
                chatInfoChannelId = 404L
            )
        )
        // 4. numeric channelItemId fallback when chatInfo unavailable
        assertEquals(
            303L,
            TvVodChatPolicy.resolveChannelId(
                videoChannelId = null,
                nestedChannelId = null,
                channelItemId = " 303 ",
                chatInfoChannelId = null
            )
        )
        // Slug-based Followed ChannelItem.id is rejected
        assertNull(
            TvVodChatPolicy.resolveChannelId(
                videoChannelId = null,
                nestedChannelId = null,
                channelItemId = "xqc",
                chatInfoChannelId = null
            )
        )
        // Non-positive channelItemId rejected
        assertNull(
            TvVodChatPolicy.resolveChannelId(
                videoChannelId = 0L,
                nestedChannelId = -1L,
                channelItemId = "0",
                chatInfoChannelId = -9L
            )
        )
    }

    @Test
    fun resolveVideoStartTimeMsFollowsWaterfallAndHandlesSpaceSeparatedUtc() {
        val hlsMs = 1_749_823_955_054L
        assertEquals(
            hlsMs,
            TvVodChatPolicy.resolveVideoStartTimeMs(
                hlsProgramDateTimeMs = hlsMs,
                startTime = "2025-06-13T14:12:30.000Z",
                nestedCreatedAt = "2025-06-13T14:12:20.000Z",
                createdAt = "2025-06-13T14:12:10.000Z"
            )
        )

        val expectedStartTime = TvVodChatPolicy.parseTimestampToEpochMillis("2025-06-13T14:12:30.000Z")!!
        // Space-separated UTC without offset (common in Kick v2 metadata)
        assertEquals(
            expectedStartTime,
            TvVodChatPolicy.resolveVideoStartTimeMs(
                hlsProgramDateTimeMs = null,
                startTime = "2025-06-13 14:12:30",
                nestedCreatedAt = "2025-06-13T14:12:20Z",
                createdAt = "2025-06-13T14:12:10Z"
            )
        )
        // Space-separated with explicit offset (+03:00 => 14:12:30Z)
        assertEquals(
            expectedStartTime,
            TvVodChatPolicy.resolveVideoStartTimeMs(
                hlsProgramDateTimeMs = 0L,
                startTime = "2025-06-13 17:12:30+03:00",
                nestedCreatedAt = null,
                createdAt = null
            )
        )
        // Falls back to nestedCreatedAt when startTime is zero-date / invalid
        val expectedNested = TvVodChatPolicy.parseTimestampToEpochMillis("2025-06-13T14:12:20.500Z")!!
        assertEquals(
            expectedNested,
            TvVodChatPolicy.resolveVideoStartTimeMs(
                hlsProgramDateTimeMs = null,
                startTime = "0001-01-01T00:00:00Z",
                nestedCreatedAt = "2025-06-13 14:12:20.5",
                createdAt = "2025-06-13T14:12:10Z"
            )
        )
        // Falls back to createdAt last
        val expectedCreated = TvVodChatPolicy.parseTimestampToEpochMillis("2025-06-13T14:12:10.000Z")!!
        assertEquals(
            expectedCreated,
            TvVodChatPolicy.resolveVideoStartTimeMs(
                hlsProgramDateTimeMs = -1L,
                startTime = "invalid",
                nestedCreatedAt = "",
                createdAt = "2025-06-13T14:12:10"
            )
        )
        // All invalid -> null
        assertNull(
            TvVodChatPolicy.resolveVideoStartTimeMs(
                hlsProgramDateTimeMs = null,
                startTime = "0001-01-01 00:00:00",
                nestedCreatedAt = null,
                createdAt = "not-a-date"
            )
        )
    }

    @Test
    fun extractHlsVariantUrlHandlesRelativeRootRelativeProtocolRelativeAndAbsolute() {
        val masterBase = "https://stream.kick.com/ivs/v1/abc/master.m3u8?token=xyz"

        val relativeMaster = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080
            1080p60/playlist.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1280x720
            720p60/playlist.m3u8
        """.trimIndent()
        assertEquals(
            "https://stream.kick.com/ivs/v1/abc/1080p60/playlist.m3u8",
            TvVodChatPolicy.extractHlsVariantUrl(relativeMaster, masterBase)
        )

        val rootRelativeMaster = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2000000
            /cdn/variants/720p.m3u8?sig=1
        """.trimIndent()
        assertEquals(
            "https://stream.kick.com/cdn/variants/720p.m3u8?sig=1",
            TvVodChatPolicy.extractHlsVariantUrl(rootRelativeMaster, masterBase)
        )

        val protocolRelativeMaster = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2000000
            //edge.kick.com/v/720p.m3u8
        """.trimIndent()
        assertEquals(
            "https://edge.kick.com/v/720p.m3u8",
            TvVodChatPolicy.extractHlsVariantUrl(protocolRelativeMaster, masterBase)
        )

        val absoluteMaster = "\uFEFF#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000\nhttps://other.cdn.net/v/index.m3u8\n"
        assertEquals(
            "https://other.cdn.net/v/index.m3u8",
            TvVodChatPolicy.extractHlsVariantUrl(absoluteMaster, masterBase)
        )
    }

    @Test
    fun extractHlsVariantUrlRejectsMediaPlaylistAndUnsafeSchemes() {
        val mediaPlaylist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            #EXT-X-PROGRAM-DATE-TIME:2025-06-13T14:12:35.054Z
            #EXTINF:4.000,
            segment00001.ts
        """.trimIndent()
        assertNull(
            TvVodChatPolicy.extractHlsVariantUrl(
                mediaPlaylist,
                "https://stream.kick.com/ivs/v1/abc/playlist.m3u8"
            )
        )

        val unsafeMaster = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1000
            file:///etc/passwd
        """.trimIndent()
        assertNull(
            TvVodChatPolicy.extractHlsVariantUrl(
                unsafeMaster,
                "https://stream.kick.com/ivs/v1/abc/master.m3u8"
            )
        )
    }

    @Test
    fun extractHlsProgramDateTimeMsParsesValidTagsWithMillisAndOffsets() {
        val variant = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:2
            #EXT-X-MEDIA-SEQUENCE:0
            #EXT-X-PROGRAM-DATE-TIME:2025-06-13T14:12:35.054Z
            #EXTINF:2.000,
            0.ts
        """.trimIndent()
        val parsed = TvVodChatPolicy.extractHlsProgramDateTimeMs(variant)
        assertNotNull(parsed)
        assertEquals("2025-06-13T14:12:35.054Z", TvVodChatPolicy.formatUtcIsoMillis(parsed!!))

        val withOffset = "\uFEFF#EXTM3U\n#EXT-X-PROGRAM-DATE-TIME:2025-06-13T16:12:35.054+02:00\n"
        assertEquals(parsed, TvVodChatPolicy.extractHlsProgramDateTimeMs(withOffset))

        val withoutTag = "#EXTM3U\n#EXTINF:2.000,\n0.ts"
        assertNull(TvVodChatPolicy.extractHlsProgramDateTimeMs(withoutTag))
    }

    @Test
    fun formatUtcIsoMillisIsDeterministicAcrossTimeZonesAndLocales() {
        val originalTz = TimeZone.getDefault()
        val originalLocale = Locale.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            Locale.setDefault(Locale("ar", "EG"))
            assertEquals("1970-01-01T00:00:00.000Z", TvVodChatPolicy.formatUtcIsoMillis(0L))
            val parsed = TvVodChatPolicy.parseTimestampToEpochMillis("2026-04-15T23:59:58.789Z")!!
            assertEquals("2026-04-15T23:59:58.789Z", TvVodChatPolicy.formatUtcIsoMillis(parsed))
        } finally {
            TimeZone.setDefault(originalTz)
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun shouldRunReplayRequiresAllFourConditions() {
        assertTrue(
            TvVodChatPolicy.shouldRunReplay(
                isVodActive = true,
                isChatVisible = true,
                isPipMode = false,
                isActivityStarted = true
            )
        )
        assertFalse(TvVodChatPolicy.shouldRunReplay(false, true, false, true))
        assertFalse(TvVodChatPolicy.shouldRunReplay(true, false, false, true))
        assertFalse(TvVodChatPolicy.shouldRunReplay(true, true, true, true))
        assertFalse(TvVodChatPolicy.shouldRunReplay(true, true, false, false))
    }

    @Test
    fun resolveTickModeGuardsPendingInitialSeekAndPause() {
        // Pending initial seek ALWAYS skips across every state to prevent false reset to 00:00
        for (state in PlayerStateKind.values()) {
            assertEquals(
                "Expected SKIP for pending seek in $state",
                TickMode.SKIP,
                TvVodChatPolicy.resolveTickMode(
                    hasPendingInitialSeek = true,
                    playerState = state,
                    isUserPaused = false
                )
            )
        }

        // IDLE always skips
        assertEquals(TickMode.SKIP, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.IDLE, false))
        assertEquals(TickMode.SKIP, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.IDLE, true))

        // Playing / Buffering when not paused -> DRAIN_AND_FETCH
        assertEquals(TickMode.DRAIN_AND_FETCH, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.PLAYING, false))
        assertEquals(TickMode.DRAIN_AND_FETCH, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.BUFFERING, false))

        // Paused halts HTTP fetches even if player reports PLAYING or BUFFERING
        assertEquals(TickMode.DRAIN_ONLY, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.PLAYING, true))
        assertEquals(TickMode.DRAIN_ONLY, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.BUFFERING, true))

        // READY / ENDED -> DRAIN_ONLY
        assertEquals(TickMode.DRAIN_ONLY, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.READY, false))
        assertEquals(TickMode.DRAIN_ONLY, TvVodChatPolicy.resolveTickMode(false, PlayerStateKind.ENDED, false))
    }
}

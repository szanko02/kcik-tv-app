package dev.xacnio.kciktv.shared.data.model

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebChannelVideosMapperTest {

    private val gson = Gson()

    @Test
    fun toListChannelVideo_convertsDurationSecondsToMillisAndNormalizesBlankSource() {
        val json = """
            {
              "data": [
                {
                  "id": "01a22e69-2b30-77b4-bd96-cf08a2bb583a",
                  "title": "Past Broadcast Title",
                  "is_live": false,
                  "duration": 38717,
                  "start_time": "2026-11-30T21:42:54Z",
                  "end_time": "2026-12-01T08:29:45Z",
                  "recording_url": "",
                  "thumbnail": {
                    "frame_ms": 19358500,
                    "src": "https://web.kick.com/api/v1/videos/01a22e69-2b30-77b4-bd96-cf08a2bb583a/thumbnails/19358500.jpeg",
                    "srcSet": ""
                  },
                  "viewer_count": 44804,
                  "language": "en",
                  "is_mature": true,
                  "category": {
                    "id": 19801,
                    "name": "Just Volleyball",
                    "slug": "just-volleyball"
                  },
                  "channel": {
                    "id": 668,
                    "slug": "xqc",
                    "username": "xQc"
                  }
                }
              ],
              "message": "Success"
            }
        """.trimIndent()

        val response = gson.fromJson(json, WebChannelVideosResponse::class.java)
        val item = response.data?.singleOrNull()
        assertNotNull(item)

        val mapped = item!!.toListChannelVideo(fallbackChannelId = 999L)

        // Duration converted from seconds -> milliseconds
        assertEquals(38_717_000L, mapped.duration)
        // Blank recording_url normalized to null (never "")
        assertNull(mapped.source)
        // UUIDv7 propagated into video.uuid and helper uuid
        assertEquals("01a22e69-2b30-77b4-bd96-cf08a2bb583a", mapped.video?.uuid)
        assertEquals("01a22e69-2b30-77b4-bd96-cf08a2bb583a", mapped.uuid)
        // Thumbnail src preserved
        assertEquals(
            "https://web.kick.com/api/v1/videos/01a22e69-2b30-77b4-bd96-cf08a2bb583a/thumbnails/19358500.jpeg",
            mapped.thumbnail?.src
        )
        assertNull(mapped.thumbnail?.srcset)
        // Channel, category & metadata preserved
        assertEquals(668L, mapped.channelId)
        assertEquals("Past Broadcast Title", mapped.sessionTitle)
        assertFalse(mapped.isLive == true)
        assertEquals(44804, mapped.views)
        assertEquals(44804, mapped.viewerCount)
        assertEquals("2026-11-30T21:42:54Z", mapped.createdAt)
        assertEquals("2026-11-30T21:42:54Z", mapped.startTime)
        assertEquals("en", mapped.language)
        assertEquals("Just Volleyball", mapped.categories?.firstOrNull()?.name)
        assertEquals("xqc", mapped.channel?.slug)
        assertEquals("xQc", mapped.channel?.user?.username)
    }

    @Test
    fun toListChannelVideo_preservesNonBlankRecordingUrlAndUsesFallbackChannelId() {
        val item = WebChannelVideoItem(
            id = "01a233fe-0840-76cf-9492-50c3ae1dc676",
            title = "Live Stream DVR",
            isLive = true,
            duration = 120L,
            startTime = "2026-12-01T23:43:36Z",
            endTime = null,
            recordingUrl = "https://stream.kick.com/abc/media/hls/master.m3u8",
            thumbnail = WebVideoThumbnail(
                src = "https://web.kick.com/api/v1/channels/668/thumbnail.jpeg",
                srcSet = "https://web.kick.com/api/v1/channels/668/thumbnail.jpeg 1x"
            ),
            viewerCount = 1234,
            language = "en",
            isMature = false,
            channelId = null,
            channel = null
        )

        val mapped = item.toListChannelVideo(fallbackChannelId = 668L)

        assertEquals(120_000L, mapped.duration)
        assertEquals("https://stream.kick.com/abc/media/hls/master.m3u8", mapped.source)
        assertEquals("01a233fe-0840-76cf-9492-50c3ae1dc676", mapped.video?.uuid)
        assertEquals("https://web.kick.com/api/v1/channels/668/thumbnail.jpeg", mapped.thumbnail?.src)
        assertEquals(668L, mapped.channelId)
        assertTrue(mapped.isLive == true)
    }

    @Test
    fun toChannelVideo_parsesDetailResponseWithRecordingUrlAndConvertsDuration() {
        val json = """
            {
              "data": {
                "id": "01a22e69-2b30-77b4-bd96-cf08a2bb583a",
                "title": "Detailed VOD",
                "is_live": false,
                "duration": 3600,
                "start_time": "2026-11-30T21:42:54Z",
                "end_time": "2026-11-30T22:42:54Z",
                "recording_url": "https://stream.kick.com/3c81249a5ce0/media/hls/master.m3u8",
                "thumbnail": {
                  "src": "https://web.kick.com/api/v1/videos/01a22e69-2b30-77b4-bd96-cf08a2bb583a/thumbnails/1800000.jpeg"
                },
                "viewer_count": 500,
                "language": "tr",
                "is_mature": true,
                "channel_id": 777
              },
              "message": "Success"
            }
        """.trimIndent()

        val response = gson.fromJson(json, WebChannelVideoDetailResponse::class.java)
        val item = response.data
        assertNotNull(item)

        val video = item!!.toChannelVideo(fallbackChannelId = 111L)

        assertEquals("01a22e69-2b30-77b4-bd96-cf08a2bb583a", video.uuid)
        assertEquals("01a22e69-2b30-77b4-bd96-cf08a2bb583a", video.video?.uuid)
        assertEquals("https://stream.kick.com/3c81249a5ce0/media/hls/master.m3u8", video.source)
        assertEquals(3_600_000L, video.duration)
        assertEquals("Detailed VOD", video.sessionTitle)
        assertEquals(
            "https://web.kick.com/api/v1/videos/01a22e69-2b30-77b4-bd96-cf08a2bb583a/thumbnails/1800000.jpeg",
            video.thumbnail?.src
        )
        assertEquals(500, video.views)
        assertEquals(500, video.viewerCount)
        assertEquals("tr", video.language)
        assertTrue(video.isMature == true)
        assertFalse(video.isLive == true)
        assertEquals(777L, video.channel?.id)
        assertEquals("2026-11-30T21:42:54Z", video.createdAt)
        assertEquals("2026-11-30T22:42:54Z", video.updatedAt)
    }

    @Test
    fun toChannelVideo_whitespaceRecordingUrlNormalizedToNullAndZeroDurationSafe() {
        val item = WebChannelVideoItem(
            id = "01a22e69-2b30-77b4-bd96-cf08a2bb583a",
            title = "Blank Source VOD",
            isLive = null,
            duration = null,
            recordingUrl = "   ",
            thumbnail = WebVideoThumbnail(src = "")
        )

        val listVideo = item.toListChannelVideo()
        val detailVideo = item.toChannelVideo()

        assertNull(listVideo.source)
        assertNull(detailVideo.source)
        assertEquals(0L, listVideo.duration)
        assertEquals(0L, detailVideo.duration)
        assertNull(listVideo.thumbnail)
        assertNull(detailVideo.thumbnail)
        assertFalse(listVideo.isLive == true)
        assertFalse(detailVideo.isLive == true)
    }
}

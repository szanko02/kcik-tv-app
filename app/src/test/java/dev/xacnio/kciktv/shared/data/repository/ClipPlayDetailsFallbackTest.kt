package dev.xacnio.kciktv.shared.data.repository

import com.google.gson.Gson
import dev.xacnio.kciktv.shared.data.model.ClipCategory
import dev.xacnio.kciktv.shared.data.model.ClipChannel
import dev.xacnio.kciktv.shared.data.model.ClipCreator
import dev.xacnio.kciktv.shared.data.model.ClipPlayDetails
import dev.xacnio.kciktv.shared.data.model.ClipPlayResponse
import dev.xacnio.kciktv.shared.data.model.WebClipDetailData
import dev.xacnio.kciktv.shared.data.model.WebClipDetailResponse
import dev.xacnio.kciktv.shared.data.model.toClipPlayResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class ClipPlayDetailsFallbackTest {

    private val gson = Gson()

    private fun <T> httpErr(code: Int): Response<T> =
        Response.error(code, "".toResponseBody(null))

    private fun legacyClipResponse(
        clipId: String,
        url: String = "https://clips.kick.com/clips/7d/$clipId/master.m3u8"
    ): ClipPlayResponse {
        return ClipPlayResponse(
            clip = ClipPlayDetails(
                id = clipId,
                livestreamId = "137471755",
                categoryId = "15",
                channelId = 20834754L,
                userId = 29736460L,
                title = "Legacy Clip Title",
                clipUrl = url,
                thumbnailUrl = "https://clips.kick.com/clips/7d/$clipId/thumbnail.webp",
                videoUrl = url,
                views = 1234,
                viewCount = 1234,
                duration = 31,
                startedAt = "2026-11-13T01:34:42Z",
                createdAt = "2026-12-08T12:26:41Z",
                vodStartsAt = 100L,
                isMature = false,
                vod = null,
                category = ClipCategory(15L, "Just Chatting", "just-chatting"),
                creator = ClipCreator(29736460L, "Creator", "creator", null),
                channel = ClipChannel(20834754L, "Streamer", "streamer", null)
            )
        )
    }

    @Test
    fun webClipDetailResponse_mapsAllFieldsToClipPlayResponse() {
        val json = """
            {
              "data": {
                "category": {
                  "id": 15,
                  "name": "Just Chatting",
                  "slug": "just-chatting"
                },
                "channel": {
                  "id": 33627094,
                  "is_live": true,
                  "is_verified": false,
                  "profile_picture": "https://files.kick.com/images/user/34689225/profile.webp",
                  "slug": "marlasingersoap",
                  "username": "marlasingersoap"
                },
                "created_at": "2026-12-25T09:32:11.656072Z",
                "creator": {
                  "id": 34782111,
                  "slug": "kristalx",
                  "username": "Kristalx"
                },
                "duration": 34,
                "id": "clip_01MAP8N24NB1JKQCG9Y8HRP22Q",
                "is_mature": true,
                "playback_url": "https://clips.kick.com/clips/02/clip_01MAP8N24NB1JKQCG9Y8HRP22Q/playlist.m3u8",
                "started_at": "2026-12-25T09:30:51Z",
                "thumbnail_url": "https://clips.kick.com/clips/02/clip_01MAP8N24NB1JKQCG9Y8HRP22Q/thumbnail.webp",
                "title": "Sample Clip Title",
                "video": {
                  "id": "01a2ac01-2570-7504-bd49-61be8be6a50d",
                  "offset": 8967,
                  "title": "Full Stream Title"
                },
                "views_count": 11
              },
              "message": "success"
            }
        """.trimIndent()

        val parsed = gson.fromJson(json, WebClipDetailResponse::class.java)
        val mapped = parsed.toClipPlayResponse()
        assertNotNull(mapped)
        val clip = mapped!!.clip
        assertNotNull(clip)

        assertEquals("clip_01MAP8N24NB1JKQCG9Y8HRP22Q", clip!!.id)
        assertEquals("Sample Clip Title", clip.title)
        assertEquals(
            "https://clips.kick.com/clips/02/clip_01MAP8N24NB1JKQCG9Y8HRP22Q/playlist.m3u8",
            clip.videoUrl
        )
        assertEquals(
            "https://clips.kick.com/clips/02/clip_01MAP8N24NB1JKQCG9Y8HRP22Q/playlist.m3u8",
            clip.clipUrl
        )
        assertEquals(
            "https://clips.kick.com/clips/02/clip_01MAP8N24NB1JKQCG9Y8HRP22Q/thumbnail.webp",
            clip.thumbnailUrl
        )
        assertEquals(34, clip.duration)
        assertEquals(11, clip.viewCount)
        assertEquals(11, clip.views)
        assertEquals("2026-12-25T09:30:51Z", clip.startedAt)
        assertEquals("2026-12-25T09:32:11.656072Z", clip.createdAt)
        assertEquals(true, clip.isMature)
        assertEquals(33627094L, clip.channelId)
        assertEquals("marlasingersoap", clip.channel?.slug)
        assertEquals("marlasingersoap", clip.channel?.username)
        assertEquals("https://files.kick.com/images/user/34689225/profile.webp", clip.channel?.profilePicture)
        assertEquals(34782111L, clip.userId)
        assertEquals("Kristalx", clip.creator?.username)
        assertEquals("15", clip.categoryId)
        assertEquals("Just Chatting", clip.category?.name)
        assertEquals("01a2ac01-2570-7504-bd49-61be8be6a50d", clip.vod?.id)
        assertEquals(8967L, clip.vodStartsAt)
    }

    @Test
    fun v1SuccessWithPlayableUrl_returnsImmediatelyWithoutCallingV2() = runBlocking {
        var v2Calls = 0
        val v1Body = WebClipDetailResponse(
            data = WebClipDetailData(
                id = "clip_01MAP8N24NB1JKQCG9Y8HRP22Q",
                title = "Live V1 Clip",
                playbackUrl = "https://clips.kick.com/clips/02/clip_01MAP8N24NB1JKQCG9Y8HRP22Q/playlist.m3u8",
                thumbnailUrl = "https://clips.kick.com/clips/02/clip_01MAP8N24NB1JKQCG9Y8HRP22Q/thumbnail.webp",
                duration = 34,
                viewsCount = 9
            )
        )

        val result = fetchClipPlayDetailsWithFallback(
            rawClipId = "  clip_01MAP8N24NB1JKQCG9Y8HRP22Q. ",
            v1Call = { id ->
                assertEquals("clip_01MAP8N24NB1JKQCG9Y8HRP22Q", id)
                Response.success(v1Body)
            },
            v2Call = {
                v2Calls++
                httpErr(404)
            }
        )

        assertTrue(result.isSuccess)
        assertEquals(0, v2Calls)
        val clip = result.getOrThrow().clip!!
        assertEquals("clip_01MAP8N24NB1JKQCG9Y8HRP22Q", clip.id)
        assertEquals("Live V1 Clip", clip.title)
        assertEquals(9, clip.viewCount)
    }

    @Test
    fun v1FailsWith404OrException_fallsBackToLegacyV2() = runBlocking {
        var v2Calls = 0

        val resultFromHttpErr = fetchClipPlayDetailsWithFallback(
            rawClipId = "clip_LEGACY1",
            v1Call = { httpErr(404) },
            v2Call = { id ->
                v2Calls++
                Response.success(legacyClipResponse(id))
            }
        )

        assertTrue(resultFromHttpErr.isSuccess)
        assertEquals(1, v2Calls)
        assertEquals("Legacy Clip Title", resultFromHttpErr.getOrThrow().clip?.title)

        val resultFromIoErr = fetchClipPlayDetailsWithFallback(
            rawClipId = "clip_LEGACY2",
            v1Call = { throw IOException("web.kick.com unreachable") },
            v2Call = { id ->
                v2Calls++
                Response.success(legacyClipResponse(id))
            }
        )

        assertTrue(resultFromIoErr.isSuccess)
        assertEquals(2, v2Calls)
        assertEquals("clip_LEGACY2", resultFromIoErr.getOrThrow().clip?.id)
    }

    @Test
    fun v1MissingPlaybackUrl_prefersV2WhenAvailableOtherwiseKeepsV1Metadata() = runBlocking {
        val v1NoUrl = WebClipDetailResponse(
            data = WebClipDetailData(
                id = "clip_NOURL",
                title = "Metadata Only",
                playbackUrl = "   ",
                thumbnailUrl = "https://clips.kick.com/thumb.webp",
                duration = 20,
                viewsCount = 5
            )
        )

        val preferredV2 = fetchClipPlayDetailsWithFallback(
            rawClipId = "clip_NOURL",
            v1Call = { Response.success(v1NoUrl) },
            v2Call = { id -> Response.success(legacyClipResponse(id)) }
        )

        assertTrue(preferredV2.isSuccess)
        assertEquals(
            "https://clips.kick.com/clips/7d/clip_NOURL/master.m3u8",
            preferredV2.getOrThrow().clip?.videoUrl
        )

        val keptV1 = fetchClipPlayDetailsWithFallback(
            rawClipId = "clip_NOURL",
            v1Call = { Response.success(v1NoUrl) },
            v2Call = { httpErr(404) }
        )

        assertTrue(keptV1.isSuccess)
        assertEquals("Metadata Only", keptV1.getOrThrow().clip?.title)
        assertNull(keptV1.getOrThrow().clip?.videoUrl)
    }

    @Test
    fun bothV1AndV2Fail_returnsFailure() = runBlocking {
        val result = fetchClipPlayDetailsWithFallback(
            rawClipId = "clip_DELETED",
            v1Call = { httpErr(400) },
            v2Call = { httpErr(404) }
        )

        assertTrue(result.isFailure)
        assertEquals("API error: 404", result.exceptionOrNull()?.message)
    }

    @Test
    fun blankClipId_failsImmediatelyWithoutNetworkCalls() = runBlocking {
        var calls = 0
        val result = fetchClipPlayDetailsWithFallback(
            rawClipId = "   ... ",
            v1Call = {
                calls++
                httpErr(404)
            },
            v2Call = {
                calls++
                httpErr(404)
            }
        )

        assertTrue(result.isFailure)
        assertEquals(0, calls)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun cancellationExceptionFromV1_propagatesWithoutCallingV2() = runBlocking {
        var v2Calls = 0
        var caughtCancel = false
        try {
            fetchClipPlayDetailsWithFallback(
                rawClipId = "clip_CANCEL",
                v1Call = { throw CancellationException("cancelled") },
                v2Call = {
                    v2Calls++
                    Response.success(legacyClipResponse("clip_CANCEL"))
                }
            )
        } catch (_: CancellationException) {
            caughtCancel = true
        }

        assertTrue(caughtCancel)
        assertEquals(0, v2Calls)
    }
}

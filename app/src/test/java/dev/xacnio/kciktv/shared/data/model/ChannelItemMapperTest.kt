package dev.xacnio.kciktv.shared.data.model

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelItemMapperTest {

    private val gson = Gson()

    @Test
    fun fromChannelDetailResponse_preservesMatureFlagWhenLivestreamIsMature() {
        val json = """
            {
              "id": 12345,
              "slug": "neexcsgo",
              "playback_url": "https://stream.kick.com/neexcsgo/master.m3u8",
              "verified": true,
              "user": {
                "id": 999,
                "username": "neexcsgo"
              },
              "livestream": {
                "id": 777888,
                "slug": "neexcsgo-live",
                "session_title": "18+ CS2",
                "viewer_count": 420,
                "is_live": true,
                "is_mature": true,
                "lang_iso": "en"
              }
            }
        """.trimIndent()

        val detail = gson.fromJson(json, ChannelDetailResponse::class.java)
        val item = ChannelItem.fromChannelDetailResponse(detail)

        assertTrue(item.isLive)
        assertTrue(item.isMature)
        assertEquals("neexcsgo", item.slug)
        assertEquals("neexcsgo", item.username)
        assertTrue(item.verified)
        assertEquals(777888L, item.livestreamId)
    }

    @Test
    fun fromChannelDetailResponse_supportsAlternateMatureKeyAndHandlesOfflineOrNonMature() {
        val alternateMatureJson = """
            {
              "id": 100,
              "slug": "altmature",
              "livestream": {
                "id": 200,
                "is_live": true,
                "mature": true
              }
            }
        """.trimIndent()
        val nonMatureJson = """
            {
              "id": 101,
              "slug": "safechan",
              "livestream": {
                "id": 201,
                "is_live": true,
                "is_mature": false
              }
            }
        """.trimIndent()
        val offlineJson = """
            {
              "id": 102,
              "slug": "offlinechan",
              "livestream": null
            }
        """.trimIndent()

        val altItem = ChannelItem.fromChannelDetailResponse(
            gson.fromJson(alternateMatureJson, ChannelDetailResponse::class.java)
        )
        val safeItem = ChannelItem.fromChannelDetailResponse(
            gson.fromJson(nonMatureJson, ChannelDetailResponse::class.java)
        )
        val offlineItem = ChannelItem.fromChannelDetailResponse(
            gson.fromJson(offlineJson, ChannelDetailResponse::class.java)
        )

        assertTrue(altItem.isMature)
        assertTrue(altItem.isLive)
        assertFalse(safeItem.isMature)
        assertTrue(safeItem.isLive)
        assertFalse(offlineItem.isMature)
        assertFalse(offlineItem.isLive)
    }
}

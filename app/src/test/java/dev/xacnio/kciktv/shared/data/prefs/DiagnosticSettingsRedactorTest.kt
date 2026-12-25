package dev.xacnio.kciktv.shared.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticSettingsRedactorTest {
    private val words = "SENTINEL_BLOCK_WORD_7f3a"
    private val users = "SENTINEL_BLOCK_USER_9c1d"
    private val highlight = "SENTINEL_HIGHLIGHT_2b8e"
    private val fav = "SENTINEL_FAV_SLUG_4d6f"

    private fun backup(): Map<String, Any?> = linkedMapOf(
        "chat_text_size" to 14,
        "chat_blacklist_words" to "$words,other",
        "chat_blacklist_users" to users,
        "chat_highlight_words" to highlight,
        "favorite_channel_slugs" to listOf(fav, "b"),
        "proxy_host" to "SENTINEL_HOST",
        "proxy_enabled" to true
    )

    @Test
    fun backupContainsSentinels() {
        val s = backup().toString()
        listOf(words, users, highlight, fav).forEach { assertTrue(s.contains(it)) }
    }

    @Test
    fun diagnosticNeverContainsSentinelsButKeepsCounts() {
        val d = DiagnosticSettingsRedactor.redact(backup())
        val s = d.toString()
        listOf(words, users, highlight, fav, "SENTINEL_HOST").forEach { assertFalse(s.contains(it)) }
        assertEquals(2, d["chatBlacklistWordsCount"])
        assertEquals(1, d["chatBlacklistUsersCount"])
        assertEquals(1, d["chatHighlightWordsCount"])
        assertEquals(2, d["favoriteChannelsCount"])
        assertEquals(14, d["chat_text_size"])
        assertEquals(true, d["proxy_enabled"])
    }
}

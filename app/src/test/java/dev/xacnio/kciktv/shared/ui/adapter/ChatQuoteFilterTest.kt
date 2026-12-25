package dev.xacnio.kciktv.shared.ui.adapter

import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.data.model.ChatMetadata
import dev.xacnio.kciktv.shared.data.model.ChatSender
import dev.xacnio.kciktv.shared.data.model.MessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatQuoteFilterTest {

    private fun makeReply(
        originalUsername: String?,
        originalContent: String?,
        originalId: String? = "orig-1",
        replyUsername: String = "alice",
        replyContent: String = "nice message"
    ): ChatMessage {
        return ChatMessage(
            id = "reply-1",
            content = replyContent,
            sender = ChatSender(1L, replyUsername, null, emptyList()),
            type = MessageType.CHAT,
            metadata = ChatMetadata(
                originalSender = originalUsername?.let { ChatSender(2L, it, null, emptyList()) },
                originalMessageContent = originalContent,
                originalMessageId = originalId
            )
        )
    }

    @Test
    fun sanitizeMessage_noOrEmptyMetadata_returnsOriginalMessage() {
        val noMeta = ChatMessage(
            id = "m1",
            content = "hello",
            sender = ChatSender(1L, "alice", null, emptyList())
        )
        assertSame(noMeta, ChatQuoteFilter.sanitizeMessage(noMeta, listOf("bad"), setOf("bob"), hideBots = true))

        val emptyMeta = makeReply(originalUsername = null, originalContent = "")
        assertSame(emptyMeta, ChatQuoteFilter.sanitizeMessage(emptyMeta, listOf("bad"), setOf("bob"), hideBots = true))
    }

    @Test
    fun sanitizeMessage_allowedQuote_keepsMetadataIntact() {
        val msg = makeReply(originalUsername = "charlie", originalContent = "good vibes")
        val result = ChatQuoteFilter.sanitizeMessage(msg, listOf("spam"), setOf("troll"), hideBots = true)
        assertSame(msg, result)
        assertFalse(ChatQuoteFilter.isQuoteBlocked(msg.metadata, listOf("spam"), setOf("troll"), hideBots = true))
    }

    @Test
    fun sanitizeMessage_blockedOriginalSender_stripsOnlyQuoteMetadata() {
        val msg = makeReply(originalUsername = " @BlockedUser ", originalContent = "clean text")
        val result = ChatQuoteFilter.sanitizeMessage(msg, emptyList(), setOf("blockeduser"), hideBots = false)

        assertNull(result.metadata)
        assertEquals("alice", result.sender.username)
        assertEquals("nice message", result.content)
        assertTrue(ChatQuoteFilter.isQuoteBlocked(msg.metadata, emptyList(), setOf("blockeduser"), hideBots = false))
    }

    @Test
    fun sanitizeMessage_blockedWordInQuote_stripsOnlyQuoteMetadata() {
        val msg = makeReply(originalUsername = "charlie", originalContent = "Check this SCAM link")
        val result = ChatQuoteFilter.sanitizeMessage(msg, listOf("scam"), emptySet(), hideBots = false)

        assertNull(result.metadata)
        assertEquals("alice", result.sender.username)
        assertEquals("nice message", result.content)
    }

    @Test
    fun sanitizeMessage_knownBotQuote_respectsHideBotsFlag() {
        val msg = makeReply(originalUsername = "BotRix", originalContent = "subscribe now")

        assertSame(msg, ChatQuoteFilter.sanitizeMessage(msg, emptyList(), emptySet(), hideBots = false))
        val stripped = ChatQuoteFilter.sanitizeMessage(msg, emptyList(), emptySet(), hideBots = true)
        assertNull(stripped.metadata)
        assertEquals("nice message", stripped.content)
    }
}

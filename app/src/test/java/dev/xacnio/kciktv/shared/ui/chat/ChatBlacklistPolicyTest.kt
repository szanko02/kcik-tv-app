package dev.xacnio.kciktv.shared.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBlacklistPolicyTest {

    @Test
    fun parseBlockedWords_splitsNewlinesAndCommasTrimsLowercasesAndDeduplicates() {
        val raw = "  Spam , free crypto\r\nSCAM\nspam,\n ,  \r\n  Casino  "
        assertEquals(
            listOf("spam", "free crypto", "scam", "casino"),
            ChatBlacklistPolicy.parseBlockedWords(raw)
        )
    }

    @Test
    fun parseBlockedWords_returnsEmptyForNullOrBlankInput() {
        assertEquals(emptyList<String>(), ChatBlacklistPolicy.parseBlockedWords(null))
        assertEquals(emptyList<String>(), ChatBlacklistPolicy.parseBlockedWords(""))
        assertEquals(emptyList<String>(), ChatBlacklistPolicy.parseBlockedWords("  , \n \r\n , "))
    }

    @Test
    fun parseBlockedUsers_stripsLeadingAtTrimsLowercasesAndDeduplicates() {
        val raw = "@Alice, bob\r\n@@CHARLIE\n  @ alice \n@,\n ,  "
        assertEquals(
            setOf("alice", "bob", "charlie"),
            ChatBlacklistPolicy.parseBlockedUsers(raw)
        )
    }

    @Test
    fun parseBlockedUsers_returnsEmptyForNullOrBlankInput() {
        assertEquals(emptySet<String>(), ChatBlacklistPolicy.parseBlockedUsers(null))
        assertEquals(emptySet<String>(), ChatBlacklistPolicy.parseBlockedUsers(""))
        assertEquals(emptySet<String>(), ChatBlacklistPolicy.parseBlockedUsers(" @ , \n @@ "))
    }

    @Test
    fun normalizeUsername_handlesWhitespaceAndLeadingAtSigns() {
        assertEquals("", ChatBlacklistPolicy.normalizeUsername(null))
        assertEquals("", ChatBlacklistPolicy.normalizeUsername("   "))
        assertEquals("", ChatBlacklistPolicy.normalizeUsername("@@"))
        assertEquals("mod_user", ChatBlacklistPolicy.normalizeUsername("  @Mod_User  "))
        assertEquals("mod_user", ChatBlacklistPolicy.normalizeUsername("@@mod_user"))
    }

    @Test
    fun shouldFilterMessage_matchesBlockedUserExactlyAndCaseInsensitively() {
        val blockedUsers = "@Spammer_1\nToxicGuy, @AnotherUser"

        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("spammer_1", "hi", null, blockedUsers))
        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("SPAMMER_1", "hi", "", blockedUsers))
        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("@toxicguy", "hello", null, blockedUsers))
        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("  AnotherUser ", "gg", null, blockedUsers))

        // Must be exact match, not substring
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("spammer_12", "hi", null, blockedUsers))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("not_toxicguy", "hi", null, blockedUsers))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("toxic", "hi", null, blockedUsers))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("", "hi", null, blockedUsers))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage(null, "hi", null, blockedUsers))
    }

    @Test
    fun shouldFilterMessage_matchesBlockedWordAndPhraseSubstringsCaseInsensitively() {
        val blockedWords = "spam\nfree crypto, казино\r\n[emote:123:bad]"

        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("alice", "SPAM alert", blockedWords, null))
        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("alice", "this is antispam!", blockedWords, null))
        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("alice", "Get Free Crypto NOW", blockedWords, null))
        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("alice", "Играй в КАЗИНО", blockedWords, null))
        assertTrue(ChatBlacklistPolicy.shouldFilterMessage("alice", "look [emote:123:BAD]", blockedWords, null))

        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("alice", "hello chat", blockedWords, null))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("alice", "", blockedWords, null))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("alice", null, blockedWords, null))
    }

    @Test
    fun shouldFilterMessage_filtersWhenEitherUserOrWordMatches() {
        assertTrue(
            ChatBlacklistPolicy.shouldFilterMessage(
                senderUsername = "banned_user",
                content = "completely clean text",
                blockedWordsRaw = "spoiler",
                blockedUsersRaw = "banned_user"
            )
        )
        assertTrue(
            ChatBlacklistPolicy.shouldFilterMessage(
                senderUsername = "clean_user",
                content = "huge Spoiler here",
                blockedWordsRaw = "spoiler",
                blockedUsersRaw = "banned_user"
            )
        )
        assertFalse(
            ChatBlacklistPolicy.shouldFilterMessage(
                senderUsername = "clean_user",
                content = "nice stream!",
                blockedWordsRaw = "spoiler",
                blockedUsersRaw = "banned_user"
            )
        )
    }

    @Test
    fun shouldFilterMessage_preservesMessagesWhenBlacklistsAreEmptyOrNull() {
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("alice", "hello", null, null))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("alice", "hello", "", ""))
        assertFalse(ChatBlacklistPolicy.shouldFilterMessage("alice", "hello", " , \n ", " @ \n , "))
    }

    @Test
    fun shouldFilterParsed_matchesPreParsedCollections() {
        val words = ChatBlacklistPolicy.parseBlockedWords("buy followers, scam")
        val users = ChatBlacklistPolicy.parseBlockedUsers("@troll")

        assertTrue(ChatBlacklistPolicy.shouldFilterParsed("Troll", "nice", words, users))
        assertTrue(ChatBlacklistPolicy.shouldFilterParsed("viewer", "cheap BUY FOLLOWERS", words, users))
        assertFalse(ChatBlacklistPolicy.shouldFilterParsed("troll2", "good game", words, users))
        assertFalse(ChatBlacklistPolicy.shouldFilterParsed("viewer", "good game", emptyList(), emptySet()))
    }
}

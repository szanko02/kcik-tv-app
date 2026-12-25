package dev.xacnio.kciktv.shared.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatNoiseFilterPolicyTest {

    @Test
    fun knownBotUsernames_containsExpectedSet() {
        assertEquals(
            setOf(
                "botrix",
                "kickbot",
                "nightbot",
                "streamelements",
                "streamlabs",
                "fossabot",
                "moobot",
                "wizebot",
                "mrbot",
                "casterlabs",
                "mrdestructoid",
                "soundalerts",
                "sery_bot",
                "kofistreambot",
                "creatisbot"
            ),
            ChatNoiseFilterPolicy.KNOWN_BOT_USERNAMES
        )
    }

    @Test
    fun isKnownBot_matchesExactNormalizedLogins() {
        assertTrue(ChatNoiseFilterPolicy.isKnownBot("botrix"))
        assertTrue(ChatNoiseFilterPolicy.isKnownBot("BotRix"))
        assertTrue(ChatNoiseFilterPolicy.isKnownBot("  @NIGHTBOT  "))
        assertTrue(ChatNoiseFilterPolicy.isKnownBot("@@Sery_Bot"))
        assertTrue(ChatNoiseFilterPolicy.isKnownBot("CreatisBot"))

        assertFalse(ChatNoiseFilterPolicy.isKnownBot("botrix123"))
        assertFalse(ChatNoiseFilterPolicy.isKnownBot("not_nightbot"))
        assertFalse(ChatNoiseFilterPolicy.isKnownBot("regular_viewer"))
        assertFalse(ChatNoiseFilterPolicy.isKnownBot(""))
        assertFalse(ChatNoiseFilterPolicy.isKnownBot("   "))
        assertFalse(ChatNoiseFilterPolicy.isKnownBot(null))
    }

    @Test
    fun shouldHideMessage_allFlagsDisabled_hidesNothing() {
        val allTypes = listOf(
            "CHAT", "SYSTEM", "INFO", "RESTORE_BUTTON",
            "REWARD", "CELEBRATION", "GIFT", "DIVIDER", "LOAD_MISSED"
        )
        for (type in allTypes) {
            assertFalse(
                "Expected $type not to be hidden",
                ChatNoiseFilterPolicy.shouldHideMessage(
                    senderUsername = "botrix",
                    messageTypeName = type,
                    hideBots = false,
                    hideSubNotices = false,
                    hideRedemptions = false,
                    hideServiceMessages = false
                )
            )
        }
    }

    @Test
    fun shouldHideMessage_hideBots_onlyHidesKnownBotsOnFilterableTypes() {
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("BotRix", "CHAT", true, false, false, false))
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("@kickbot", "REWARD", true, false, false, false))
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("streamelements", "CELEBRATION", true, false, false, false))
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("soundalerts", "GIFT", true, false, false, false))

        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "CHAT", true, false, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("nightbot", "SYSTEM", true, false, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("nightbot", "INFO", true, false, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("botrix", "RESTORE_BUTTON", true, false, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("botrix", "DIVIDER", true, false, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("botrix", "LOAD_MISSED", true, false, false, false))
    }

    @Test
    fun shouldHideMessage_hideSubNotices_hidesCelebrationAndGift() {
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "CELEBRATION", false, true, false, false))
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "GIFT", false, true, false, false))
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("viewer", " celebration ", false, true, false, false))

        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "CHAT", false, true, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "REWARD", false, true, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("System", "SYSTEM", false, true, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("System", "INFO", false, true, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("", "DIVIDER", false, true, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("", "LOAD_MISSED", false, true, false, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("", "RESTORE_BUTTON", false, true, false, false))
    }

    @Test
    fun shouldHideMessage_hideRedemptions_hidesOnlyReward() {
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "REWARD", false, false, true, false))

        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "CHAT", false, false, true, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "CELEBRATION", false, false, true, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "GIFT", false, false, true, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("System", "SYSTEM", false, false, true, false))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("System", "INFO", false, false, true, false))
    }

    @Test
    fun shouldHideMessage_hideServiceMessages_hidesSystemAndInfoButNotControls() {
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("System", "SYSTEM", false, false, false, true))
        assertTrue(ChatNoiseFilterPolicy.shouldHideMessage("System", "INFO", false, false, false, true))

        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("", "RESTORE_BUTTON", false, false, false, true))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("", "DIVIDER", false, false, false, true))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("", "LOAD_MISSED", false, false, false, true))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "CHAT", false, false, false, true))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "REWARD", false, false, false, true))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "CELEBRATION", false, false, false, true))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("viewer", "GIFT", false, false, false, true))
    }

    @Test
    fun shouldHideMessage_systemSubAndGiftIds_respectHideSubNoticesNotHideServiceMessages() {
        val subIds = listOf("sub_alice_123", "gift_main_456", "gift_indiv_456_0")
        for (id in subIds) {
            assertFalse(
                "hideServiceMessages must not hide $id when hideSubNotices is false",
                ChatNoiseFilterPolicy.shouldHideMessage(
                    senderUsername = "System",
                    messageTypeName = "SYSTEM",
                    hideBots = false,
                    hideSubNotices = false,
                    hideRedemptions = false,
                    hideServiceMessages = true,
                    messageId = id
                )
            )
            assertTrue(
                "hideSubNotices must hide $id",
                ChatNoiseFilterPolicy.shouldHideMessage(
                    senderUsername = "System",
                    messageTypeName = "SYSTEM",
                    hideBots = false,
                    hideSubNotices = true,
                    hideRedemptions = false,
                    hideServiceMessages = false,
                    messageId = id
                )
            )
        }
        // Generic SYSTEM service message (non-sub ID) is still governed by hideServiceMessages
        assertTrue(
            ChatNoiseFilterPolicy.shouldHideMessage(
                senderUsername = "System",
                messageTypeName = "SYSTEM",
                hideBots = false,
                hideSubNotices = false,
                hideRedemptions = false,
                hideServiceMessages = true,
                messageId = "sys_slowmode_1"
            )
        )
    }

    @Test
    fun shouldHideMessage_unknownTypeReturnsFalse() {
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("botrix", "UNKNOWN_TYPE", true, true, true, true))
        assertFalse(ChatNoiseFilterPolicy.shouldHideMessage("botrix", "", true, true, true, true))
    }

    @Test
    fun parseHighlightWords_splitsTrimsLowercasesDropsBlanksAndDeduplicates() {
        val raw = "  Giveaway , drop code\r\nGIVEAWAY\ndrop code,\n ,  \r\n  Турнир  "
        assertEquals(
            listOf("giveaway", "drop code", "турнир"),
            ChatNoiseFilterPolicy.parseHighlightWords(raw)
        )
    }

    @Test
    fun parseHighlightWords_returnsEmptyForNullOrBlank() {
        assertEquals(emptyList<String>(), ChatNoiseFilterPolicy.parseHighlightWords(null))
        assertEquals(emptyList<String>(), ChatNoiseFilterPolicy.parseHighlightWords(""))
        assertEquals(emptyList<String>(), ChatNoiseFilterPolicy.parseHighlightWords(" , \r\n \n "))
    }

    @Test
    fun matchesHighlightWords_matchesSubstringsCaseInsensitively() {
        val words = ChatNoiseFilterPolicy.parseHighlightWords("Giveaway, drop code\nтурнир")

        assertTrue(ChatNoiseFilterPolicy.matchesHighlightWords("Huge GIVEAWAY starting now!", words))
        assertTrue(ChatNoiseFilterPolicy.matchesHighlightWords("pre-giveaway hype", words))
        assertTrue(ChatNoiseFilterPolicy.matchesHighlightWords("Here is the Drop Code!", words))
        assertTrue(ChatNoiseFilterPolicy.matchesHighlightWords("Скоро ТУРНИР", words))

        assertFalse(ChatNoiseFilterPolicy.matchesHighlightWords("normal chat message", words))
        assertFalse(ChatNoiseFilterPolicy.matchesHighlightWords("", words))
        assertFalse(ChatNoiseFilterPolicy.matchesHighlightWords(null, words))
        assertFalse(ChatNoiseFilterPolicy.matchesHighlightWords("giveaway", emptyList()))
        assertFalse(ChatNoiseFilterPolicy.matchesHighlightWords("giveaway", listOf("")))
    }
}

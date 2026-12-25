/**
 * File: ChatNoiseFilterPolicy.kt
 *
 * Description: Pure Kotlin policy helpers for hiding noisy chat messages (known bots,
 *              subscription/gift notices, reward redemptions, service messages) and
 *              matching custom highlight words.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.chat

import java.util.Locale

object ChatNoiseFilterPolicy {

    /**
     * Lowercase logins of common Kick/streaming chat bots hidden when bot filtering is enabled.
     */
    val KNOWN_BOT_USERNAMES: Set<String> = setOf(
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
    )

    // Exact enum names from dev.xacnio.kciktv.shared.data.model.MessageType.
    private val SUB_NOTICE_MESSAGE_TYPES: Set<String> = setOf("CELEBRATION", "GIFT")
    private val REDEMPTION_MESSAGE_TYPES: Set<String> = setOf("REWARD")
    private val SERVICE_MESSAGE_TYPES: Set<String> = setOf("SYSTEM", "INFO")
    // Mirrors ChatUiManager.isMessageBlacklisted so UI controls (RESTORE_BUTTON, DIVIDER,
    // LOAD_MISSED) and service messages are never hidden by the bot filter alone.
    private val BOT_FILTERABLE_MESSAGE_TYPES: Set<String> = setOf("CHAT", "REWARD", "CELEBRATION", "GIFT")

    /**
     * Returns true if [username] matches a known bot login (case-insensitive exact match
     * after trimming whitespace and stripping optional leading `@` characters).
     */
    fun isKnownBot(username: String?): Boolean {
        val normalized = ChatBlacklistPolicy.normalizeUsername(username)
        return normalized.isNotEmpty() && normalized in KNOWN_BOT_USERNAMES
    }

    /**
     * Kick WebSocket SubscriptionEvent and GiftedSubscriptionsEvent emit `SYSTEM` messages with
     * `sub_`, `gift_main_`, or `gift_indiv_` IDs. Classify them as subscription notices so
     * [hideServiceMessages] never hides subscriptions while [hideSubNotices] is disabled.
     */
    fun isSystemSubOrGiftNotice(messageTypeName: String, messageId: String?): Boolean {
        if (messageTypeName.trim().uppercase(Locale.ROOT) != "SYSTEM") return false
        val id = messageId ?: return false
        return id.startsWith("sub_") || id.startsWith("gift_main_") || id.startsWith("gift_indiv_")
    }

    /**
     * Returns true if a chat item with [senderUsername] and [messageTypeName] (an exact
     * `MessageType` enum name from `ChatMessage.kt`) should be hidden under the active flags.
     *
     * Local UI control markers (`RESTORE_BUTTON`, `DIVIDER`, `LOAD_MISSED`) are never hidden.
     */
    fun shouldHideMessage(
        senderUsername: String?,
        messageTypeName: String,
        hideBots: Boolean,
        hideSubNotices: Boolean,
        hideRedemptions: Boolean,
        hideServiceMessages: Boolean,
        messageId: String? = null
    ): Boolean {
        val normalizedType = messageTypeName.trim().uppercase(Locale.ROOT)
        if (isSystemSubOrGiftNotice(normalizedType, messageId)) {
            return hideSubNotices
        }
        if (hideSubNotices && normalizedType in SUB_NOTICE_MESSAGE_TYPES) return true
        if (hideRedemptions && normalizedType in REDEMPTION_MESSAGE_TYPES) return true
        if (hideServiceMessages && normalizedType in SERVICE_MESSAGE_TYPES) return true
        if (hideBots && normalizedType in BOT_FILTERABLE_MESSAGE_TYPES && isKnownBot(senderUsername)) return true
        return false
    }

    /**
     * Parses `\r`, `\n`, or `,` separated highlight words/phrases into a distinct, trimmed,
     * lowercased ([Locale.ROOT]) list preserving first-seen order. Blank entries are dropped.
     */
    fun parseHighlightWords(raw: String?): List<String> {
        return ChatBlacklistPolicy.parseBlockedWords(raw)
    }

    /**
     * Returns true if [content] contains any entry from [highlightWords] as a
     * case-insensitive substring.
     */
    fun matchesHighlightWords(content: String?, highlightWords: List<String>): Boolean {
        return ChatBlacklistPolicy.containsBlockedWord(content, highlightWords)
    }
}

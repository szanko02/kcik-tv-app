/**
 * File: ChatBlacklistPolicy.kt
 *
 * Description: Pure Kotlin policy helpers for client-side chat word and user blacklisting.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.chat

import java.util.Locale

object ChatBlacklistPolicy {

    /**
     * Parses newline- or comma-separated blocked words/phrases into a distinct, trimmed,
     * lowercased list. Blank entries are ignored.
     */
    fun parseBlockedWords(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\r', '\n', ',')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /**
     * Parses newline- or comma-separated blocked usernames into a trimmed, lowercased set
     * with optional leading `@` characters stripped. Blank entries are ignored.
     */
    fun parseBlockedUsers(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split('\r', '\n', ',')
            .map { normalizeUsername(it) }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    /**
     * Normalizes a chat login for case-insensitive exact comparison by trimming whitespace,
     * stripping optional leading `@` characters, and lowercasing with [Locale.ROOT].
     */
    fun normalizeUsername(username: String?): String {
        if (username.isNullOrBlank()) return ""
        return username.trim().trimStart('@').trim().lowercase(Locale.ROOT)
    }

    /**
     * Returns true if [senderUsername] matches any entry in the pre-parsed [blockedUsers] set.
     * Matching is case-insensitive and exact (after stripping optional leading `@`).
     */
    fun isUserBlocked(senderUsername: String?, blockedUsers: Set<String>): Boolean {
        if (blockedUsers.isEmpty()) return false
        val normalized = normalizeUsername(senderUsername)
        return normalized.isNotEmpty() && normalized in blockedUsers
    }

    /**
     * Returns true if [content] contains any entry from the pre-parsed [blockedWords] list
     * as a case-insensitive substring.
     */
    fun containsBlockedWord(content: String?, blockedWords: List<String>): Boolean {
        if (blockedWords.isEmpty() || content.isNullOrEmpty()) return false
        val normalizedContent = content.lowercase(Locale.ROOT)
        return blockedWords.any { word -> word.isNotEmpty() && normalizedContent.contains(word) }
    }

    /**
     * Returns true if a chat message should be filtered using pre-parsed blacklist collections.
     * Use this on hot chat paths to avoid reparsing raw preference strings per message.
     */
    fun shouldFilterParsed(
        senderUsername: String?,
        content: String?,
        blockedWords: List<String>,
        blockedUsers: Set<String>
    ): Boolean {
        return isUserBlocked(senderUsername, blockedUsers) ||
            containsBlockedWord(content, blockedWords)
    }

    /**
     * Returns true if a chat message from [senderUsername] with [content] matches either the
     * raw newline/comma-separated [blockedWordsRaw] or [blockedUsersRaw] blacklist entries.
     */
    fun shouldFilterMessage(
        senderUsername: String?,
        content: String?,
        blockedWordsRaw: String?,
        blockedUsersRaw: String?
    ): Boolean {
        val blockedUsers = parseBlockedUsers(blockedUsersRaw)
        if (isUserBlocked(senderUsername, blockedUsers)) return true
        val blockedWords = parseBlockedWords(blockedWordsRaw)
        return containsBlockedWord(content, blockedWords)
    }
}

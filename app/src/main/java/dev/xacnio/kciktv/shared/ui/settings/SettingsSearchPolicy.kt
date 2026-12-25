/**
 * File: SettingsSearchPolicy.kt
 *
 * Description: Pure Kotlin search and ranking policy for settings search on mobile.
 * Supports case-insensitive multi-word tokenized matching across title, subtitle, and keywords
 * without Android dependencies.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.settings

import java.util.Locale

data class SettingsSearchItem(
    val id: String,
    val categoryKey: String,
    val title: String,
    val subtitle: String = "",
    val keywords: String = ""
)

object SettingsSearchPolicy {

    private val WHITESPACE_REGEX = Regex("\\s+")

    private data class RankedMatch(
        val item: SettingsSearchItem,
        val tier: Int,
        val nonWordPrefix: Int,
        val firstMatchIndex: Int,
        val titleLength: Int,
        val originalIndex: Int
    )

    private val MATCH_COMPARATOR = compareBy<RankedMatch>(
        { it.tier },
        { it.nonWordPrefix },
        { it.firstMatchIndex },
        { it.titleLength },
        { it.originalIndex }
    )

    /**
     * Searches [items] using [query].
     *
     * Rules:
     * - Returns an empty list for blank or whitespace-only queries.
     * - Matches case-insensitively with [Locale.ROOT].
     * - Splits [query] on whitespace and requires ALL tokens to match across
     *   [SettingsSearchItem.title], [SettingsSearchItem.subtitle], or [SettingsSearchItem.keywords].
     * - Ranks exact title matches > prefix title matches > title substring matches >
     *   all tokens in title > partial title + other fields > subtitle matches > keyword matches.
     * - Preserves original order as the final tie-breaker.
     */
    fun search(query: String, items: List<SettingsSearchItem>): List<SettingsSearchItem> {
        if (items.isEmpty()) return emptyList()
        val rawTokens = normalize(query)
            .split(WHITESPACE_REGEX)
            .filter { it.isNotEmpty() }
        if (rawTokens.isEmpty()) return emptyList()

        val collapsedQuery = rawTokens.joinToString(" ")
        val tokens = rawTokens.distinct()

        val matches = ArrayList<RankedMatch>()
        for (index in items.indices) {
            val item = items[index]
            val titleNorm = normalize(item.title)
            val subtitleNorm = normalize(item.subtitle)
            val keywordsNorm = normalize(item.keywords)

            val allTokensMatch = tokens.all { token ->
                titleNorm.contains(token) ||
                    subtitleNorm.contains(token) ||
                    keywordsNorm.contains(token)
            }
            if (!allTokensMatch) continue

            matches.add(
                rankMatch(
                    item = item,
                    titleNorm = titleNorm,
                    subtitleNorm = subtitleNorm,
                    keywordsNorm = keywordsNorm,
                    collapsedQuery = collapsedQuery,
                    tokens = tokens,
                    originalIndex = index
                )
            )
        }

        matches.sortWith(MATCH_COMPARATOR)
        return matches.map { it.item }
    }

    private fun rankMatch(
        item: SettingsSearchItem,
        titleNorm: String,
        subtitleNorm: String,
        keywordsNorm: String,
        collapsedQuery: String,
        tokens: List<String>,
        originalIndex: Int
    ): RankedMatch {
        val tier: Int
        val nonWordPrefix: Int
        val firstMatchIndex: Int

        when {
            titleNorm == collapsedQuery -> {
                tier = 0
                nonWordPrefix = 0
                firstMatchIndex = 0
            }

            titleNorm.startsWith(collapsedQuery) -> {
                tier = 1
                nonWordPrefix = 0
                firstMatchIndex = 0
            }

            titleNorm.contains(collapsedQuery) -> {
                tier = 2
                val boundaryIndex = findWordBoundaryIndex(titleNorm, collapsedQuery)
                if (boundaryIndex >= 0) {
                    nonWordPrefix = 0
                    firstMatchIndex = boundaryIndex
                } else {
                    nonWordPrefix = 1
                    firstMatchIndex = titleNorm.indexOf(collapsedQuery)
                }
            }

            tokens.all { titleNorm.contains(it) } -> {
                tier = 3
                val (boundaryFlag, matchIdx) = bestTokenPosition(titleNorm, tokens)
                nonWordPrefix = boundaryFlag
                firstMatchIndex = matchIdx
            }

            tokens.any { titleNorm.contains(it) } -> {
                tier = 4
                val (boundaryFlag, matchIdx) = bestTokenPosition(titleNorm, tokens)
                nonWordPrefix = boundaryFlag
                firstMatchIndex = matchIdx
            }

            subtitleNorm.contains(collapsedQuery) || tokens.all { subtitleNorm.contains(it) } -> {
                tier = 5
                val phraseBoundary = findWordBoundaryIndex(subtitleNorm, collapsedQuery)
                if (phraseBoundary >= 0) {
                    nonWordPrefix = 0
                    firstMatchIndex = phraseBoundary
                } else {
                    val (boundaryFlag, matchIdx) = bestTokenPosition(subtitleNorm, tokens)
                    nonWordPrefix = boundaryFlag
                    firstMatchIndex = matchIdx
                }
            }

            else -> {
                tier = 6
                val primaryField = if (tokens.any { subtitleNorm.contains(it) }) {
                    subtitleNorm
                } else {
                    keywordsNorm
                }
                val (boundaryFlag, matchIdx) = bestTokenPosition(primaryField, tokens)
                nonWordPrefix = boundaryFlag
                firstMatchIndex = matchIdx
            }
        }

        return RankedMatch(
            item = item,
            tier = tier,
            nonWordPrefix = nonWordPrefix,
            firstMatchIndex = firstMatchIndex,
            titleLength = titleNorm.length,
            originalIndex = originalIndex
        )
    }

    private fun bestTokenPosition(text: String, tokens: List<String>): Pair<Int, Int> {
        var bestBoundaryIndex = Int.MAX_VALUE
        var bestAnyIndex = Int.MAX_VALUE

        for (token in tokens) {
            val boundaryIdx = findWordBoundaryIndex(text, token)
            if (boundaryIdx in 0 until bestBoundaryIndex) {
                bestBoundaryIndex = boundaryIdx
            }
            val anyIdx = text.indexOf(token)
            if (anyIdx in 0 until bestAnyIndex) {
                bestAnyIndex = anyIdx
            }
        }

        return if (bestBoundaryIndex != Int.MAX_VALUE) {
            0 to bestBoundaryIndex
        } else {
            1 to if (bestAnyIndex != Int.MAX_VALUE) bestAnyIndex else Int.MAX_VALUE
        }
    }

    private fun findWordBoundaryIndex(text: String, needle: String): Int {
        var searchFrom = 0
        while (searchFrom <= text.length - needle.length) {
            val idx = text.indexOf(needle, searchFrom)
            if (idx < 0) return -1
            if (idx == 0 || !text[idx - 1].isLetterOrDigit()) {
                return idx
            }
            searchFrom = idx + 1
        }
        return -1
    }

    private fun normalize(raw: String): String = raw.trim().lowercase(Locale.ROOT)
}

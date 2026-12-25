/**
 * File: FavoriteChannelsPolicy.kt
 *
 * Description: Pure Kotlin policy helpers for favorite (pinned) channels ordering and toggling.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.following

import java.util.Locale

object FavoriteChannelsPolicy {

    /**
     * Normalizes a channel slug for case-insensitive matching by trimming whitespace
     * and lowercasing with [Locale.ROOT]. Returns an empty string for null or blank input.
     */
    fun normalizeSlug(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim().lowercase(Locale.ROOT)
    }

    /**
     * Normalizes a set of channel slugs into an order-preserving [Set] (backed by [LinkedHashSet]),
     * dropping null/blank entries and deduplicating after normalization.
     */
    fun normalizeSet(raw: Set<String>?): Set<String> {
        if (raw.isNullOrEmpty()) return emptySet()
        val result = LinkedHashSet<String>(raw.size)
        for (entry in raw) {
            val normalized = normalizeSlug(entry)
            if (normalized.isNotEmpty()) {
                result.add(normalized)
            }
        }
        return if (result.isEmpty()) emptySet() else result
    }

    /**
     * Toggles [slug] inside [current] after normalizing both. Returns a new order-preserving [Set]
     * without mutating [current]. Null or blank slugs leave the normalized set unchanged.
     */
    fun toggleFavorite(current: Set<String>, slug: String?): Set<String> {
        val updated = LinkedHashSet(normalizeSet(current))
        val normalizedSlug = normalizeSlug(slug)
        if (normalizedSlug.isEmpty()) {
            return if (updated.isEmpty()) emptySet() else updated
        }
        if (!updated.remove(normalizedSlug)) {
            updated.add(normalizedSlug)
        }
        return if (updated.isEmpty()) emptySet() else updated
    }

    /**
     * Returns true if [slug] matches any normalized entry in [current].
     * Uses an O(1) lookup fast path when [current] is already normalized.
     */
    fun isFavorite(current: Set<String>, slug: String?): Boolean {
        if (current.isEmpty()) return false
        val normalizedSlug = normalizeSlug(slug)
        if (normalizedSlug.isEmpty()) return false
        return normalizedSlug in current || current.any { normalizeSlug(it) == normalizedSlug }
    }

    /**
     * Splits [items] into `(favoriteItems, otherItems)` using [slugSelector],
     * preserving the relative order of items within each partition.
     */
    fun <T> partitionAndSort(
        items: List<T>,
        favorites: Set<String>,
        slugSelector: (T) -> String?
    ): Pair<List<T>, List<T>> {
        if (items.isEmpty()) return emptyList<T>() to emptyList()
        val normalizedFavorites = normalizeSet(favorites)
        if (normalizedFavorites.isEmpty()) return emptyList<T>() to items.toList()

        val favoriteItems = ArrayList<T>()
        val otherItems = ArrayList<T>()
        for (item in items) {
            val slug = normalizeSlug(slugSelector(item))
            if (slug.isNotEmpty() && slug in normalizedFavorites) {
                favoriteItems.add(item)
            } else {
                otherItems.add(item)
            }
        }
        return favoriteItems to otherItems
    }

    /**
     * Returns a new list with favorite items first and non-favorite items following,
     * preserving relative order within both groups.
     */
    fun <T> prioritizeFavorites(
        items: List<T>,
        favorites: Set<String>,
        slugSelector: (T) -> String?
    ): List<T> {
        if (items.isEmpty()) return emptyList()
        val (favoriteItems, otherItems) = partitionAndSort(items, favorites, slugSelector)
        if (favoriteItems.isEmpty()) return otherItems
        if (otherItems.isEmpty()) return favoriteItems
        return ArrayList<T>(favoriteItems.size + otherItems.size).apply {
            addAll(favoriteItems)
            addAll(otherItems)
        }
    }
}

/**
 * File: FavoriteChannelsPolicyTest.kt
 *
 * Description: Unit tests for [FavoriteChannelsPolicy].
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.following

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteChannelsPolicyTest {

    private data class FakeChannel(val slug: String?, val label: String)

    @Test
    fun normalizeSlug_trimsLowercasesAndHandlesNullOrBlank() {
        assertEquals("", FavoriteChannelsPolicy.normalizeSlug(null))
        assertEquals("", FavoriteChannelsPolicy.normalizeSlug(""))
        assertEquals("", FavoriteChannelsPolicy.normalizeSlug("   \t\n "))
        assertEquals("xqc", FavoriteChannelsPolicy.normalizeSlug("  XQC  "))
        assertEquals("trainwreckstv", FavoriteChannelsPolicy.normalizeSlug("TrainwrecksTV"))
        assertEquals("channel_1", FavoriteChannelsPolicy.normalizeSlug("\tChannel_1\r\n"))
    }

    @Test
    fun normalizeSet_preservesOrderDropsBlanksAndDeduplicates() {
        assertEquals(emptySet<String>(), FavoriteChannelsPolicy.normalizeSet(null))
        assertEquals(emptySet<String>(), FavoriteChannelsPolicy.normalizeSet(emptySet()))
        assertEquals(emptySet<String>(), FavoriteChannelsPolicy.normalizeSet(setOf("", "   ", "\n")))

        val input = linkedSetOf("  Beta ", "", "ALPHA", "beta", "   ", "Gamma", "alpha ")
        val normalized = FavoriteChannelsPolicy.normalizeSet(input)
        assertEquals(listOf("beta", "alpha", "gamma"), normalized.toList())
    }

    @Test
    fun normalizeSet_usesLocaleRootLowercasing() {
        val normalized = FavoriteChannelsPolicy.normalizeSet(setOf("ISTANBUL", "  I_Slug "))
        assertEquals(listOf("istanbul", "i_slug"), normalized.toList())
    }

    @Test
    fun toggleFavorite_addsAndRemovesCaseInsensitivelyWithoutMutatingInput() {
        val initial = linkedSetOf("Alpha", "  Beta  ")
        val added = FavoriteChannelsPolicy.toggleFavorite(initial, "GAMMA")
        assertEquals(listOf("alpha", "beta", "gamma"), added.toList())
        // Input must remain untouched
        assertEquals(listOf("Alpha", "  Beta  "), initial.toList())

        val removed = FavoriteChannelsPolicy.toggleFavorite(added, "  beta ")
        assertEquals(listOf("alpha", "gamma"), removed.toList())

        val emptied = FavoriteChannelsPolicy.toggleFavorite(setOf("ALPHA"), "alpha")
        assertEquals(emptySet<String>(), emptied)
    }

    @Test
    fun toggleFavorite_ignoresBlankOrNullSlugWhileNormalizingCurrent() {
        val current = linkedSetOf("  First ", "", "SECOND")
        assertEquals(
            listOf("first", "second"),
            FavoriteChannelsPolicy.toggleFavorite(current, null).toList()
        )
        assertEquals(
            listOf("first", "second"),
            FavoriteChannelsPolicy.toggleFavorite(current, "   ").toList()
        )
        assertEquals(
            emptySet<String>(),
            FavoriteChannelsPolicy.toggleFavorite(emptySet(), "")
        )
    }

    @Test
    fun isFavorite_matchesNormalizedAndUnnormalizedSets() {
        val normalized = setOf("alpha", "beta")
        assertTrue(FavoriteChannelsPolicy.isFavorite(normalized, "alpha"))
        assertTrue(FavoriteChannelsPolicy.isFavorite(normalized, "  ALPHA "))
        assertFalse(FavoriteChannelsPolicy.isFavorite(normalized, "gamma"))
        assertFalse(FavoriteChannelsPolicy.isFavorite(normalized, ""))
        assertFalse(FavoriteChannelsPolicy.isFavorite(normalized, null))

        val unnormalized = setOf("  TrainWrecksTV  ")
        assertTrue(FavoriteChannelsPolicy.isFavorite(unnormalized, "trainwreckstv"))
        assertTrue(FavoriteChannelsPolicy.isFavorite(unnormalized, "TRAINWRECKSTV"))
        assertFalse(FavoriteChannelsPolicy.isFavorite(emptySet(), "alpha"))
    }

    @Test
    fun partitionAndSort_splitsPreservingRelativeOrder() {
        val channels = listOf(
            FakeChannel("charlie", "C"),
            FakeChannel("  Alpha ", "A1"),
            FakeChannel(null, "NullSlug"),
            FakeChannel("delta", "D"),
            FakeChannel("BETA", "B"),
            FakeChannel("   ", "BlankSlug"),
            FakeChannel("alpha", "A2")
        )
        val favorites = setOf("BETA", " alpha ", "")

        val (favs, others) = FavoriteChannelsPolicy.partitionAndSort(channels, favorites) { it.slug }

        assertEquals(listOf("A1", "B", "A2"), favs.map { it.label })
        assertEquals(listOf("C", "NullSlug", "D", "BlankSlug"), others.map { it.label })
    }

    @Test
    fun partitionAndSort_handlesEmptyInputsAndNoMatches() {
        val emptyResult = FavoriteChannelsPolicy.partitionAndSort(emptyList<FakeChannel>(), setOf("a")) { it.slug }
        assertEquals(emptyList<FakeChannel>(), emptyResult.first)
        assertEquals(emptyList<FakeChannel>(), emptyResult.second)

        val channels = listOf(FakeChannel("a", "A"), FakeChannel("b", "B"))
        val noFavs = FavoriteChannelsPolicy.partitionAndSort(channels, emptySet()) { it.slug }
        assertEquals(emptyList<FakeChannel>(), noFavs.first)
        assertEquals(listOf("A", "B"), noFavs.second.map { it.label })

        val blankFavs = FavoriteChannelsPolicy.partitionAndSort(channels, setOf("   ")) { it.slug }
        assertEquals(emptyList<FakeChannel>(), blankFavs.first)
        assertEquals(listOf("A", "B"), blankFavs.second.map { it.label })

        val noMatches = FavoriteChannelsPolicy.partitionAndSort(channels, setOf("z")) { it.slug }
        assertEquals(emptyList<FakeChannel>(), noMatches.first)
        assertEquals(listOf("A", "B"), noMatches.second.map { it.label })
    }

    @Test
    fun prioritizeFavorites_placesFavoritesFirstPreservingRelativeOrder() {
        val channels = listOf(
            FakeChannel("c", "C"),
            FakeChannel("b", "B"),
            FakeChannel("a", "A"),
            FakeChannel("d", "D")
        )
        val prioritized = FavoriteChannelsPolicy.prioritizeFavorites(channels, setOf("D", " B ")) { it.slug }
        assertEquals(listOf("B", "D", "C", "A"), prioritized.map { it.label })
    }

    @Test
    fun prioritizeFavorites_handlesEmptyAllOrNoneFavorites() {
        assertEquals(
            emptyList<FakeChannel>(),
            FavoriteChannelsPolicy.prioritizeFavorites(emptyList<FakeChannel>(), setOf("a")) { it.slug }
        )

        val channels = listOf(FakeChannel("a", "A"), FakeChannel("b", "B"))
        assertEquals(
            listOf("A", "B"),
            FavoriteChannelsPolicy.prioritizeFavorites(channels, emptySet()) { it.slug }.map { it.label }
        )
        assertEquals(
            listOf("A", "B"),
            FavoriteChannelsPolicy.prioritizeFavorites(channels, setOf("a", "b")) { it.slug }.map { it.label }
        )
        assertEquals(
            listOf("A", "B"),
            FavoriteChannelsPolicy.prioritizeFavorites(channels, setOf("x")) { it.slug }.map { it.label }
        )
    }
}

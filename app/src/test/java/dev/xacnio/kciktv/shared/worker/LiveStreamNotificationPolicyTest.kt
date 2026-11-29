package dev.xacnio.kciktv.shared.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStreamNotificationPolicyTest {

    private fun snap(
        slug: String,
        username: String = slug,
        title: String = "Live now",
        categoryName: String? = "Just Chatting",
        livestreamId: Long? = 1001L
    ) = LiveChannelSnapshot(
        slug = slug,
        username = username,
        title = title,
        categoryName = categoryName,
        livestreamId = livestreamId
    )

    @Test
    fun sessionKey_normalizesSlugToLowercaseAndHandlesNullId() {
        assertEquals("xqc:12345", LiveStreamNotificationPolicy.sessionKey("xQc", 12345L))
        assertEquals("xqc:live", LiveStreamNotificationPolicy.sessionKey("  XQC  ", null))
    }

    @Test
    fun seedKeys_preventsInitialSpamForAlreadyLiveChannels() {
        val currentlyLive = listOf(
            snap(slug = "StreamerA", livestreamId = 101L),
            snap(slug = "StreamerB", livestreamId = null)
        )

        val seeded = LiveStreamNotificationPolicy.seedKeys(currentlyLive)
        assertEquals(setOf("streamera:101", "streamerb:live"), seeded)

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = currentlyLive,
            previouslyNotifiedKeys = seeded,
            mutedSlugs = emptySet()
        )

        assertTrue(diff.toNotify.isEmpty())
        assertEquals(setOf("streamera:101", "streamerb:live"), diff.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_triggersOnceForNewlyLiveChannel() {
        val live = listOf(snap(slug = "trainwreckstv", username = "Trainwreckstv", livestreamId = 555L))

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )

        assertEquals(1, first.toNotify.size)
        assertEquals("trainwreckstv", first.toNotify.first().slug)
        assertEquals(setOf("trainwreckstv:555"), first.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_deduplicatesChannelStayingLive() {
        val live = listOf(snap(slug = "xqc", livestreamId = 9001L))

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(1, first.toNotify.size)

        val second = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = first.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(second.toNotify.isEmpty())
        assertEquals(setOf("xqc:9001"), second.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_prunesOfflineChannelAndRetriggersWhenReturningLive() {
        val channel = snap(slug = "adinross", livestreamId = 700L)

        // Cycle 1: goes live -> notifies once
        val cycle1 = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(channel),
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("adinross"), cycle1.toNotify.map { it.slug })
        assertEquals(setOf("adinross:700"), cycle1.nextNotifiedKeys)

        // Cycle 2: goes offline -> pruned from nextNotifiedKeys
        val cycle2 = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = emptyList(),
            previouslyNotifiedKeys = cycle1.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(cycle2.toNotify.isEmpty())
        assertTrue(cycle2.nextNotifiedKeys.isEmpty())

        // Cycle 3: returns live -> notifies again
        val cycle3 = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(channel),
            previouslyNotifiedKeys = cycle2.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("adinross"), cycle3.toNotify.map { it.slug })
        assertEquals(setOf("adinross:700"), cycle3.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_retriggersOnNewLivestreamIdWithoutObservedOfflineCycle() {
        val session1 = snap(slug = "westcol", livestreamId = 100L)
        val session2 = snap(slug = "westcol", livestreamId = 200L)

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(session1),
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(setOf("westcol:100"), first.nextNotifiedKeys)

        val second = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(session2),
            previouslyNotifiedKeys = first.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertEquals(listOf(session2), second.toNotify)
        assertEquals(setOf("westcol:200"), second.nextNotifiedKeys)
    }

    @Test
    fun diffNewlyLive_filtersMutedSlugsCaseInsensitively() {
        val live = listOf(
            snap(slug = "MutedCreator", livestreamId = 1L),
            snap(slug = "AllowedCreator", livestreamId = 2L),
            snap(slug = "other_muted", livestreamId = 3L)
        )

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = setOf("mutedcreator", "  OTHER_MUTED ")
        )

        assertEquals(listOf("AllowedCreator"), diff.toNotify.map { it.slug })
        // All live channels remain tracked so unmuting mid-stream does not retroactively spam
        assertEquals(
            setOf("mutedcreator:1", "allowedcreator:2", "other_muted:3"),
            diff.nextNotifiedKeys
        )
    }

    @Test
    fun diffNewlyLive_handlesNullLivestreamIdDeduplicationAndOfflineReset() {
        val liveNoId = snap(slug = "fallback_streamer", livestreamId = null)

        val first = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("fallback_streamer"), first.toNotify.map { it.slug })
        assertEquals(setOf("fallback_streamer:live"), first.nextNotifiedKeys)

        // Staying live with null id deduplicates via "<slug>:live"
        val stayingLive = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = first.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(stayingLive.toNotify.isEmpty())

        // Fallback poll returning null id while previous poll had numeric id also deduplicates
        val fallbackAfterNumeric = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = setOf("fallback_streamer:999"),
            mutedSlugs = emptySet()
        )
        assertTrue(fallbackAfterNumeric.toNotify.isEmpty())

        // Going offline clears state so next live session notifies again
        val offline = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = emptyList(),
            previouslyNotifiedKeys = stayingLive.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertTrue(offline.nextNotifiedKeys.isEmpty())

        val backLive = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = listOf(liveNoId),
            previouslyNotifiedKeys = offline.nextNotifiedKeys,
            mutedSlugs = emptySet()
        )
        assertEquals(listOf("fallback_streamer"), backLive.toNotify.map { it.slug })
    }

    @Test
    fun diffNewlyLive_ignoresBlankSlugsAndDeduplicatesBatchEntries() {
        val live = listOf(
            snap(slug = "   ", livestreamId = 1L),
            snap(slug = "dupChannel", livestreamId = 42L),
            snap(slug = "DUPCHANNEL", livestreamId = 42L)
        )

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = live,
            previouslyNotifiedKeys = emptySet(),
            mutedSlugs = emptySet()
        )

        assertEquals(1, diff.toNotify.size)
        assertEquals("dupChannel", diff.toNotify.first().slug)
        assertEquals(setOf("dupchannel:42"), diff.nextNotifiedKeys)
    }
}

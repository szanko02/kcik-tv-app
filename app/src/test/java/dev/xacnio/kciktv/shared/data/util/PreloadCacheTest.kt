package dev.xacnio.kciktv.shared.data.util

import dev.xacnio.kciktv.shared.data.model.ChannelItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PreloadCacheTest {

    private fun channel(slug: String) = ChannelItem(
        id = slug,
        slug = slug,
        username = slug,
        title = "Title",
        viewerCount = 10,
        thumbnailUrl = null,
        profilePicUrl = null,
        playbackUrl = null,
        categoryName = "Just Chatting",
        categorySlug = "just-chatting",
        language = "en",
        isLive = true
    )

    @Before
    @After
    fun resetCache() {
        PreloadCache.clear()
        PreloadCache.clearFollowing()
    }

    @Test
    fun accountOwnerKey_prefersUserIdThenNormalizedUsernameThenHashedToken() {
        assertEquals("id:42", PreloadCache.accountOwnerKey(42L, "Alice", "secret-token"))
        assertEquals("user:alice", PreloadCache.accountOwnerKey(0L, "  Alice ", "secret-token"))

        val rawToken = "super-secret-bearer-token-123"
        val tokenKey = PreloadCache.accountOwnerKey(0L, "  ", rawToken)
        assertNotEquals(null, tokenKey)
        assertFalse(tokenKey!!.contains(rawToken))
        assertEquals(tokenKey, PreloadCache.accountOwnerKey(0L, null, rawToken))
        assertNotEquals(tokenKey, PreloadCache.accountOwnerKey(0L, null, "other-token"))
        assertNull(PreloadCache.accountOwnerKey(0L, "", ""))
    }

    @Test
    fun followingStreams_onlyReturnedToMatchingOwner() {
        val streamsA = listOf(channel("streamer_a"))
        PreloadCache.setFollowingStreams(streamsA, "cursor-a", "id:1")

        assertEquals(streamsA, PreloadCache.getFollowingStreamsForOwner("id:1"))
        assertNull(PreloadCache.getFollowingStreamsForOwner("id:2"))
        assertNull(PreloadCache.getFollowingStreamsForOwner(null))
        assertNull(PreloadCache.getFollowingStreamsForOwner(""))
    }

    @Test
    fun followingStreamsForTab_rejectsOtherOwnerAndDirectUnownedWrites() {
        val streamsA = listOf(channel("streamer_a"))
        PreloadCache.setFollowingStreamsForTab(streamsA, "id:1")

        assertEquals(streamsA, PreloadCache.getFollowingStreamsForTabForOwner("id:1"))
        assertNull(PreloadCache.getFollowingStreamsForTabForOwner("id:2"))

        // Legacy direct assignment without owner metadata must not impersonate the prior owner
        val unowned = listOf(channel("streamer_x"))
        PreloadCache.followingStreamsForTab = unowned
        assertNull(PreloadCache.getFollowingStreamsForTabForOwner("id:1"))
        assertNull(PreloadCache.getFollowingStreamsForTabForOwner("id:2"))
        assertNull(PreloadCache.followingStreamsForTabOwner)
    }

    @Test
    fun clearFollowing_wipesBothCachesCursorAndOwners() {
        PreloadCache.setFollowingStreams(listOf(channel("a")), "c1", "id:1")
        PreloadCache.setFollowingStreamsForTab(listOf(channel("b")), "id:1")

        PreloadCache.clearFollowing()

        assertNull(PreloadCache.followingStreams)
        assertNull(PreloadCache.followingStreamsNextCursor)
        assertNull(PreloadCache.followingStreamsOwner)
        assertNull(PreloadCache.followingStreamsForTab)
        assertNull(PreloadCache.followingStreamsForTabOwner)
    }

    @Test
    fun clear_preservesOwnerScopedTabCacheWhileClearingHandoffCache() {
        val handoff = listOf(channel("handoff"))
        val tab = listOf(channel("tab"))
        PreloadCache.setFollowingStreams(handoff, "c1", "id:1")
        PreloadCache.setFollowingStreamsForTab(tab, "id:1")

        PreloadCache.clear()

        assertNull(PreloadCache.followingStreams)
        assertNull(PreloadCache.followingStreamsOwner)
        assertEquals(tab, PreloadCache.getFollowingStreamsForTabForOwner("id:1"))
        assertNull(PreloadCache.getFollowingStreamsForTabForOwner("id:2"))
    }

    @Test
    fun homeOwnerScopedWriteAndFollowingRead_roundTripsWithoutOwnerLoss() {
        val homeChannels = listOf(channel("streamer_a"))
        val ownerA = PreloadCache.accountOwnerKey(11L, "alice", "token-a")!!
        val ownerB = PreloadCache.accountOwnerKey(22L, "bob", "token-b")!!

        PreloadCache.setFollowingStreamsForTab(homeChannels, ownerA)
        PreloadCache.clear()

        assertEquals(ownerA, PreloadCache.followingStreamsForTabOwner)
        assertEquals(homeChannels, PreloadCache.getFollowingStreamsForTabForOwner(ownerA))
        assertNull(PreloadCache.getFollowingStreamsForTabForOwner(ownerB))
        assertNull(PreloadCache.getFollowingStreamsForTabForOwner(null))
    }
}

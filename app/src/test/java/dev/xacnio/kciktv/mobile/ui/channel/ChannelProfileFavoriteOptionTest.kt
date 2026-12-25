package dev.xacnio.kciktv.mobile.ui.channel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelProfileFavoriteOptionTest {

    @Test
    fun guest_cannotFavoriteNewChannel_butCanRemoveLegacyFavorite() {
        assertFalse(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "streamer",
                isLoggedIn = false,
                isFollowing = false,
                isFavorite = false
            )
        )
        assertTrue(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "streamer",
                isLoggedIn = false,
                isFollowing = false,
                isFavorite = true
            )
        )
    }

    @Test
    fun loggedInNonFollowed_cannotFavoriteNewChannel_butCanRemoveLegacyFavorite() {
        assertFalse(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "streamer",
                isLoggedIn = true,
                isFollowing = false,
                isFavorite = false
            )
        )
        assertTrue(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "streamer",
                isLoggedIn = true,
                isFollowing = false,
                isFavorite = true
            )
        )
    }

    @Test
    fun loggedInFollowed_canAddAndRemoveFavorite() {
        assertTrue(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "streamer",
                isLoggedIn = true,
                isFollowing = true,
                isFavorite = false
            )
        )
        assertTrue(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "streamer",
                isLoggedIn = true,
                isFollowing = true,
                isFavorite = true
            )
        )
    }

    @Test
    fun selfOrBlankSlug_neverShowsFavoriteOption() {
        assertFalse(
            canShowChannelFavoriteOption(
                isSelf = true,
                slug = "me",
                isLoggedIn = true,
                isFollowing = true,
                isFavorite = true
            )
        )
        assertFalse(
            canShowChannelFavoriteOption(
                isSelf = false,
                slug = "   ",
                isLoggedIn = true,
                isFollowing = true,
                isFavorite = true
            )
        )
    }
}

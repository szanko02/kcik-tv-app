package dev.xacnio.kciktv.mobile.ui.following

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowingEmptyStatePolicyTest {

    @Test
    fun guestState_showsLoginRequiredTextAndLoginButton() {
        val ui = resolveFollowingEmptyStateUi(
            isLoggedIn = false,
            showEmptyContainer = true
        )
        assertTrue(ui.showEmptyContainer)
        assertEquals(FollowingEmptyStateMode.LOGIN_REQUIRED, ui.mode)
        assertTrue(ui.showLoginButton)
    }

    @Test
    fun guestToLoggedInWithZeroFollows_switchesToNoFollowedChannelsAndHidesLoginButton() {
        val guestUi = resolveFollowingEmptyStateUi(
            isLoggedIn = false,
            showEmptyContainer = true
        )
        assertEquals(FollowingEmptyStateMode.LOGIN_REQUIRED, guestUi.mode)
        assertTrue(guestUi.showLoginButton)

        // Account logs in without switching away from Following tab, account has 0 followed channels
        val loggedInEmptyUi = resolveFollowingEmptyStateUi(
            isLoggedIn = true,
            showEmptyContainer = true
        )
        assertTrue(loggedInEmptyUi.showEmptyContainer)
        assertEquals(FollowingEmptyStateMode.NO_FOLLOWED_CHANNELS, loggedInEmptyUi.mode)
        assertFalse(loggedInEmptyUi.showLoginButton)
    }

    @Test
    fun loggedInToGuest_switchesBackToLoginRequiredAndShowsLoginButton() {
        val loggedInWithChannelsUi = resolveFollowingEmptyStateUi(
            isLoggedIn = true,
            showEmptyContainer = false
        )
        assertFalse(loggedInWithChannelsUi.showEmptyContainer)
        assertEquals(FollowingEmptyStateMode.NO_FOLLOWED_CHANNELS, loggedInWithChannelsUi.mode)
        assertFalse(loggedInWithChannelsUi.showLoginButton)

        // Last account logs out without switching away from Following tab
        val guestAfterLogoutUi = resolveFollowingEmptyStateUi(
            isLoggedIn = false,
            showEmptyContainer = true
        )
        assertTrue(guestAfterLogoutUi.showEmptyContainer)
        assertEquals(FollowingEmptyStateMode.LOGIN_REQUIRED, guestAfterLogoutUi.mode)
        assertTrue(guestAfterLogoutUi.showLoginButton)
    }
}

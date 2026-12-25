package dev.xacnio.kciktv.mobile.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeScreenAccountGuardTest {

    @Test
    fun matchingOwnerGenerationAndToken_appliesForOwner() {
        val action = evaluateHomeFollowingApplyAction(
            requestGeneration = 3L,
            activeGeneration = 3L,
            requestLoggedIn = true,
            requestOwnerKey = "id:11",
            requestToken = "token-a",
            currentLoggedIn = true,
            currentOwnerKey = "id:11",
            currentToken = "token-a"
        )
        assertEquals(HomeFollowingApplyAction.APPLY_FOR_OWNER, action)
    }

    @Test
    fun staleResponseFromAccountA_afterSwitchingToAccountB_isIgnored() {
        // Case 1: generation was bumped on account switch
        assertEquals(
            HomeFollowingApplyAction.IGNORE_STALE,
            evaluateHomeFollowingApplyAction(
                requestGeneration = 1L,
                activeGeneration = 2L,
                requestLoggedIn = true,
                requestOwnerKey = "id:11",
                requestToken = "token-a",
                currentLoggedIn = true,
                currentOwnerKey = "id:22",
                currentToken = "token-b"
            )
        )

        // Case 2: even if generation matched, owner/token mismatch rejects stale A response
        assertEquals(
            HomeFollowingApplyAction.IGNORE_STALE,
            evaluateHomeFollowingApplyAction(
                requestGeneration = 1L,
                activeGeneration = 1L,
                requestLoggedIn = true,
                requestOwnerKey = "id:11",
                requestToken = "token-a",
                currentLoggedIn = true,
                currentOwnerKey = "id:22",
                currentToken = "token-b"
            )
        )

        // Case 3: token rotated for same owner
        assertEquals(
            HomeFollowingApplyAction.IGNORE_STALE,
            evaluateHomeFollowingApplyAction(
                requestGeneration = 1L,
                activeGeneration = 1L,
                requestLoggedIn = true,
                requestOwnerKey = "id:11",
                requestToken = "token-old",
                currentLoggedIn = true,
                currentOwnerKey = "id:11",
                currentToken = "token-new"
            )
        )
    }

    @Test
    fun guestLogout_clearsAndHidesHomeFollowingRows() {
        // Fresh guest load after logout
        assertEquals(
            HomeFollowingApplyAction.CLEAR_AND_HIDE_FOR_GUEST,
            evaluateHomeFollowingApplyAction(
                requestGeneration = 2L,
                activeGeneration = 2L,
                requestLoggedIn = false,
                requestOwnerKey = null,
                requestToken = null,
                currentLoggedIn = false,
                currentOwnerKey = null,
                currentToken = null
            )
        )

        // In-flight logged-in load completing when user already logged out without gen bump
        assertEquals(
            HomeFollowingApplyAction.CLEAR_AND_HIDE_FOR_GUEST,
            evaluateHomeFollowingApplyAction(
                requestGeneration = 2L,
                activeGeneration = 2L,
                requestLoggedIn = true,
                requestOwnerKey = "id:11",
                requestToken = "token-a",
                currentLoggedIn = false,
                currentOwnerKey = null,
                currentToken = null
            )
        )

        // Stale logged-in load after clearForAccountChange bumped generation -> ignored
        assertEquals(
            HomeFollowingApplyAction.IGNORE_STALE,
            evaluateHomeFollowingApplyAction(
                requestGeneration = 1L,
                activeGeneration = 2L,
                requestLoggedIn = true,
                requestOwnerKey = "id:11",
                requestToken = "token-a",
                currentLoggedIn = false,
                currentOwnerKey = null,
                currentToken = null
            )
        )
    }
}

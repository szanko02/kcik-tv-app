package dev.xacnio.kciktv.shared.ui.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TvViewerSessionPolicyTest {

    @Test
    fun resolveSessionAction_connectsWhenStartedLiveAndValidIdsPresent() {
        val action = TvViewerSessionPolicy.resolveSessionAction(
            isActivityStarted = true,
            isPipMode = false,
            isBackgroundAudioEnabled = false,
            isVodPlaybackActive = false,
            isMatureWarningVisible = false,
            isChannelLive = true,
            channelId = 12345L,
            livestreamId = 98765L,
            authToken = "  tok_abc  "
        )

        assertEquals(
            TvViewerSessionPolicy.SessionAction.Connect(
                channelId = 12345L,
                livestreamId = 98765L,
                authToken = "tok_abc"
            ),
            action
        )
    }

    @Test
    fun resolveSessionAction_connectsViaPipOrBackgroundAudioEvenWhenActivityStopped() {
        val pipAction = TvViewerSessionPolicy.resolveSessionAction(
            isActivityStarted = false,
            isPipMode = true,
            isBackgroundAudioEnabled = false,
            isVodPlaybackActive = false,
            isMatureWarningVisible = false,
            isChannelLive = true,
            channelId = 10L,
            livestreamId = 20L,
            authToken = null
        )
        assertEquals(
            TvViewerSessionPolicy.SessionAction.Connect(10L, 20L, null),
            pipAction
        )

        val bgAudioAction = TvViewerSessionPolicy.resolveSessionAction(
            isActivityStarted = false,
            isPipMode = false,
            isBackgroundAudioEnabled = true,
            isVodPlaybackActive = false,
            isMatureWarningVisible = false,
            isChannelLive = true,
            channelId = 10L,
            livestreamId = 20L,
            authToken = "   "
        )
        assertEquals(
            TvViewerSessionPolicy.SessionAction.Connect(10L, 20L, null),
            bgAudioAction
        )
    }

    @Test
    fun resolveSessionAction_disconnectsWhenStoppedWithoutPipOrBgAudio() {
        val action = TvViewerSessionPolicy.resolveSessionAction(
            isActivityStarted = false,
            isPipMode = false,
            isBackgroundAudioEnabled = false,
            isVodPlaybackActive = false,
            isMatureWarningVisible = false,
            isChannelLive = true,
            channelId = 10L,
            livestreamId = 20L,
            authToken = "tok"
        )
        assertEquals(TvViewerSessionPolicy.SessionAction.Disconnect, action)
    }

    @Test
    fun resolveSessionAction_disconnectsForVodMatureOfflineOrInvalidIds() {
        assertEquals(
            TvViewerSessionPolicy.SessionAction.Disconnect,
            TvViewerSessionPolicy.resolveSessionAction(
                isActivityStarted = true,
                isPipMode = false,
                isBackgroundAudioEnabled = false,
                isVodPlaybackActive = true,
                isMatureWarningVisible = false,
                isChannelLive = true,
                channelId = 10L,
                livestreamId = 20L,
                authToken = "tok"
            )
        )

        assertEquals(
            TvViewerSessionPolicy.SessionAction.Disconnect,
            TvViewerSessionPolicy.resolveSessionAction(
                isActivityStarted = true,
                isPipMode = false,
                isBackgroundAudioEnabled = false,
                isVodPlaybackActive = false,
                isMatureWarningVisible = true,
                isChannelLive = true,
                channelId = 10L,
                livestreamId = 20L,
                authToken = "tok"
            )
        )

        assertEquals(
            TvViewerSessionPolicy.SessionAction.Disconnect,
            TvViewerSessionPolicy.resolveSessionAction(
                isActivityStarted = true,
                isPipMode = false,
                isBackgroundAudioEnabled = false,
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isChannelLive = false,
                channelId = 10L,
                livestreamId = 20L,
                authToken = "tok"
            )
        )

        assertEquals(
            TvViewerSessionPolicy.SessionAction.Disconnect,
            TvViewerSessionPolicy.resolveSessionAction(
                isActivityStarted = true,
                isPipMode = false,
                isBackgroundAudioEnabled = false,
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isChannelLive = true,
                channelId = null,
                livestreamId = 20L,
                authToken = "tok"
            )
        )

        assertEquals(
            TvViewerSessionPolicy.SessionAction.Disconnect,
            TvViewerSessionPolicy.resolveSessionAction(
                isActivityStarted = true,
                isPipMode = false,
                isBackgroundAudioEnabled = false,
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isChannelLive = true,
                channelId = 0L,
                livestreamId = 20L,
                authToken = "tok"
            )
        )

        assertEquals(
            TvViewerSessionPolicy.SessionAction.Disconnect,
            TvViewerSessionPolicy.resolveSessionAction(
                isActivityStarted = true,
                isPipMode = false,
                isBackgroundAudioEnabled = false,
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isChannelLive = true,
                channelId = 10L,
                livestreamId = null,
                authToken = "tok"
            )
        )

        assertEquals(
            TvViewerSessionPolicy.SessionAction.Disconnect,
            TvViewerSessionPolicy.resolveSessionAction(
                isActivityStarted = true,
                isPipMode = false,
                isBackgroundAudioEnabled = false,
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isChannelLive = true,
                channelId = 10L,
                livestreamId = -5L,
                authToken = "tok"
            )
        )
    }

    @Test
    fun parseViewerTokenResponse_supportsNestedDataAndTopLevelFormats() {
        assertEquals(
            "nested-token-123",
            TvViewerSessionPolicy.parseViewerTokenResponse("""{"data":{"token":"nested-token-123"}}""")
        )
        assertEquals(
            "top-token-456",
            TvViewerSessionPolicy.parseViewerTokenResponse("""{"token":"  top-token-456  "}""")
        )
        // Nested data.token takes precedence over top-level token when both exist
        assertEquals(
            "preferred-nested",
            TvViewerSessionPolicy.parseViewerTokenResponse("""{"data":{"token":"preferred-nested"},"token":"fallback"}""")
        )
        // Falls back to top-level if data.token is blank or null
        assertEquals(
            "fallback",
            TvViewerSessionPolicy.parseViewerTokenResponse("""{"data":{"token":null},"token":"fallback"}""")
        )
    }

    @Test
    fun parseViewerTokenResponse_returnsNullForInvalidBlankOrNonStringTokens() {
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse(null))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse(""))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse("   "))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse("not-json"))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse("[]"))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse("""{"data":{}}"""))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse("""{"data":{"token":""}}"""))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse("""{"token":12345}"""))
        assertNull(TvViewerSessionPolicy.parseViewerTokenResponse("""{"token":{"nested":true}}"""))
    }

    @Test
    fun resolveNumericChannelId_prefersChatInfoOverChannelItemIdAndRejectsSlugs() {
        assertEquals(42L, TvViewerSessionPolicy.resolveNumericChannelId(42L, "99"))
        assertEquals(42L, TvViewerSessionPolicy.resolveNumericChannelId(42L, "xqc"))
        assertEquals(99L, TvViewerSessionPolicy.resolveNumericChannelId(null, " 99 "))
        assertEquals(99L, TvViewerSessionPolicy.resolveNumericChannelId(0L, "99"))
        assertEquals(99L, TvViewerSessionPolicy.resolveNumericChannelId(-1L, "99"))
        assertNull(TvViewerSessionPolicy.resolveNumericChannelId(null, "xqc"))
        assertNull(TvViewerSessionPolicy.resolveNumericChannelId(null, "0"))
        assertNull(TvViewerSessionPolicy.resolveNumericChannelId(null, "-10"))
        assertNull(TvViewerSessionPolicy.resolveNumericChannelId(null, null))
        assertNull(TvViewerSessionPolicy.resolveNumericChannelId(null, "   "))
    }

    @Test
    fun shouldUseWebViewTokenFallback_onlyFor403Or429WhenLoggedIn() {
        assertTrue(TvViewerSessionPolicy.shouldUseWebViewTokenFallback(403, isLoggedIn = true))
        assertTrue(TvViewerSessionPolicy.shouldUseWebViewTokenFallback(429, isLoggedIn = true))

        assertFalse(TvViewerSessionPolicy.shouldUseWebViewTokenFallback(403, isLoggedIn = false))
        assertFalse(TvViewerSessionPolicy.shouldUseWebViewTokenFallback(429, isLoggedIn = false))
        assertFalse(TvViewerSessionPolicy.shouldUseWebViewTokenFallback(401, isLoggedIn = true))
        assertFalse(TvViewerSessionPolicy.shouldUseWebViewTokenFallback(500, isLoggedIn = true))
        assertFalse(TvViewerSessionPolicy.shouldUseWebViewTokenFallback(null, isLoggedIn = true))
    }

    @Test
    fun generateRequestId_producesTimestampDotSixAlphaCharacters() {
        val id = TvViewerSessionPolicy.generateRequestId(nowMs = 1700000000000L, random = Random(42))
        assertNotNull(id)
        assertTrue(id.matches(Regex("^1700000000000\\.[A-Za-z]{6}$")))
    }
}

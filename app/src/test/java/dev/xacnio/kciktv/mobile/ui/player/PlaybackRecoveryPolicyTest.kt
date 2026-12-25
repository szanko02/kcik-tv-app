package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryPolicyTest {
    private val token = PlaybackRecoveryToken(
        playbackSessionId = 12L,
        streamUrl = "https://stream.example/a.m3u8",
        channelSlug = "channel-a",
        playbackMode = VodManager.PlaybackMode.LIVE
    )

    private fun matches(
        sessionId: Long = token.playbackSessionId,
        url: String? = token.streamUrl,
        slug: String? = token.channelSlug,
        mode: VodManager.PlaybackMode = token.playbackMode,
        canStart: Boolean = true
    ) = PlaybackRecoveryPolicy.matches(token, sessionId, url, slug, mode, canStart)

    @Test
    fun sameActivePlaybackAcceptsRecovery() {
        assertTrue(matches())
    }

    @Test
    fun changedSessionUrlChannelOrModeRejectsRecovery() {
        assertFalse(matches(sessionId = 13L))
        assertFalse(matches(url = "https://clips.example/b.mp4"))
        assertFalse(matches(slug = "channel-b"))
        assertFalse(matches(mode = VodManager.PlaybackMode.CLIP))
    }

    @Test
    fun stoppedOrPausedPlaybackRejectsRecovery() {
        assertFalse(matches(canStart = false))
    }
}

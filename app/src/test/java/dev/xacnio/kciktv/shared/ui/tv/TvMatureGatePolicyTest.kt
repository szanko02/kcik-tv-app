package dev.xacnio.kciktv.shared.ui.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvMatureGatePolicyTest {

    @Test
    fun shouldShowMatureWarning_onlyWhenMatureAndNotHiddenAndNotAccepted() {
        assertTrue(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = true,
                hideMatureWarningPref = false,
                isAcceptedForSession = false
            )
        )

        // Setting enabled ("Hide 18+ content warning") always bypasses the gate
        assertFalse(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = true,
                hideMatureWarningPref = true,
                isAcceptedForSession = false
            )
        )
        assertFalse(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = true,
                hideMatureWarningPref = true,
                isAcceptedForSession = true
            )
        )

        // Session acceptance bypasses the gate for the current session
        assertFalse(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = true,
                hideMatureWarningPref = false,
                isAcceptedForSession = true
            )
        )

        // Non-mature channels never trigger the gate
        assertFalse(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = false,
                hideMatureWarningPref = false,
                isAcceptedForSession = false
            )
        )
        assertFalse(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = false,
                hideMatureWarningPref = true,
                isAcceptedForSession = false
            )
        )
        assertFalse(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = false,
                hideMatureWarningPref = false,
                isAcceptedForSession = true
            )
        )
        assertFalse(
            TvMatureGatePolicy.shouldShowMatureWarning(
                isChannelMature = false,
                hideMatureWarningPref = true,
                isAcceptedForSession = true
            )
        )
    }

    @Test
    fun shouldSkipMatureOnInitialLoad_skipsOnlyWhenWarningEnabledAndNotAccepted() {
        assertTrue(
            TvMatureGatePolicy.shouldSkipMatureOnInitialLoad(
                hideMatureWarningPref = false,
                isAcceptedForSession = false
            )
        )
        assertFalse(
            TvMatureGatePolicy.shouldSkipMatureOnInitialLoad(
                hideMatureWarningPref = true,
                isAcceptedForSession = false
            )
        )
        assertFalse(
            TvMatureGatePolicy.shouldSkipMatureOnInitialLoad(
                hideMatureWarningPref = false,
                isAcceptedForSession = true
            )
        )
        assertFalse(
            TvMatureGatePolicy.shouldSkipMatureOnInitialLoad(
                hideMatureWarningPref = true,
                isAcceptedForSession = true
            )
        )
    }

    @Test
    fun shouldAutoHideInfoOverlay_onlyAllowsInfoStateAndProtectsMatureWarning() {
        // TV-1: info hide timer fires after 5s while MATURE_WARNING replaced INFO at 700ms
        assertTrue(TvMatureGatePolicy.shouldAutoHideInfoOverlay("INFO"))
        assertFalse(TvMatureGatePolicy.shouldAutoHideInfoOverlay("MATURE_WARNING"))
        assertFalse(TvMatureGatePolicy.shouldAutoHideInfoOverlay("NONE"))
        assertFalse(TvMatureGatePolicy.shouldAutoHideInfoOverlay("SIDEBAR"))
        assertFalse(TvMatureGatePolicy.shouldAutoHideInfoOverlay("QUALITY"))
    }

    @Test
    fun canZapFromMatureWarning_blocksSearchAndSingleChannelLists() {
        // TV-2: Search mode returns null target -> must NOT dismiss mature warning
        assertFalse(
            TvMatureGatePolicy.canZapFromMatureWarning(
                targetChannelIndex = null,
                currentChannelIndex = 0,
                isVodPlaybackActive = false
            )
        )
        // TV-2: Single-channel list resolves to same index -> must NOT dismiss mature warning
        assertFalse(
            TvMatureGatePolicy.canZapFromMatureWarning(
                targetChannelIndex = 0,
                currentChannelIndex = 0,
                isVodPlaybackActive = false
            )
        )
        // TV-2: Multi-channel zap to another channel is allowed
        assertTrue(
            TvMatureGatePolicy.canZapFromMatureWarning(
                targetChannelIndex = 1,
                currentChannelIndex = 0,
                isVodPlaybackActive = false
            )
        )
        // Exiting VOD to same channel index is allowed
        assertTrue(
            TvMatureGatePolicy.canZapFromMatureWarning(
                targetChannelIndex = 0,
                currentChannelIndex = 0,
                isVodPlaybackActive = true
            )
        )
    }

    @Test
    fun resolveResumePlaybackAction_handlesInterruptedZapDelayAndPendingMatureGate() {
        // TV-3 Case 1: Zapped A -> B (live, non-mature), Home at 300ms cancelled zapHandler -> must LOAD B, not resume A
        assertEquals(
            TvMatureGatePolicy.ResumePlaybackAction.LOAD_SELECTED_CHANNEL,
            TvMatureGatePolicy.resolveResumePlaybackAction(
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isUserPaused = false,
                selectedChannelSlug = "channel-b",
                selectedChannelIsLive = true,
                selectedChannelIsMature = false,
                hideMatureWarningPref = false,
                isMatureAcceptedForSession = false,
                loadedLiveSourceSlug = "channel-a",
                pendingChannelSlug = "channel-b",
                pendingMatureGateSlug = null
            )
        )

        // TV-3 Case 2: Zapped A -> B (18+), Home at 300ms cancelled delayed showMatureWarning -> must SHOW_MATURE_WARNING
        assertEquals(
            TvMatureGatePolicy.ResumePlaybackAction.SHOW_MATURE_WARNING,
            TvMatureGatePolicy.resolveResumePlaybackAction(
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isUserPaused = false,
                selectedChannelSlug = "mature-b",
                selectedChannelIsLive = true,
                selectedChannelIsMature = true,
                hideMatureWarningPref = false,
                isMatureAcceptedForSession = false,
                loadedLiveSourceSlug = "channel-a",
                pendingChannelSlug = null,
                pendingMatureGateSlug = "mature-b"
            )
        )

        // TV-3 Case 3: Mature warning already visible on return -> keep warning, do NOT play
        assertEquals(
            TvMatureGatePolicy.ResumePlaybackAction.NONE,
            TvMatureGatePolicy.resolveResumePlaybackAction(
                isVodPlaybackActive = false,
                isMatureWarningVisible = true,
                isUserPaused = false,
                selectedChannelSlug = "mature-b",
                selectedChannelIsLive = true,
                selectedChannelIsMature = true,
                hideMatureWarningPref = false,
                isMatureAcceptedForSession = false,
                loadedLiveSourceSlug = "channel-a",
                pendingChannelSlug = null,
                pendingMatureGateSlug = "mature-b"
            )
        )

        // Normal live channel already loaded -> RESUME_LOADED_PLAYER
        assertEquals(
            TvMatureGatePolicy.ResumePlaybackAction.RESUME_LOADED_PLAYER,
            TvMatureGatePolicy.resolveResumePlaybackAction(
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isUserPaused = false,
                selectedChannelSlug = "channel-a",
                selectedChannelIsLive = true,
                selectedChannelIsMature = false,
                hideMatureWarningPref = false,
                isMatureAcceptedForSession = false,
                loadedLiveSourceSlug = "channel-a",
                pendingChannelSlug = null,
                pendingMatureGateSlug = null
            )
        )

        // User-paused live channel -> NONE
        assertEquals(
            TvMatureGatePolicy.ResumePlaybackAction.NONE,
            TvMatureGatePolicy.resolveResumePlaybackAction(
                isVodPlaybackActive = false,
                isMatureWarningVisible = false,
                isUserPaused = true,
                selectedChannelSlug = "channel-a",
                selectedChannelIsLive = true,
                selectedChannelIsMature = false,
                hideMatureWarningPref = false,
                isMatureAcceptedForSession = false,
                loadedLiveSourceSlug = "channel-a",
                pendingChannelSlug = null,
                pendingMatureGateSlug = null
            )
        )
    }
}

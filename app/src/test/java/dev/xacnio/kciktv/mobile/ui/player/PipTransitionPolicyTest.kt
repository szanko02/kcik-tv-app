package dev.xacnio.kciktv.mobile.ui.player

import dev.xacnio.kciktv.mobile.ui.player.PipTransitionPolicy.PipEligibilityInput
import dev.xacnio.kciktv.mobile.ui.player.PipTransitionPolicy.PipExitAction
import dev.xacnio.kciktv.mobile.ui.player.PipTransitionPolicy.PipRestoreMode
import dev.xacnio.kciktv.mobile.ui.player.PipTransitionPolicy.RectBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipTransitionPolicyTest {

    private fun baseEligibleInput(
        pipSupported: Boolean = true,
        autoPipPrefEnabled: Boolean = true,
        hasCurrentChannel: Boolean = true,
        isStreamActive: Boolean = true,
        isStreamPlaying: Boolean = true,
        isAudioOnlyActive: Boolean = false,
        isTheatreMode: Boolean = false,
        isErrorStateActive: Boolean = false,
        isPlayerScreenVisible: Boolean = true,
        isPlayerViewAttachedAndVisible: Boolean = true,
        isFeedVisible: Boolean = false,
        isDragToMiniActive: Boolean = false,
        isMiniPlayerMode: Boolean = false,
        isSourceRectValid: Boolean = true
    ) = PipEligibilityInput(
        pipSupported = pipSupported,
        autoPipPrefEnabled = autoPipPrefEnabled,
        hasCurrentChannel = hasCurrentChannel,
        isStreamActive = isStreamActive,
        isStreamPlaying = isStreamPlaying,
        isAudioOnlyActive = isAudioOnlyActive,
        isTheatreMode = isTheatreMode,
        isErrorStateActive = isErrorStateActive,
        isPlayerScreenVisible = isPlayerScreenVisible,
        isPlayerViewAttachedAndVisible = isPlayerViewAttachedAndVisible,
        isFeedVisible = isFeedVisible,
        isDragToMiniActive = isDragToMiniActive,
        isMiniPlayerMode = isMiniPlayerMode,
        isSourceRectValid = isSourceRectValid
    )

    @Test
    fun canEnterPipManually_requiresVisibleAttachedVideoSurfaceAndNoErrors() {
        assertTrue(PipTransitionPolicy.canEnterPipManually(baseEligibleInput()))
        assertTrue(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isTheatreMode = true)))
        assertTrue(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isMiniPlayerMode = true)))

        assertFalse(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isAudioOnlyActive = true)))
        assertFalse(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isPlayerScreenVisible = false)))
        assertFalse(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isPlayerViewAttachedAndVisible = false)))
        assertFalse(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isErrorStateActive = true)))
        assertFalse(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isFeedVisible = true)))
        assertFalse(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(isDragToMiniActive = true)))
        assertFalse(PipTransitionPolicy.canEnterPipManually(baseEligibleInput(hasCurrentChannel = false)))
    }

    @Test
    fun shouldArmAutoEnter_blocksAudioOnlyTheatreFeedsInvalidRectAndMidDrag() {
        assertTrue(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput()))
        assertTrue(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isMiniPlayerMode = true, isSourceRectValid = true)))

        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(autoPipPrefEnabled = false)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isStreamPlaying = false)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isAudioOnlyActive = true)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isTheatreMode = true)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isPlayerScreenVisible = false)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isPlayerViewAttachedAndVisible = false)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isFeedVisible = true)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isDragToMiniActive = true)))
        assertFalse(PipTransitionPolicy.shouldArmAutoEnter(baseEligibleInput(isSourceRectValid = false)))
    }

    @Test
    fun shouldEnterPipOnUserLeaveHint_skipsOnApi31PlusWhenAutoEnterAlreadyArmed() {
        val input = baseEligibleInput()
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnUserLeaveHint(
                sdkInt = 31,
                autoEnterArmed = true,
                input = input
            )
        )
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnUserLeaveHint(
                sdkInt = 35,
                autoEnterArmed = true,
                input = input
            )
        )
        // Still enters on API 30 and below (no setAutoEnterEnabled)
        assertTrue(
            PipTransitionPolicy.shouldEnterPipOnUserLeaveHint(
                sdkInt = 30,
                autoEnterArmed = true,
                input = input
            )
        )
        // Enters on API 31+ if stream is active (buffering) and autoEnter wasn't armed
        assertTrue(
            PipTransitionPolicy.shouldEnterPipOnUserLeaveHint(
                sdkInt = 34,
                autoEnterArmed = false,
                input = baseEligibleInput(isStreamPlaying = false, isStreamActive = true)
            )
        )
        // Never enters in theatre mode or when player is hidden
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnUserLeaveHint(
                sdkInt = 30,
                autoEnterArmed = false,
                input = baseEligibleInput(isTheatreMode = true)
            )
        )
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnUserLeaveHint(
                sdkInt = 30,
                autoEnterArmed = false,
                input = baseEligibleInput(isPlayerScreenVisible = false)
            )
        )
    }

    @Test
    fun shouldEnterPipOnLegacyStop_enforcesApiRangeAndTheatreAndVisibilityGuards() {
        val input = baseEligibleInput()
        assertTrue(
            PipTransitionPolicy.shouldEnterPipOnLegacyStop(
                sdkInt = 29,
                isAlreadyInPip = false,
                exitedPipMode = false,
                input = input
            )
        )
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnLegacyStop(
                sdkInt = 31,
                isAlreadyInPip = false,
                exitedPipMode = false,
                input = input
            )
        )
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnLegacyStop(
                sdkInt = 29,
                isAlreadyInPip = false,
                exitedPipMode = true,
                input = input
            )
        )
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnLegacyStop(
                sdkInt = 29,
                isAlreadyInPip = false,
                exitedPipMode = false,
                input = baseEligibleInput(isTheatreMode = true)
            )
        )
        assertFalse(
            PipTransitionPolicy.shouldEnterPipOnLegacyStop(
                sdkInt = 29,
                isAlreadyInPip = false,
                exitedPipMode = false,
                input = baseEligibleInput(isPlayerScreenVisible = false)
            )
        )
    }

    @Test
    fun sanitizeSourceRectHint_rejectsOffscreenAnimatingScaledAndClampsValidBounds() {
        val validRect = RectBounds(0, 100, 1080, 707)
        assertEquals(
            validRect,
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = validRect,
                windowWidth = 1080,
                windowHeight = 2400,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false
            )
        )

        // Slide-in animation translationY > 0 must be rejected
        assertNull(
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = validRect,
                windowWidth = 1080,
                windowHeight = 2400,
                containerTranslationY = 450f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false
            )
        )

        // Mid-drag scaled videoContainer must be rejected
        assertNull(
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = validRect,
                windowWidth = 1080,
                windowHeight = 2400,
                containerTranslationY = 0f,
                videoScaleX = 0.65f,
                videoScaleY = 0.65f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false
            )
        )

        // Partially out-of-bounds rect is clamped into window bounds
        assertEquals(
            RectBounds(0, 0, 1080, 600),
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = RectBounds(-20, -10, 1200, 600),
                windowWidth = 1080,
                windowHeight = 2400,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false
            )
        )

        // Completely offscreen rect returns null
        assertNull(
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = RectBounds(0, 2500, 1080, 3100),
                windowWidth = 1080,
                windowHeight = 2400,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false
            )
        )
    }

    @Test
    fun computeAspectRatio_clampsExtremeRatiosAndDefaultsTo16By9() {
        assertEquals(16 to 9, PipTransitionPolicy.computeAspectRatio(0, 0))
        assertEquals(1920 to 1080, PipTransitionPolicy.computeAspectRatio(1920, 1080))
        assertEquals(1080 to 1920, PipTransitionPolicy.computeAspectRatio(1080, 1920))
        assertEquals(239 to 100, PipTransitionPolicy.computeAspectRatio(4000, 1000))
        assertEquals(100 to 239, PipTransitionPolicy.computeAspectRatio(1000, 4000))
    }

    @Test
    fun resolvePipExitAction_distinguishesAudioSwitchDismissAndExpand() {
        assertEquals(
            PipExitAction.EXPLICIT_AUDIO_SWITCH,
            PipTransitionPolicy.resolvePipExitAction(
                isExplicitAudioSwitch = true,
                isLifecycleCreatedOrLower = true,
                isFinishing = false
            )
        )
        assertEquals(
            PipExitAction.DISMISSED_TO_BACKGROUND,
            PipTransitionPolicy.resolvePipExitAction(
                isExplicitAudioSwitch = false,
                isLifecycleCreatedOrLower = true,
                isFinishing = false
            )
        )
        assertEquals(
            PipExitAction.DISMISSED_TO_BACKGROUND,
            PipTransitionPolicy.resolvePipExitAction(
                isExplicitAudioSwitch = false,
                isLifecycleCreatedOrLower = false,
                isFinishing = true
            )
        )
        assertEquals(
            PipExitAction.EXPANDED_TO_FOREGROUND,
            PipTransitionPolicy.resolvePipExitAction(
                isExplicitAudioSwitch = false,
                isLifecycleCreatedOrLower = false,
                isFinishing = false
            )
        )
    }

    @Test
    fun resolveRestoreMode_handlesMiniPlayerPausedFeedsSideChatTabletAndOrientationChange() {
        // Active mini-player over Home restores mini-player
        assertEquals(
            PipRestoreMode.MINI_PLAYER,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = true,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = false,
                wasTheatreMode = false,
                wasFullscreen = false,
                wasSideChatVisible = false,
                isTablet = false,
                isConfigLandscape = false
            )
        )

        // Paused/ended mini-player closes cleanly instead of stranding video over Home
        assertEquals(
            PipRestoreMode.CLOSE_MINI_PLAYER,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = true,
                hasCurrentChannel = true,
                isStreamActive = false,
                isFeedScreenBeforePip = false,
                wasTheatreMode = false,
                wasFullscreen = false,
                wasSideChatVisible = false,
                isTablet = false,
                isConfigLandscape = false
            )
        )

        // Mini-player over Feed expands to player instead of colliding with feed exclusivity
        assertEquals(
            PipRestoreMode.PORTRAIT_PLAYER,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = true,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = true,
                wasTheatreMode = false,
                wasFullscreen = false,
                wasSideChatVisible = false,
                isTablet = false,
                isConfigLandscape = false
            )
        )

        // Phone fullscreen + side chat restores both
        assertEquals(
            PipRestoreMode.FULLSCREEN_WITH_SIDE_CHAT,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = false,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = false,
                wasTheatreMode = false,
                wasFullscreen = true,
                wasSideChatVisible = true,
                isTablet = false,
                isConfigLandscape = false
            )
        )

        // Tablet split-screen landscape restores tablet split side chat
        assertEquals(
            PipRestoreMode.TABLET_SPLIT_SIDE_CHAT,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = false,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = false,
                wasTheatreMode = false,
                wasFullscreen = false,
                wasSideChatVisible = true,
                isTablet = true,
                isConfigLandscape = true
            )
        )

        // Portrait -> PiP -> rotated phone to landscape -> expands to fullscreen landscape
        assertEquals(
            PipRestoreMode.FULLSCREEN_LANDSCAPE,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = false,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = false,
                wasTheatreMode = false,
                wasFullscreen = false,
                wasSideChatVisible = false,
                isTablet = false,
                isConfigLandscape = true
            )
        )

        // Portrait -> PiP -> expand in portrait
        assertEquals(
            PipRestoreMode.PORTRAIT_PLAYER,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = false,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = false,
                wasTheatreMode = false,
                wasFullscreen = false,
                wasSideChatVisible = false,
                isTablet = false,
                isConfigLandscape = false
            )
        )

        // Theatre mode restores in-place theatre mode
        assertEquals(
            PipRestoreMode.THEATRE,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = false,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = false,
                wasTheatreMode = true,
                wasFullscreen = false,
                wasSideChatVisible = false,
                isTablet = false,
                isConfigLandscape = false
            )
        )
    }

    @Test
    fun fitSourceRectToAspectRatio_centersVideoInsideDockedSideChatAndUltrawideFullscreen() {
        // Docked split-screen side chat (left 65% of 2400x1080 landscape): 1560x1080 container with 16:9 video.
        // Actual fitted 16:9 video is 1560x878 centered vertically (top=101, bottom=979), excluding side chat.
        val dockedSideChatContainer = RectBounds(0, 0, 1560, 1080)
        val fittedDocked = PipTransitionPolicy.fitSourceRectToAspectRatio(
            rect = dockedSideChatContainer,
            aspectWidth = 1920,
            aspectHeight = 1080
        )
        assertEquals(RectBounds(0, 101, 1560, 979), fittedDocked)

        // Transparent overlay side chat / ultrawide fullscreen (2400x1080) with 16:9 video:
        // Actual fitted 16:9 video is 1920x1080 centered horizontally (left=240, right=2160).
        val transparentOverlayFullscreen = RectBounds(0, 0, 2400, 1080)
        val fittedFullscreen = PipTransitionPolicy.fitSourceRectToAspectRatio(
            rect = transparentOverlayFullscreen,
            aspectWidth = 1920,
            aspectHeight = 1080
        )
        assertEquals(RectBounds(240, 0, 2160, 1080), fittedFullscreen)

        // Portrait 16:9 player container already matches 16:9 within tolerance -> unchanged
        val portrait16By9 = RectBounds(0, 100, 1080, 708)
        assertEquals(
            portrait16By9,
            PipTransitionPolicy.fitSourceRectToAspectRatio(
                rect = portrait16By9,
                aspectWidth = 1920,
                aspectHeight = 1080
            )
        )

        // Null / empty / tiny rect returns null
        assertNull(PipTransitionPolicy.fitSourceRectToAspectRatio(null, 16, 9))
        assertNull(PipTransitionPolicy.fitSourceRectToAspectRatio(RectBounds(0, 0, 10, 10), 16, 9))
    }

    @Test
    fun shouldEnableSeamlessResize_requiresTrueForLiveSurfaceViewVideo() {
        assertTrue(PipTransitionPolicy.shouldEnableSeamlessResize(isVideoSurfaceActive = true))
        assertFalse(PipTransitionPolicy.shouldEnableSeamlessResize(isVideoSurfaceActive = false))
    }

    @Test
    fun fullscreenWithSideChat_roundTripEntryAndExpandRestoresFullscreenSideChat() {
        // 1. Entering PiP from Fullscreen + Docked Side Chat (2400x1080 landscape, 1560px video + 840px chat)
        val sanitized = PipTransitionPolicy.sanitizeSourceRectHint(
            rect = RectBounds(0, 0, 1560, 1080),
            windowWidth = 2400,
            windowHeight = 1080,
            containerTranslationY = 0f,
            videoScaleX = 1f,
            videoScaleY = 1f,
            isPlayerScreenVisible = true,
            isPlayerViewAttachedAndVisible = true,
            isDragToMiniActive = false
        )
        val (ratioW, ratioH) = PipTransitionPolicy.computeAspectRatio(1920, 1080)
        val fittedRect = PipTransitionPolicy.fitSourceRectToAspectRatio(sanitized, ratioW, ratioH)
        assertEquals(RectBounds(0, 101, 1560, 979), fittedRect)

        val input = baseEligibleInput(isSourceRectValid = fittedRect != null)
        assertTrue(PipTransitionPolicy.canEnterPipManually(input))
        assertTrue(PipTransitionPolicy.shouldArmAutoEnter(input))
        assertTrue(PipTransitionPolicy.shouldEnableSeamlessResize(isVideoSurfaceActive = input.isPlayerViewAttachedAndVisible && !input.isAudioOnlyActive))

        // 2. Expanding PiP back to foreground restores Fullscreen + Side Chat
        assertEquals(
            PipExitAction.EXPANDED_TO_FOREGROUND,
            PipTransitionPolicy.resolvePipExitAction(
                isExplicitAudioSwitch = false,
                isLifecycleCreatedOrLower = false,
                isFinishing = false
            )
        )
        assertEquals(
            PipRestoreMode.FULLSCREEN_WITH_SIDE_CHAT,
            PipTransitionPolicy.resolveRestoreMode(
                wasMiniPlayer = false,
                hasCurrentChannel = true,
                isStreamActive = true,
                isFeedScreenBeforePip = false,
                wasTheatreMode = false,
                wasFullscreen = true,
                wasSideChatVisible = true,
                isTablet = false,
                isConfigLandscape = false
            )
        )
    }

    @Test
    fun sanitizeSourceRectHint_rejectsInPipFloatingWindowTinyPipBoundsAndPinchZoomedPlayer() {
        val fullscreenSurfaceRect = RectBounds(240, 0, 2160, 1080)

        // Valid full-window landscape fullscreen (decor origin 0,0; short edge 1080 >= 900)
        assertEquals(
            fullscreenSurfaceRect,
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = fullscreenSurfaceRect,
                windowWidth = 2400,
                windowHeight = 1080,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false,
                isInPipMode = false,
                windowOriginX = 0,
                windowOriginY = 0,
                minWindowShortEdgePx = 900,
                playerScaleX = 1f,
                playerScaleY = 1f
            )
        )

        // Rejects when already in PiP mode
        assertNull(
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = fullscreenSurfaceRect,
                windowWidth = 2400,
                windowHeight = 1080,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false,
                isInPipMode = true
            )
        )

        // Rejects when WindowManager has already moved decorView into floating PiP task leash
        // (e.g. (442, 1570) before PipModeChangeItem arrives — prevents Rect(682, 1570 - 2602, 2650))
        assertNull(
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = RectBounds(682, 1570, 2602, 2650),
                windowWidth = 2400,
                windowHeight = 1080,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false,
                windowOriginX = 442,
                windowOriginY = 1570,
                minWindowShortEdgePx = 900
            )
        )

        // Rejects when window has already shrunk to PiP bounds (e.g. 590x332 < 900px)
        assertNull(
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = RectBounds(0, 0, 590, 332),
                windowWidth = 590,
                windowHeight = 332,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false,
                minWindowShortEdgePx = 900
            )
        )

        // Rejects when VideoZoomController has pinch-zoomed playerView (even though videoContainer scale is 1f)
        assertNull(
            PipTransitionPolicy.sanitizeSourceRectHint(
                rect = fullscreenSurfaceRect,
                windowWidth = 2400,
                windowHeight = 1080,
                containerTranslationY = 0f,
                videoScaleX = 1f,
                videoScaleY = 1f,
                isPlayerScreenVisible = true,
                isPlayerViewAttachedAndVisible = true,
                isDragToMiniActive = false,
                minWindowShortEdgePx = 900,
                playerScaleX = 2.2f,
                playerScaleY = 2.2f
            )
        )
    }

    @Test
    fun intersectRects_clampsOverflowingSurfaceViewToVideoContainer() {
        val videoContainer = RectBounds(0, 0, 2400, 1080)
        // IVS FILL mode overflows vertically (top = -135, bottom = 1215) -> clamped to (0, 0, 2400, 1080)
        val overflowingSurface = RectBounds(0, -135, 2400, 1215)
        assertEquals(
            RectBounds(0, 0, 2400, 1080),
            PipTransitionPolicy.intersectRects(overflowingSurface, videoContainer)
        )

        // Non-overlapping rects return null
        assertNull(
            PipTransitionPolicy.intersectRects(
                RectBounds(-665, -374, -10, -10),
                RectBounds(0, 0, 590, 332)
            )
        )
    }

    @Test
    fun normalizeAspectRatioAndBuildPipStateKey_stayStableAcross1080pTo360pPipAbr() {
        assertEquals(16 to 9, PipTransitionPolicy.normalizeAspectRatio(1920, 1080))
        assertEquals(16 to 9, PipTransitionPolicy.normalizeAspectRatio(1280, 720))
        assertEquals(16 to 9, PipTransitionPolicy.normalizeAspectRatio(640, 360))
        assertEquals(16 to 9, PipTransitionPolicy.normalizeAspectRatio(0, 0))
        assertEquals(9 to 16, PipTransitionPolicy.normalizeAspectRatio(1080, 1920))
        assertEquals(239 to 100, PipTransitionPolicy.normalizeAspectRatio(4000, 1000))

        val key1080p = PipTransitionPolicy.buildPipStateKey(
            videoWidth = 1920,
            videoHeight = 1080,
            isMuted = false,
            isPlaying = true,
            autoEnter = false,
            sanitizedRect = null
        )
        val key360p = PipTransitionPolicy.buildPipStateKey(
            videoWidth = 640,
            videoHeight = 360,
            isMuted = false,
            isPlaying = true,
            autoEnter = false,
            sanitizedRect = null
        )
        assertEquals(key1080p, key360p)

        // Genuine state changes (mute, play/pause, aspect ratio, or sourceRectHint) produce distinct keys
        val keyMuted = PipTransitionPolicy.buildPipStateKey(
            videoWidth = 640,
            videoHeight = 360,
            isMuted = true,
            isPlaying = true,
            autoEnter = false,
            sanitizedRect = null
        )
        val keyPortraitAspect = PipTransitionPolicy.buildPipStateKey(
            videoWidth = 360,
            videoHeight = 640,
            isMuted = false,
            isPlaying = true,
            autoEnter = false,
            sanitizedRect = null
        )
        assertNotEquals(key1080p, keyMuted)
        assertNotEquals(key1080p, keyPortraitAspect)
    }
}

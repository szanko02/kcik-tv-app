package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAutoReloadPolicyTest {

    @Test
    fun delayedClipResolveAfterPipClose_doesNotLoadOrPlay() {
        var autoReloadSessionId = 1L
        val reloadToken = autoReloadSessionId
        var isPlaybackStoppedByHost = false
        var isActivityStarted = true
        var isInPipMode = true
        var isBackgroundAudioPermitted = true
        var loadCalls = 0
        var playCalls = 0

        // PiP window is explicitly closed -> onStop(exitedPipMode) stops playback & invalidates session
        isInPipMode = false
        isActivityStarted = false
        isPlaybackStoppedByHost = true
        isBackgroundAudioPermitted = false
        autoReloadSessionId++

        // Delayed clip resolve arrives afterwards
        val permitted = PlaybackAutoReloadPolicy.canApplyAsyncReload(
            isAutoReloadSessionValid = reloadToken == autoReloadSessionId,
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isPlaybackStoppedByHost = isPlaybackStoppedByHost,
            isUserPaused = false,
            isActivityStarted = isActivityStarted,
            isInPipMode = isInPipMode,
            isBackgroundAudioPermitted = isBackgroundAudioPermitted
        )
        if (permitted) {
            loadCalls++
            playCalls++
        }

        assertFalse(permitted)
        assertEquals(0, loadCalls)
        assertEquals(0, playCalls)
    }

    @Test
    fun delayedClipResolveAfterBackgroundStopWithoutAudio_doesNotPlay() {
        // Even if the token check alone weren't tripped, host stop blocks playback
        val permitted = PlaybackAutoReloadPolicy.canApplyAsyncReload(
            isAutoReloadSessionValid = true,
            isFinishingOrDestroyed = false,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false,
            isPlaybackStoppedByHost = true,
            isUserPaused = false,
            isActivityStarted = false,
            isInPipMode = false,
            isBackgroundAudioPermitted = false
        )
        assertFalse(permitted)

        // Also blocked when activity is stopped without background audio even if host flag wasn't set
        assertFalse(
            PlaybackAutoReloadPolicy.canApplyAsyncReload(
                isAutoReloadSessionValid = true,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isPlaybackStoppedByHost = false,
                isUserPaused = false,
                isActivityStarted = false,
                isInPipMode = false,
                isBackgroundAudioPermitted = false
            )
        )
    }

    @Test
    fun delayedClipResolveAfterExplicitUserPause_doesNotPlay() {
        assertFalse(
            PlaybackAutoReloadPolicy.canApplyAsyncReload(
                isAutoReloadSessionValid = true,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isPlaybackStoppedByHost = false,
                isUserPaused = true,
                isActivityStarted = true,
                isInPipMode = false,
                isBackgroundAudioPermitted = true
            )
        )
    }

    @Test
    fun delayedClipResolveWithBackgroundAudioPermittedOrInPip_stillAllowsPlayback() {
        // Background audio explicitly permitted in onStop (shouldKeepPlaying == true)
        assertTrue(
            PlaybackAutoReloadPolicy.canApplyAsyncReload(
                isAutoReloadSessionValid = true,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isPlaybackStoppedByHost = false,
                isUserPaused = false,
                isActivityStarted = false,
                isInPipMode = false,
                isBackgroundAudioPermitted = true
            )
        )

        // Active PiP mode
        assertTrue(
            PlaybackAutoReloadPolicy.canApplyAsyncReload(
                isAutoReloadSessionValid = true,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isPlaybackStoppedByHost = false,
                isUserPaused = false,
                isActivityStarted = true,
                isInPipMode = true,
                isBackgroundAudioPermitted = false
            )
        )

        // PiP close overrides prefs.backgroundAudioEnabled when host stopped playback
        assertFalse(
            PlaybackAutoReloadPolicy.canApplyAsyncReload(
                isAutoReloadSessionValid = true,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isPlaybackStoppedByHost = true,
                isUserPaused = false,
                isActivityStarted = false,
                isInPipMode = false,
                isBackgroundAudioPermitted = true
            )
        )
    }

    @Test
    fun invalidatedReloadToken_rejectsEvenInForeground() {
        assertFalse(
            PlaybackAutoReloadPolicy.canApplyAsyncReload(
                isAutoReloadSessionValid = false,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isPlaybackStoppedByHost = false,
                isUserPaused = false,
                isActivityStarted = true,
                isInPipMode = false,
                isBackgroundAudioPermitted = true
            )
        )
    }

    @Test
    fun mediaSessionPause_blocksDelayedAutoReloadAndPreservesUserPauseAcrossOnResume() {
        val controlState = PlaybackControlState()
        val reloadToken = controlState.beginAutoReloadSession()
        var cancelAutoReloadCalls = 0
        var pauseCalls = 0
        var playCalls = 0

        MediaSessionControlDispatcher.handlePause(
            controlState = controlState,
            cancelPendingAutoReloads = {
                cancelAutoReloadCalls++
                controlState.invalidateAutoReloadSession()
            },
            pausePlayer = { pauseCalls++ },
            onPlaybackStateUpdated = {}
        )

        assertTrue(controlState.isUserPaused)
        assertEquals(1, cancelAutoReloadCalls)
        assertEquals(1, pauseCalls)

        // Delayed auto-reload arrives while Activity is still in foreground (or background audio enabled)
        assertFalse(
            controlState.canApplyAsyncReload(
                token = reloadToken,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isActivityStarted = true,
                isInPipMode = false,
                isBackgroundAudioPermitted = true
            )
        )

        // Activity stops & resumes -> isUserPaused MUST stay true and play() MUST NOT be called
        controlState.onActivityStopped(keepPlayingInBackground = false, isFinishingOrPipClosed = false)
        controlState.onActivityResumed()
        val shouldAutoResume = controlState.shouldAutoResumeOnResume(
            isPlayerVisible = true,
            hasStreamUrl = true,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false
        )
        if (shouldAutoResume) {
            playCalls++
        }

        assertFalse(shouldAutoResume)
        assertTrue(controlState.isUserPaused)
        assertEquals(0, playCalls)

        // Explicit MediaSession play clears manual pause and starts playback
        MediaSessionControlDispatcher.handlePlay(
            controlState = controlState,
            clearSleepTimerPause = {},
            resumeDeferredInitialLoad = { false },
            playPlayer = { playCalls++ },
            onPlaybackStateUpdated = {}
        )
        assertFalse(controlState.isUserPaused)
        assertEquals(1, playCalls)
    }

    @Test
    fun pipAndNotificationPause_blocksDelayedAutoReloadAndOnResumeAutoPlay() {
        val controlState = PlaybackControlState()
        val reloadToken = controlState.beginAutoReloadSession()
        var cancelAutoReloadCalls = 0
        var pauseCalls = 0
        var playCalls = 0

        BroadcastPlaybackControlDispatcher.handlePlayPauseToggle(
            isErrorOverlayVisible = false,
            isCurrentlyPlaying = true,
            controlState = controlState,
            clearSleepTimerPause = {},
            cancelPendingAutoReloads = {
                cancelAutoReloadCalls++
                controlState.invalidateAutoReloadSession()
            },
            resumeDeferredInitialLoad = { false },
            seekLiveEdgeIfNeeded = {},
            playPlayer = { playCalls++ },
            pausePlayer = { pauseCalls++ },
            onPlaybackStateUpdated = {}
        )

        assertTrue(controlState.isUserPaused)
        assertEquals(1, cancelAutoReloadCalls)
        assertEquals(1, pauseCalls)
        assertEquals(0, playCalls)

        // Delayed clip auto-reload arrives while in PiP -> rejected
        assertFalse(
            controlState.canApplyAsyncReload(
                token = reloadToken,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isActivityStarted = true,
                isInPipMode = true,
                isBackgroundAudioPermitted = true
            )
        )

        // Expanding from PiP / Activity onResume -> stays manually paused, play() NOT called
        controlState.onActivityResumed()
        val shouldAutoResume = controlState.shouldAutoResumeOnResume(
            isPlayerVisible = true,
            hasStreamUrl = true,
            isPausedBySleepTimer = false,
            isClosingAppForSleepTimer = false
        )
        assertFalse(shouldAutoResume)
        assertTrue(controlState.isUserPaused)
        assertEquals(0, playCalls)
    }

    @Test
    fun onResumeAfterManualPause_keepsUserPausedAndSkipsPlay_whileLifecycleStopResumesOnce() {
        val controlState = PlaybackControlState()
        var playCalls = 0

        // 1. Manual pause from on-screen button -> stop -> resume -> stays paused, no play()
        controlState.setUserPaused(true)
        controlState.onActivityStopped(keepPlayingInBackground = false, isFinishingOrPipClosed = false)
        controlState.onActivityResumed()
        assertFalse(
            controlState.shouldAutoResumeOnResume(
                isPlayerVisible = true,
                hasStreamUrl = true,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false
            )
        )
        assertTrue(controlState.isUserPaused)
        assertEquals(0, playCalls)

        // 2. Selecting new content clears manual pause
        controlState.onExplicitPlaybackStarted()
        assertFalse(controlState.isUserPaused)

        // 3. Normal Activity lifecycle stop (no background audio, not manually paused) -> resume auto-plays once
        controlState.onActivityStopped(keepPlayingInBackground = false, isFinishingOrPipClosed = false)
        assertTrue(controlState.isPausedByLifecycleStop)
        controlState.onActivityResumed()
        if (controlState.shouldAutoResumeOnResume(
                isPlayerVisible = true,
                hasStreamUrl = true,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false
            )
        ) {
            controlState.consumeLifecycleStopResume()
            playCalls++
        }
        assertEquals(1, playCalls)
        assertFalse(controlState.isPausedByLifecycleStop)

        // 4. Permitted background audio stays active on stop and does not trigger lifecycle-stop resume
        val bgReloadToken = controlState.beginAutoReloadSession()
        controlState.onActivityStopped(keepPlayingInBackground = true, isFinishingOrPipClosed = false)
        assertFalse(controlState.isPlaybackStoppedByHost)
        assertFalse(controlState.isPausedByLifecycleStop)
        assertTrue(
            controlState.canApplyAsyncReload(
                token = bgReloadToken,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isActivityStarted = false,
                isInPipMode = false,
                isBackgroundAudioPermitted = true
            )
        )
    }

    @Test
    fun notificationAndMediaSessionStop_setUserPausedAndBlockAutoReloadAndResume() {
        val controlState = PlaybackControlState()
        val token = controlState.beginAutoReloadSession()
        var pauseCalls = 0

        BroadcastPlaybackControlDispatcher.handleStopPlayback(
            controlState = controlState,
            cancelPendingAutoReloads = { controlState.invalidateAutoReloadSession() },
            pausePlayer = { pauseCalls++ },
            onStoppedCleanup = {}
        )

        assertEquals(1, pauseCalls)
        assertTrue(controlState.isUserPaused)
        assertTrue(controlState.isPlaybackStoppedByHost)
        assertFalse(
            controlState.canApplyAsyncReload(
                token = token,
                isFinishingOrDestroyed = false,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false,
                isActivityStarted = false,
                isInPipMode = false,
                isBackgroundAudioPermitted = true
            )
        )

        controlState.onActivityResumed()
        assertFalse(
            controlState.shouldAutoResumeOnResume(
                isPlayerVisible = true,
                hasStreamUrl = true,
                isPausedBySleepTimer = false,
                isClosingAppForSleepTimer = false
            )
        )
        assertTrue(controlState.isUserPaused)
    }
}

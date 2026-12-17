package dev.xacnio.kciktv.shared.ui.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvQrLoginStateMachineTest {

    private val uuidA = "550E8400-E29B-41D4-A716-446655440000"
    private val uuidB = "6BA7B810-9DAD-11D1-80B4-00C04FD430C8"

    @Test
    fun ackThenBitmap_gatesReadyUntilBothArrive() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "123456")

        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, initial.phase)
        assertFalse(initial.showQrBitmap)
        assertTrue(initial.showLoadingSpinner)
        assertFalse(initial.showRetryButton)
        assertFalse(initial.showVerificationCode)

        val afterAck = sm.onSubscribeResult(uuidA, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, afterAck.phase)
        assertTrue(afterAck.subscribeAcked)
        assertFalse(afterAck.bitmapReady)
        assertFalse(afterAck.showQrBitmap)
        assertTrue(afterAck.showLoadingSpinner)

        val afterBitmap = sm.onQrBitmapResult(initial.sessionId, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.READY, afterBitmap.phase)
        assertTrue(afterBitmap.subscribeAcked)
        assertTrue(afterBitmap.bitmapReady)
        assertTrue(afterBitmap.showQrBitmap)
        assertFalse(afterBitmap.showLoadingSpinner)
        assertFalse(afterBitmap.showRetryButton)
        assertTrue(afterBitmap.showVerificationCode)
    }

    @Test
    fun bitmapThenAck_gatesReadyUntilBothArrive() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "654321")

        val afterBitmap = sm.onQrBitmapResult(initial.sessionId, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, afterBitmap.phase)
        assertFalse(afterBitmap.subscribeAcked)
        assertTrue(afterBitmap.bitmapReady)
        assertFalse(afterBitmap.showQrBitmap)
        assertFalse(afterBitmap.showVerificationCode)

        val afterAck = sm.onSubscribeResult(uuidA.lowercase(), success = true)
        assertEquals(TvQrLoginStateMachine.Phase.READY, afterAck.phase)
        assertTrue(afterAck.subscribeAcked)
        assertTrue(afterAck.bitmapReady)
        assertTrue(afterAck.showQrBitmap)
        assertTrue(afterAck.showVerificationCode)
    }

    @Test
    fun subscribeTimeout_transitionsToFailedAndRejectsLateAck() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "123456")
        sm.onQrBitmapResult(initial.sessionId, success = true)

        val timedOut = sm.onSubscribeTimeout(initial.sessionId)
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, timedOut.phase)
        assertEquals(TvQrLoginStateMachine.FailureStage.SUBSCRIBE_TIMEOUT, timedOut.failureStage)
        assertFalse(timedOut.showQrBitmap)
        assertFalse(timedOut.showLoadingSpinner)
        assertTrue(timedOut.showRetryButton)
        assertFalse(timedOut.showVerificationCode)

        // Late subscribe ACK must not revive a timed-out session
        val afterLateAck = sm.onSubscribeResult(uuidA, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, afterLateAck.phase)
        assertEquals(TvQrLoginStateMachine.FailureStage.SUBSCRIBE_TIMEOUT, afterLateAck.failureStage)
        assertFalse(afterLateAck.subscribeAcked)
    }

    @Test
    fun subscribeError_transitionsToFailedWithCodeAndIgnoresStaleUuid() {
        val sm = TvQrLoginStateMachine()
        sm.startSession(uuidA, "123456")

        // Stale UUID error is ignored
        val afterStaleError = sm.onSubscribeResult(uuidB, success = false, errorCode = 103)
        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, afterStaleError.phase)
        assertNull(afterStaleError.failureStage)

        // Active UUID error fails the session with errorCode
        val failed = sm.onSubscribeResult(uuidA, success = false, errorCode = 103)
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, failed.phase)
        assertEquals(TvQrLoginStateMachine.FailureStage.SUBSCRIBE_REJECTED, failed.failureStage)
        assertEquals(103, failed.errorCode)
        assertTrue(failed.showRetryButton)
    }

    @Test
    fun subscribeErrorWhileReady_transitionsToFailedAndIgnoresStaleUuid() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "123456")
        sm.onQrBitmapResult(initial.sessionId, success = true)
        sm.onSubscribeResult(uuidA, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.READY, sm.state.phase)

        // Stale UUID error does not affect READY session
        val afterStale = sm.onSubscribeResult(uuidB, success = false, errorCode = 2000)
        assertEquals(TvQrLoginStateMachine.Phase.READY, afterStale.phase)
        assertTrue(afterStale.subscribeAcked)

        // Permanent server unsubscribe / subscribe error for active UUID fails READY session
        val failed = sm.onSubscribeResult(uuidA.lowercase(), success = false, errorCode = 2000)
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, failed.phase)
        assertFalse(failed.subscribeAcked)
        assertEquals(TvQrLoginStateMachine.FailureStage.SUBSCRIBE_REJECTED, failed.failureStage)
        assertEquals(2000, failed.errorCode)
        assertFalse(failed.showQrBitmap)
        assertTrue(failed.showRetryButton)
    }

    @Test
    fun serverUnsubscribed_transitionsReadyToConnectingAndIgnoresWrongUuidOrOtherPhases() {
        val sm = TvQrLoginStateMachine()

        // IDLE -> false
        assertFalse(sm.onServerUnsubscribed(uuidA))

        // CONNECTING -> false
        val initial = sm.startSession(uuidA, "123456")
        assertFalse(sm.onServerUnsubscribed(uuidA))

        // READY -> wrong UUID returns false
        sm.onQrBitmapResult(initial.sessionId, success = true)
        sm.onSubscribeResult(uuidA, success = true)
        assertFalse(sm.onServerUnsubscribed(uuidB))
        assertEquals(TvQrLoginStateMachine.Phase.READY, sm.state.phase)

        // READY -> matching UUID (case-insensitive) transitions to CONNECTING reconnect
        assertTrue(sm.onServerUnsubscribed(uuidA.lowercase()))
        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, sm.state.phase)
        assertFalse(sm.state.subscribeAcked)
        assertTrue(sm.state.bitmapReady)
        assertTrue(sm.state.isReconnect)
        assertFalse(sm.state.showQrBitmap)
        assertTrue(sm.state.showLoadingSpinner)

        // Calling again while already CONNECTING returns false
        assertFalse(sm.onServerUnsubscribed(uuidA))

        // Resubscribe ACK recovers straight back to READY
        val recovered = sm.onSubscribeResult(uuidA, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.READY, recovered.phase)
        assertTrue(recovered.subscribeAcked)
        assertFalse(recovered.isReconnect)
        assertTrue(recovered.showQrBitmap)

        // COMPLETING -> false
        sm.onSetupTvEvent("tv-setup-$uuidA")
        assertFalse(sm.onServerUnsubscribed(uuidA))
    }

    @Test
    fun qrBitmapFailure_transitionsToFailed() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "123456")
        sm.onSubscribeResult(uuidA, success = true)

        val failed = sm.onQrBitmapResult(initial.sessionId, success = false)
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, failed.phase)
        assertEquals(TvQrLoginStateMachine.FailureStage.QR_GENERATE_FAILED, failed.failureStage)
        assertFalse(failed.bitmapReady)
        assertFalse(failed.showQrBitmap)
        assertTrue(failed.showRetryButton)
    }

    @Test
    fun wsDisconnectWhileReady_returnsToConnectingAndRecoversOnReAck() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "123456")
        sm.onQrBitmapResult(initial.sessionId, success = true)
        sm.onSubscribeResult(uuidA, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.READY, sm.state.phase)

        val shouldRestartTimeout = sm.onWebSocketDisconnected()
        assertTrue(shouldRestartTimeout)
        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, sm.state.phase)
        assertFalse(sm.state.subscribeAcked)
        assertTrue(sm.state.bitmapReady)
        assertTrue(sm.state.isReconnect)
        assertFalse(sm.state.showQrBitmap)
        assertTrue(sm.state.showLoadingSpinner)

        // Disconnect again while already waiting for re-ACK does not re-trigger
        assertFalse(sm.onWebSocketDisconnected())

        // Re-ACK promotes straight back to READY because bitmap is still ready
        val recovered = sm.onSubscribeResult(uuidA, success = true)
        assertEquals(TvQrLoginStateMachine.Phase.READY, recovered.phase)
        assertTrue(recovered.subscribeAcked)
        assertFalse(recovered.isReconnect)
        assertTrue(recovered.showQrBitmap)
    }

    @Test
    fun wsMaxRetriesWhileConnecting_transitionsToFailed() {
        val sm = TvQrLoginStateMachine()
        sm.startSession(uuidA, "123456")

        val failed = sm.onWebSocketMaxRetries()
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, failed.phase)
        assertEquals(TvQrLoginStateMachine.FailureStage.WS_MAX_RETRIES, failed.failureStage)
        assertTrue(failed.showRetryButton)
    }

    @Test
    fun wsUnavailable_transitionsToFailed() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "123456")

        val failed = sm.onWebSocketUnavailable(initial.sessionId)
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, failed.phase)
        assertEquals(TvQrLoginStateMachine.FailureStage.WS_UNAVAILABLE, failed.failureStage)
        assertTrue(failed.showRetryButton)
    }

    @Test
    fun setupTvEvent_validatesUuidCaseInsensitivelyHidesQrAndDeduplicates() {
        val sm = TvQrLoginStateMachine()
        val initial = sm.startSession(uuidA, "987654")
        sm.onQrBitmapResult(initial.sessionId, success = true)
        sm.onSubscribeResult(uuidA, success = true)

        val action = sm.onSetupTvEvent("tv-setup-${uuidA.lowercase()}")
        assertEquals(
            TvQrLoginStateMachine.EventAction.StartTokenExchange(
                sessionId = initial.sessionId,
                uuid = uuidA,
                code = "987654"
            ),
            action
        )
        assertEquals(TvQrLoginStateMachine.Phase.COMPLETING, sm.state.phase)
        assertFalse(sm.state.showQrBitmap)
        assertTrue(sm.state.showLoadingSpinner)
        assertTrue(sm.state.showVerificationCode)

        // Duplicate event while COMPLETING is deduplicated
        val duplicate = sm.onSetupTvEvent("tv-setup-$uuidA")
        assertTrue(duplicate is TvQrLoginStateMachine.EventAction.Ignore)
        assertEquals("already_completing", (duplicate as TvQrLoginStateMachine.EventAction.Ignore).reason)
    }

    @Test
    fun setupTvEvent_rejectsWrongUuidInvalidChannelAndNonReadyPhases() {
        val sm = TvQrLoginStateMachine()

        // IDLE
        assertTrue(sm.onSetupTvEvent("tv-setup-$uuidA") is TvQrLoginStateMachine.EventAction.Ignore)

        // CONNECTING (not yet READY)
        val initial = sm.startSession(uuidA, "111222")
        assertTrue(sm.onSetupTvEvent("tv-setup-$uuidA") is TvQrLoginStateMachine.EventAction.Ignore)

        // Promote to READY
        sm.onQrBitmapResult(initial.sessionId, success = true)
        sm.onSubscribeResult(uuidA, success = true)

        // Invalid / null / mismatched channels
        val nullAction = sm.onSetupTvEvent(null)
        assertTrue(nullAction is TvQrLoginStateMachine.EventAction.Ignore)
        assertEquals("invalid_channel", (nullAction as TvQrLoginStateMachine.EventAction.Ignore).reason)

        val wrongPrefix = sm.onSetupTvEvent("channel.12345")
        assertTrue(wrongPrefix is TvQrLoginStateMachine.EventAction.Ignore)

        val mismatch = sm.onSetupTvEvent("tv-setup-$uuidB")
        assertTrue(mismatch is TvQrLoginStateMachine.EventAction.Ignore)
        assertEquals("uuid_mismatch", (mismatch as TvQrLoginStateMachine.EventAction.Ignore).reason)

        // Still READY after rejected events
        assertEquals(TvQrLoginStateMachine.Phase.READY, sm.state.phase)
    }

    @Test
    fun retryWithFreshUuid_invalidatesStaleSessionCallbacks() {
        val sm = TvQrLoginStateMachine()
        val first = sm.startSession(uuidA, "111111")
        sm.onSubscribeTimeout(first.sessionId)
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, sm.state.phase)

        val second = sm.startSession(uuidB, "222222")
        assertTrue(second.sessionId > first.sessionId)
        assertFalse(sm.isActiveSession(first.sessionId))
        assertTrue(sm.isActiveSession(second.sessionId))
        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, second.phase)

        // Stale callbacks from first session are ignored
        sm.onQrBitmapResult(first.sessionId, success = false)
        sm.onSubscribeResult(uuidA, success = true)
        sm.onSubscribeTimeout(first.sessionId)
        sm.onWebSocketUnavailable(first.sessionId)

        assertEquals(TvQrLoginStateMachine.Phase.CONNECTING, sm.state.phase)
        assertEquals(second.sessionId, sm.state.sessionId)
        assertFalse(sm.state.subscribeAcked)
        assertFalse(sm.state.bitmapReady)
    }

    @Test
    fun tokenExchangeFailed_recordsStageAndHttpCodeAndIgnoresStaleSession() {
        val sm = TvQrLoginStateMachine()
        val session = sm.startSession(uuidA, "123456")
        sm.onQrBitmapResult(session.sessionId, success = true)
        sm.onSubscribeResult(uuidA, success = true)
        val action = sm.onSetupTvEvent("tv-setup-$uuidA")
        assertTrue(action is TvQrLoginStateMachine.EventAction.StartTokenExchange)

        // Wrong sessionId ignored
        sm.onTokenExchangeFailed(
            sessionId = session.sessionId + 99L,
            stage = TvQrLoginStateMachine.FailureStage.TOKEN_EXCHANGE_HTTP,
            httpCode = 500
        )
        assertEquals(TvQrLoginStateMachine.Phase.COMPLETING, sm.state.phase)

        // Active session failure updates stage and HTTP code
        val failed = sm.onTokenExchangeFailed(
            sessionId = session.sessionId,
            stage = TvQrLoginStateMachine.FailureStage.USER_FETCH_HTTP,
            httpCode = 403
        )
        assertEquals(TvQrLoginStateMachine.Phase.FAILED, failed.phase)
        assertEquals(TvQrLoginStateMachine.FailureStage.USER_FETCH_HTTP, failed.failureStage)
        assertEquals(403, failed.errorCode)
        assertTrue(failed.showRetryButton)
        assertFalse(failed.showQrBitmap)
    }

    @Test
    fun shouldRestartOnResume_coversAllPhasesAndConnectionStates() {
        val sm = TvQrLoginStateMachine()

        // IDLE -> always restart
        assertTrue(sm.shouldRestartOnResume(isWsConnected = true, isTvSetupSubscribed = true))
        assertTrue(sm.shouldRestartOnResume(isWsConnected = false, isTvSetupSubscribed = false))

        // CONNECTING -> restart only if WS disconnected
        val s1 = sm.startSession(uuidA, "123456")
        assertFalse(sm.shouldRestartOnResume(isWsConnected = true, isTvSetupSubscribed = false))
        assertTrue(sm.shouldRestartOnResume(isWsConnected = false, isTvSetupSubscribed = false))

        // READY -> restart if WS disconnected or channel not subscribed
        sm.onQrBitmapResult(s1.sessionId, success = true)
        sm.onSubscribeResult(uuidA, success = true)
        assertFalse(sm.shouldRestartOnResume(isWsConnected = true, isTvSetupSubscribed = true))
        assertTrue(sm.shouldRestartOnResume(isWsConnected = true, isTvSetupSubscribed = false))
        assertTrue(sm.shouldRestartOnResume(isWsConnected = false, isTvSetupSubscribed = true))

        // COMPLETING -> never restart mid token-exchange
        sm.onSetupTvEvent("tv-setup-$uuidA")
        assertFalse(sm.shouldRestartOnResume(isWsConnected = false, isTvSetupSubscribed = false))

        // FAILED -> never auto-restart (user presses Retry)
        sm.onTokenExchangeFailed(s1.sessionId, TvQrLoginStateMachine.FailureStage.TOKEN_EXCHANGE_NETWORK)
        assertFalse(sm.shouldRestartOnResume(isWsConnected = false, isTvSetupSubscribed = false))
    }

    @Test
    fun shouldSuppressInfoOverlay_matchesLoginMatureAndDailyRewardOnly() {
        assertTrue(TvQrLoginStateMachine.shouldSuppressInfoOverlay("LOGIN"))
        assertTrue(TvQrLoginStateMachine.shouldSuppressInfoOverlay("MATURE_WARNING"))
        assertTrue(TvQrLoginStateMachine.shouldSuppressInfoOverlay("DAILY_REWARD"))

        assertFalse(TvQrLoginStateMachine.shouldSuppressInfoOverlay("NONE"))
        assertFalse(TvQrLoginStateMachine.shouldSuppressInfoOverlay("SIDEBAR"))
        assertFalse(TvQrLoginStateMachine.shouldSuppressInfoOverlay("SETTINGS"))
        assertFalse(TvQrLoginStateMachine.shouldSuppressInfoOverlay("login"))
    }

    @Test
    fun redactSensitivePath_sanitizesAuthEndpointsTvSetupChannelsAndStandaloneUuids() {
        assertEquals(
            "/api/tv/link/authenticate/[redacted]",
            TvQrLoginStateMachine.redactSensitivePath("/api/tv/link/authenticate/$uuidA")
        )
        assertEquals(
            "/api/tv/link/authenticate/[redacted]?foo=1",
            TvQrLoginStateMachine.redactSensitivePath("/api/tv/link/authenticate/opaque-token-123?foo=1")
        )
        assertEquals(
            "tv-setup-[redacted]",
            TvQrLoginStateMachine.redactSensitivePath("tv-setup-$uuidA")
        )
        assertEquals(
            "tv-setup-[redacted]",
            TvQrLoginStateMachine.redactSensitivePath("tv-setup-custom_id")
        )
        assertEquals(
            "/other/[redacted]/status",
            TvQrLoginStateMachine.redactSensitivePath("/other/${uuidA.lowercase()}/status")
        )
        assertEquals(
            "/api/v2/channels/xqc",
            TvQrLoginStateMachine.redactSensitivePath("/api/v2/channels/xqc")
        )
        assertEquals("", TvQrLoginStateMachine.redactSensitivePath(""))
    }

    @Test
    fun formatDisplayCode_formatsSixDigitsAndPreservesOtherLengths() {
        assertEquals("123 456", TvQrLoginStateMachine.formatDisplayCode("123456"))
        assertEquals("009 871", TvQrLoginStateMachine.formatDisplayCode(" 009871 "))
        assertEquals("12345", TvQrLoginStateMachine.formatDisplayCode("12345"))
        assertEquals("1234567", TvQrLoginStateMachine.formatDisplayCode("1234567"))
        assertEquals("", TvQrLoginStateMachine.formatDisplayCode("   "))
    }

    @Test
    fun extractTvSetupUuid_and_tvSetupChannel_roundTripAndRejectInvalid() {
        val channel = TvQrLoginStateMachine.tvSetupChannel(uuidA)
        assertEquals("tv-setup-$uuidA", channel)
        assertEquals(uuidA, TvQrLoginStateMachine.extractTvSetupUuid(channel))
        assertEquals(uuidA, TvQrLoginStateMachine.extractTvSetupUuid("TV-SETUP-$uuidA"))

        assertNull(TvQrLoginStateMachine.extractTvSetupUuid(null))
        assertNull(TvQrLoginStateMachine.extractTvSetupUuid(""))
        assertNull(TvQrLoginStateMachine.extractTvSetupUuid("tv-setup-"))
        assertNull(TvQrLoginStateMachine.extractTvSetupUuid("tv-setup-   "))
        assertNull(TvQrLoginStateMachine.extractTvSetupUuid("chatrooms.123.v2"))
    }

    @Test
    fun reset_clearsStateAndAdvancesNextSessionIdMonotonically() {
        val sm = TvQrLoginStateMachine()
        val first = sm.startSession(uuidA, "123456")
        assertTrue(sm.isActiveSession(first.sessionId))

        val resetState = sm.reset()
        assertEquals(TvQrLoginStateMachine.Phase.IDLE, resetState.phase)
        assertEquals(0L, resetState.sessionId)
        assertNull(resetState.uuid)
        assertFalse(sm.isActiveSession(first.sessionId))
        assertFalse(sm.isActiveSession(0L))

        val next = sm.startSession(uuidB, "654321")
        assertTrue(next.sessionId > first.sessionId)
    }
}

package dev.xacnio.kciktv.shared.ui.tv

import java.util.Locale

/**
 * Pure-Kotlin state machine and helper policies for Android TV QR pairing login.
 *
 * Gates QR visibility on both Centrifugo `tv-setup-<uuid>` subscribe ACK and QR bitmap
 * generation, deduplicates `SetupTvEvent` handling, invalidates stale sessions on retry/reset,
 * guards info overlays while modal menus are visible, and redacts sensitive identifiers in logs.
 */
class TvQrLoginStateMachine {

    companion object {
        const val SUBSCRIBE_ACK_TIMEOUT_MS: Long = 10_000L
        const val TV_SETUP_CHANNEL_PREFIX: String = "tv-setup-"

        private val TV_AUTH_PATH_REGEX =
            Regex("(/api/tv/link/authenticate/)[^/?#\\s]+", RegexOption.IGNORE_CASE)
        private val TV_SETUP_CHANNEL_REGEX =
            Regex("(tv-setup-)[A-Za-z0-9_-]+", RegexOption.IGNORE_CASE)
        private val UUID_REGEX =
            Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        fun tvSetupChannel(uuid: String): String = "$TV_SETUP_CHANNEL_PREFIX$uuid"

        fun extractTvSetupUuid(channel: String?): String? {
            if (channel.isNullOrBlank()) return null
            if (!channel.startsWith(TV_SETUP_CHANNEL_PREFIX, ignoreCase = true)) return null
            return channel.substring(TV_SETUP_CHANNEL_PREFIX.length).trim().takeIf { it.isNotEmpty() }
        }

        fun formatDisplayCode(code: String): String {
            val trimmed = code.trim()
            return if (trimmed.length == 6) {
                "${trimmed.substring(0, 3)} ${trimmed.substring(3)}"
            } else {
                trimmed
            }
        }

        fun shouldSuppressInfoOverlay(activeMenuName: String): Boolean =
            activeMenuName == "LOGIN" ||
                activeMenuName == "MATURE_WARNING" ||
                activeMenuName == "DAILY_REWARD"

        fun redactSensitivePath(path: String): String {
            if (path.isEmpty()) return path
            val authRedacted = TV_AUTH_PATH_REGEX.replace(path, "$1[redacted]")
            val channelRedacted = TV_SETUP_CHANNEL_REGEX.replace(authRedacted, "$1[redacted]")
            return UUID_REGEX.replace(channelRedacted, "[redacted]")
        }
    }

    enum class Phase {
        IDLE,
        CONNECTING,
        READY,
        COMPLETING,
        FAILED
    }

    enum class FailureStage {
        WS_UNAVAILABLE,
        WS_MAX_RETRIES,
        SUBSCRIBE_TIMEOUT,
        SUBSCRIBE_REJECTED,
        QR_GENERATE_FAILED,
        TOKEN_EXCHANGE_HTTP,
        TOKEN_EXCHANGE_NETWORK,
        TOKEN_MISSING,
        USER_FETCH_HTTP,
        USER_FETCH_NETWORK
    }

    data class State(
        val phase: Phase = Phase.IDLE,
        val sessionId: Long = 0L,
        val uuid: String? = null,
        val code: String? = null,
        val subscribeAcked: Boolean = false,
        val bitmapReady: Boolean = false,
        val isReconnect: Boolean = false,
        val failureStage: FailureStage? = null,
        val errorCode: Int? = null
    ) {
        val showQrBitmap: Boolean
            get() = phase == Phase.READY

        val showLoadingSpinner: Boolean
            get() = phase == Phase.CONNECTING || phase == Phase.COMPLETING

        val showRetryButton: Boolean
            get() = phase == Phase.FAILED

        val showVerificationCode: Boolean
            get() = phase == Phase.READY || phase == Phase.COMPLETING
    }

    sealed class EventAction {
        data class StartTokenExchange(
            val sessionId: Long,
            val uuid: String,
            val code: String
        ) : EventAction()

        data class Ignore(val reason: String) : EventAction()
    }

    var state: State = State()
        private set

    private var nextSessionId: Long = 0L

    fun isActiveSession(sessionId: Long): Boolean =
        sessionId > 0L && state.sessionId == sessionId && state.phase != Phase.IDLE

    fun startSession(uuid: String, code: String): State {
        val id = ++nextSessionId
        state = State(
            phase = Phase.CONNECTING,
            sessionId = id,
            uuid = uuid,
            code = code,
            subscribeAcked = false,
            bitmapReady = false,
            isReconnect = false,
            failureStage = null,
            errorCode = null
        )
        return state
    }

    fun onQrBitmapResult(sessionId: Long, success: Boolean): State {
        if (state.sessionId != sessionId) return state
        if (state.phase != Phase.CONNECTING && state.phase != Phase.READY) return state

        if (!success) {
            state = state.copy(
                phase = Phase.FAILED,
                bitmapReady = false,
                failureStage = FailureStage.QR_GENERATE_FAILED,
                errorCode = null
            )
            return state
        }

        val nextPhase = if (state.subscribeAcked) Phase.READY else Phase.CONNECTING
        state = state.copy(
            phase = nextPhase,
            bitmapReady = true,
            isReconnect = if (nextPhase == Phase.READY) false else state.isReconnect
        )
        return state
    }

    fun onSubscribeResult(uuid: String, success: Boolean, errorCode: Int? = null): State {
        val activeUuid = state.uuid ?: return state
        if (!activeUuid.equals(uuid, ignoreCase = true)) return state

        if (success) {
            if (state.phase != Phase.CONNECTING) return state
            val nextPhase = if (state.bitmapReady) Phase.READY else Phase.CONNECTING
            state = state.copy(
                phase = nextPhase,
                subscribeAcked = true,
                isReconnect = if (nextPhase == Phase.READY) false else state.isReconnect,
                failureStage = null,
                errorCode = null
            )
        } else {
            if (state.phase != Phase.CONNECTING && state.phase != Phase.READY) return state
            state = state.copy(
                phase = Phase.FAILED,
                subscribeAcked = false,
                failureStage = FailureStage.SUBSCRIBE_REJECTED,
                errorCode = errorCode
            )
        }
        return state
    }

    fun onServerUnsubscribed(uuid: String): Boolean {
        val activeUuid = state.uuid ?: return false
        if (!activeUuid.equals(uuid, ignoreCase = true)) return false
        if (state.phase == Phase.READY) {
            state = state.copy(
                phase = Phase.CONNECTING,
                subscribeAcked = false,
                isReconnect = true
            )
            return true
        }
        return false
    }

    fun onSubscribeTimeout(sessionId: Long): State {
        if (state.sessionId != sessionId) return state
        if (state.phase == Phase.CONNECTING && !state.subscribeAcked) {
            state = state.copy(
                phase = Phase.FAILED,
                failureStage = FailureStage.SUBSCRIBE_TIMEOUT,
                errorCode = null
            )
        }
        return state
    }

    fun onWebSocketDisconnected(): Boolean {
        if (state.phase == Phase.READY) {
            state = state.copy(
                phase = Phase.CONNECTING,
                subscribeAcked = false,
                isReconnect = true
            )
            return true
        }
        if (state.phase == Phase.CONNECTING && state.subscribeAcked) {
            state = state.copy(
                subscribeAcked = false,
                isReconnect = true
            )
            return true
        }
        return false
    }

    fun onWebSocketMaxRetries(): State {
        if (state.phase == Phase.CONNECTING) {
            state = state.copy(
                phase = Phase.FAILED,
                subscribeAcked = false,
                failureStage = FailureStage.WS_MAX_RETRIES,
                errorCode = null
            )
        }
        return state
    }

    fun onWebSocketUnavailable(sessionId: Long): State {
        if (state.sessionId != sessionId) return state
        if (state.phase == Phase.CONNECTING) {
            state = state.copy(
                phase = Phase.FAILED,
                subscribeAcked = false,
                failureStage = FailureStage.WS_UNAVAILABLE,
                errorCode = null
            )
        }
        return state
    }

    fun onSetupTvEvent(channel: String?): EventAction {
        if (state.phase == Phase.COMPLETING) {
            return EventAction.Ignore("already_completing")
        }
        if (state.phase != Phase.READY) {
            return EventAction.Ignore("not_ready:${state.phase.name.lowercase(Locale.ROOT)}")
        }
        val activeUuid = state.uuid
        val activeCode = state.code
        if (activeUuid.isNullOrBlank() || activeCode.isNullOrBlank()) {
            return EventAction.Ignore("missing_session_credentials")
        }
        val eventUuid = extractTvSetupUuid(channel)
            ?: return EventAction.Ignore("invalid_channel")
        if (!eventUuid.equals(activeUuid, ignoreCase = true)) {
            return EventAction.Ignore("uuid_mismatch")
        }

        state = state.copy(phase = Phase.COMPLETING)
        return EventAction.StartTokenExchange(
            sessionId = state.sessionId,
            uuid = activeUuid,
            code = activeCode
        )
    }

    fun onTokenExchangeFailed(
        sessionId: Long,
        stage: FailureStage,
        httpCode: Int? = null
    ): State {
        if (state.sessionId != sessionId) return state
        if (state.phase != Phase.COMPLETING) return state
        state = state.copy(
            phase = Phase.FAILED,
            failureStage = stage,
            errorCode = httpCode
        )
        return state
    }

    fun shouldRestartOnResume(isWsConnected: Boolean, isTvSetupSubscribed: Boolean): Boolean =
        when (state.phase) {
            Phase.COMPLETING -> false
            Phase.FAILED -> false
            Phase.IDLE -> true
            Phase.READY -> !isWsConnected || !isTvSetupSubscribed
            Phase.CONNECTING -> !isWsConnected
        }

    fun reset(): State {
        state = State()
        return state
    }
}

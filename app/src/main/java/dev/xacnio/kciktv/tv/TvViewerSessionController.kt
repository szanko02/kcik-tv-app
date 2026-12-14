package dev.xacnio.kciktv.tv

import android.util.Log
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.chat.KickViewerWebSocket
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.shared.ui.tv.TvViewerSessionPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * Manages the Android TV viewer watch-time WebSocket lifecycle ([KickViewerWebSocket])
 * with generation gating, session deduplication, direct OkHttp token fetching,
 * optional WebView fallback on HTTP 403/429, and automatic reconnect token refresh.
 */
class TvViewerSessionController(
    private val repository: ChannelRepository,
    private val prefs: AppPreferences,
    private val scope: CoroutineScope,
    private val webViewTokenFallback: (suspend () -> String?)? = null
) {
    private companion object {
        const val TAG = "TvViewerSessionCtrl"
    }

    private data class SessionKey(
        val channelId: Long,
        val livestreamId: Long,
        val authToken: String?
    )

    private val stateLock = Any()
    private var generation: Long = 0L
    private var isReleased: Boolean = false
    private var connectedKey: SessionKey? = null
    private var pendingKey: SessionKey? = null
    private var connectJob: Job? = null
    private var reconnectTokenJob: Job? = null
    private var viewerWebSocket: KickViewerWebSocket? = null

    var onConnectionStateChanged: ((isConnected: Boolean, isFirstConnection: Boolean) -> Unit)? = null

    /**
     * Evaluates [TvViewerSessionPolicy.resolveSessionAction] and connects, updates, deduplicates,
     * or disconnects the viewer watch-time WebSocket accordingly.
     */
    fun connectOrUpdate(
        isActivityStarted: Boolean,
        isPipMode: Boolean,
        isBackgroundAudioEnabled: Boolean,
        isVodPlaybackActive: Boolean,
        isMatureWarningVisible: Boolean,
        isChannelLive: Boolean,
        channelId: Long?,
        livestreamId: Long?,
        authToken: String? = prefs.authToken
    ) {
        val action = TvViewerSessionPolicy.resolveSessionAction(
            isActivityStarted = isActivityStarted,
            isPipMode = isPipMode,
            isBackgroundAudioEnabled = isBackgroundAudioEnabled,
            isVodPlaybackActive = isVodPlaybackActive,
            isMatureWarningVisible = isMatureWarningVisible,
            isChannelLive = isChannelLive,
            channelId = channelId,
            livestreamId = livestreamId,
            authToken = authToken
        )

        when (action) {
            is TvViewerSessionPolicy.SessionAction.Disconnect -> disconnect()
            is TvViewerSessionPolicy.SessionAction.Connect -> startOrDeduplicateConnect(action)
        }
    }

    private fun startOrDeduplicateConnect(action: TvViewerSessionPolicy.SessionAction.Connect) {
        val targetKey = SessionKey(action.channelId, action.livestreamId, action.authToken)
        val gen: Long
        val existingSocket: KickViewerWebSocket?

        synchronized(stateLock) {
            if (isReleased) return
            if (targetKey == connectedKey || targetKey == pendingKey) {
                return
            }
            gen = ++generation
            connectJob?.cancel()
            connectJob = null
            reconnectTokenJob?.cancel()
            reconnectTokenJob = null
            connectedKey = null
            pendingKey = targetKey
            existingSocket = viewerWebSocket
        }

        existingSocket?.disconnect()

        val job = scope.launch {
            try {
                val viewerToken = fetchViewerToken(action.authToken)
                if (viewerToken == null) {
                    synchronized(stateLock) {
                        if (generation == gen && pendingKey == targetKey) {
                            pendingKey = null
                        }
                    }
                    Log.w(TAG, "Failed to obtain viewer token for channelId=${action.channelId}")
                    return@launch
                }

                withContext(Dispatchers.Main.immediate) {
                    val ws = synchronized(stateLock) {
                        if (isReleased || generation != gen) return@withContext
                        pendingKey = null
                        connectedKey = targetKey
                        getOrCreateWebSocketLocked()
                    }
                    Log.d(
                        TAG,
                        "Connecting viewer WS (gen=$gen, channelId=${action.channelId}, livestreamId=${action.livestreamId})"
                    )
                    ws.connect(
                        token = viewerToken,
                        channelId = action.channelId.toString(),
                        livestreamId = action.livestreamId.toString()
                    )
                }
            } catch (e: CancellationException) {
                synchronized(stateLock) {
                    if (pendingKey == targetKey && generation == gen) {
                        pendingKey = null
                    }
                }
                throw e
            } catch (e: Exception) {
                synchronized(stateLock) {
                    if (pendingKey == targetKey && generation == gen) {
                        pendingKey = null
                    }
                }
                Log.e(TAG, "Unexpected error starting viewer session", e)
            }
        }

        synchronized(stateLock) {
            if (generation == gen && !isReleased) {
                connectJob = job
            } else {
                job.cancel()
            }
        }
    }

    /**
     * Intentionally disconnects any active viewer WebSocket and cancels pending token fetches.
     */
    fun disconnect() {
        val socketToClose: KickViewerWebSocket?
        val jobToCancel: Job?
        val reconnectToCancel: Job?

        synchronized(stateLock) {
            generation++
            jobToCancel = connectJob
            connectJob = null
            reconnectToCancel = reconnectTokenJob
            reconnectTokenJob = null
            pendingKey = null
            connectedKey = null
            socketToClose = viewerWebSocket
        }

        jobToCancel?.cancel()
        reconnectToCancel?.cancel()
        socketToClose?.disconnect()
    }

    /**
     * Permanently tears down the controller and underlying WebSocket. Call from Activity `onDestroy`.
     */
    fun release() {
        val socketToRelease: KickViewerWebSocket?
        val jobToCancel: Job?
        val reconnectToCancel: Job?

        synchronized(stateLock) {
            if (isReleased) return
            isReleased = true
            generation++
            jobToCancel = connectJob
            connectJob = null
            reconnectToCancel = reconnectTokenJob
            reconnectTokenJob = null
            pendingKey = null
            connectedKey = null
            socketToRelease = viewerWebSocket
            viewerWebSocket = null
        }

        jobToCancel?.cancel()
        reconnectToCancel?.cancel()
        socketToRelease?.onConnectionStateChanged = null
        socketToRelease?.onTokenRequest = null
        socketToRelease?.disconnect()
        onConnectionStateChanged = null
    }

    private fun getOrCreateWebSocketLocked(): KickViewerWebSocket {
        viewerWebSocket?.let { return it }
        return KickViewerWebSocket(RetrofitClient.okHttpClient).apply {
            onConnectionStateChanged = { connected, isFirst ->
                this@TvViewerSessionController.onConnectionStateChanged?.invoke(connected, isFirst)
            }
            onTokenRequest = { _, _, callback ->
                handleReconnectTokenRequest(callback)
            }
        }.also { viewerWebSocket = it }
    }

    private fun handleReconnectTokenRequest(callback: (String?) -> Unit) {
        val expectedGen: Long
        val authToken: String?
        synchronized(stateLock) {
            if (isReleased) {
                callback(null)
                return
            }
            expectedGen = generation
            authToken = connectedKey?.authToken ?: prefs.authToken?.trim()?.takeIf { it.isNotEmpty() }
            reconnectTokenJob?.cancel()
        }

        val job = scope.launch {
            var delivered = false
            try {
                val freshToken = fetchViewerToken(authToken)
                val stillValid = synchronized(stateLock) { !isReleased && generation == expectedGen }
                delivered = true
                callback(if (stillValid) freshToken else null)
            } catch (e: CancellationException) {
                if (!delivered) {
                    callback(null)
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to refresh viewer token on reconnect", e)
                if (!delivered) {
                    callback(null)
                }
            }
        }

        synchronized(stateLock) {
            if (!isReleased && generation == expectedGen) {
                reconnectTokenJob = job
            } else {
                job.cancel()
            }
        }
    }

    private suspend fun fetchViewerToken(authToken: String?): String? {
        val normalizedToken = authToken?.trim()?.takeIf { it.isNotEmpty() }
        val directResult = repository.getViewerToken(normalizedToken)
        if (directResult.isSuccess) {
            return directResult.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        }

        val failure = directResult.exceptionOrNull()
        val httpCode = (failure as? HttpException)?.code()
        val isLoggedIn = normalizedToken != null
        if (TvViewerSessionPolicy.shouldUseWebViewTokenFallback(httpCode, isLoggedIn) && webViewTokenFallback != null) {
            Log.w(TAG, "Direct viewer token returned HTTP $httpCode; trying WebView fallback")
            return try {
                webViewTokenFallback.invoke()?.trim()?.takeIf { it.isNotEmpty() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "WebView viewer token fallback failed", e)
                null
            }
        }

        return null
    }
}

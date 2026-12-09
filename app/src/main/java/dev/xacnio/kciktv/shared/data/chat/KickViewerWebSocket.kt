/**
 * File: KickViewerWebSocket.kt
 *
 * Description: Implementation of Kick Viewer Web Socket functionality.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.data.chat

import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class KickViewerWebSocket(client: OkHttpClient) {
    // Build a WebSocket-optimised client: no read timeout (server may be silent for long periods)
    // and a 30s OkHttp-level ping to satisfy both sides and reset the TCP idle timer.
    private val wsClient = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    @Volatile private var webSocket: WebSocket? = null
    private val TAG = "KickViewerWS"
    @Volatile private var pingRunnable: Runnable? = null
    @Volatile private var handshakeRunnable: Runnable? = null
    @Volatile private var watchEventRunnable: Runnable? = null
    
    // Store connection parameters for reconnection
    @Volatile private var currentToken: String? = null
    @Volatile private var currentChannelId: String? = null
    @Volatile private var currentLivestreamId: String? = null
    
    // Auto-reconnect state
    private val shouldReconnect = AtomicBoolean(true)
    @Volatile private var reconnectAttempt = 0
    // No max limit for viewer websocket - keep retrying forever
    private val baseReconnectDelayMs = 1000L
    private val maxReconnectDelayMs = 8000L
    private val reconnectHandler = Handler(Looper.getMainLooper())
    private var reconnectRunnable: Runnable? = null
    @Volatile private var isConnected = false
    @Volatile private var hasEverConnected = false  // Track if we've ever successfully connected
    private var wasDisconnectedAfterConnect = false  // Track if we disconnected after initial connection
    
    // Connection state callback - (isConnected, isFirstConnection)
    var onConnectionStateChanged: ((Boolean, Boolean) -> Unit)? = null
    
    // Token refresh callback - called before each reconnect to get fresh token
    var onTokenRequest: ((channelId: String, livestreamId: String?, callback: (String?) -> Unit) -> Unit)? = null

    interface ViewerWebSocketListener {
        fun onEvent(event: String, data: String)
    }

    private var listener: ViewerWebSocketListener? = null

    fun setListener(listener: ViewerWebSocketListener) {
        this.listener = listener
    }

    fun connect(token: String, channelId: String, livestreamId: String?) {
        // Store parameters for reconnection
        currentToken = token
        currentChannelId = channelId
        currentLivestreamId = livestreamId
        
        shouldReconnect.set(true)
        cancelReconnect()
        
        disconnect(intentional = false) // Close existing if any, but allow reconnects
        
        val encodedToken = java.net.URLEncoder.encode(token, "UTF-8")
        val request = Request.Builder()
             // Note: Added pusher protocol query param which is standard for Kick
            .url("wss://websockets.kick.com/viewer/v1/connect?token=$encodedToken")
            .build()
            
        webSocket = wsClient.newWebSocket(request, object : WebSocketListener() {

    override fun onOpen(webSocket: WebSocket, response: Response) {
        if (webSocket !== this@KickViewerWebSocket.webSocket) return
        Log.d(TAG, "Viewer WS Connected")
        val isFirstConnect = !hasEverConnected
        isConnected = true
        reconnectAttempt = 0 // Reset on successful connect
        
        onConnectionStateChanged?.invoke(true, isFirstConnect)
        hasEverConnected = true
        
        startHandshakeLoop(channelId)
        if (livestreamId != null) {
            startWatchEventLoop(channelId, livestreamId)
        }
        startPing()
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (webSocket !== this@KickViewerWebSocket.webSocket) return
        try {
            val json = JSONObject(text)
            val event = json.optString("event")
            val data = json.optString("data")
            if (event.isNotEmpty()) {
                listener?.onEvent(event, data)
            }
        } catch (e: Exception) {
            // Log.e(TAG, "Error parsing WS message", e)
        }
    }
    
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        if (webSocket !== this@KickViewerWebSocket.webSocket) return
        Log.e(TAG, "Viewer WS Failed", t)
        isConnected = false
        stopPing()
        stopHandshakeLoop()
        stopWatchEventLoop()
        
        // Notify disconnection
        onConnectionStateChanged?.invoke(false, false)
        
        scheduleReconnect()
    }
    
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        if (webSocket !== this@KickViewerWebSocket.webSocket) return
         stopPing()
         stopHandshakeLoop()
         stopWatchEventLoop()
    }
    
    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        if (webSocket !== this@KickViewerWebSocket.webSocket) return
        Log.d(TAG, "Viewer WS Closed: $reason")
        isConnected = false
        stopPing()
        stopHandshakeLoop()
        stopWatchEventLoop()
        
        // Notify disconnection
        onConnectionStateChanged?.invoke(false, false)
        
        scheduleReconnect()
    }
        })
    }
    
    /**
     * Schedule a reconnection attempt with exponential backoff
     * Unlike chat websocket, viewer websocket has no max retry limit
     */
    private fun scheduleReconnect() {
        if (!shouldReconnect.get()) {
            Log.d(TAG, "Reconnect disabled, not scheduling")
            return
        }
        
        // Can't reconnect without stored parameters
        val channelId = currentChannelId
        if (channelId == null) {
            Log.w(TAG, "Cannot reconnect: missing channelId")
            return
        }
        
        // Cap the attempt counter to prevent overflow, but don't limit retries
        val effectiveAttempt = minOf(reconnectAttempt, 10)
        val delay = minOf(baseReconnectDelayMs * (1 shl effectiveAttempt), maxReconnectDelayMs)
        reconnectAttempt++
        
        Log.d(TAG, "Scheduling reconnect attempt $reconnectAttempt in ${delay}ms")
        
        reconnectRunnable = Runnable {
            if (shouldReconnect.get() && !isConnected) {
                Log.d(TAG, "Attempting viewer WS reconnect (attempt $reconnectAttempt)")
                
                // If token request callback is set, get fresh token before reconnecting
                val tokenCallback = onTokenRequest
                if (tokenCallback != null) {
                    tokenCallback(channelId, currentLivestreamId) { newToken ->
                        if (newToken != null && shouldReconnect.get() && !isConnected) {
                            currentToken = newToken
                            connect(newToken, channelId, currentLivestreamId)
                        } else if (newToken == null) {
                            Log.w(TAG, "Token refresh failed, scheduling another retry")
                            scheduleReconnect()
                        }
                    }
                } else {
                    // Fallback: use stored token (not recommended)
                    val token = currentToken
                    if (token != null) {
                        connect(token, channelId, currentLivestreamId)
                    } else {
                        Log.w(TAG, "No token available for reconnect")
                    }
                }
            }
        }
        reconnectHandler.postDelayed(reconnectRunnable!!, delay)
    }
    
    /**
     * Cancel any pending reconnect
     */
    private fun cancelReconnect() {
        reconnectRunnable?.let { reconnectHandler.removeCallbacks(it) }
        reconnectRunnable = null
    }
    
    private fun startHandshakeLoop(channelId: String) {
        stopHandshakeLoop()
        val runnable = object : Runnable {
            override fun run() {
                if (!isConnected) return
                sendHandshake(channelId)
                reconnectHandler.postDelayed(this, 15000L)
            }
        }
        handshakeRunnable = runnable
        reconnectHandler.post(runnable)
    }
    
    private fun stopHandshakeLoop() {
        handshakeRunnable?.let { reconnectHandler.removeCallbacks(it) }
        handshakeRunnable = null
    }
    
    private fun sendHandshake(channelId: String) {
        try {
            val json = JSONObject()
            json.put("type", "channel_handshake")
            val data = JSONObject()
            val message = JSONObject()
            message.put("channelId", channelId)
            data.put("message", message)
            json.put("data", data)
            
            webSocket?.send(json.toString())
            Log.d(TAG, "Handshake sent for channel: $channelId")
        } catch (e: Exception) {
            Log.e(TAG, "Error creating handshake", e)
        }
    }
    
    private fun startWatchEventLoop(channelId: String, livestreamId: String) {
        stopWatchEventLoop()
        val runnable = object : Runnable {
            override fun run() {
                if (!isConnected) return
                sendWatchEvent(channelId, livestreamId)
                reconnectHandler.postDelayed(this, 120000L)
            }
        }
        watchEventRunnable = runnable
        reconnectHandler.post(runnable)
    }
    
    private fun stopWatchEventLoop() {
        watchEventRunnable?.let { reconnectHandler.removeCallbacks(it) }
        watchEventRunnable = null
    }
    
    private fun sendWatchEvent(channelId: String, livestreamId: String) {
        try {
            val json = JSONObject()
            json.put("type", "user_event")
            val data = JSONObject()
            val message = JSONObject()
            message.put("name", "tracking.user.watch.livestream")
            // Try to parse as Long, otherwise use String
            val cId = channelId.toLongOrNull()
            if (cId != null) message.put("channel_id", cId) else message.put("channel_id", channelId)
            
            val lsId = livestreamId.toLongOrNull()
            if (lsId != null) message.put("livestream_id", lsId) else message.put("livestream_id", livestreamId)
            
            data.put("message", message)
            json.put("data", data)
            
            webSocket?.send(json.toString())
            Log.d(TAG, "Watch event sent for livestream: $livestreamId")
        } catch (e: Exception) {
            Log.e(TAG, "Error sending watch event", e)
        }
    }
    
    private fun startPing() {
        // OkHttp-level pingInterval(30s) on wsClient already keeps the TCP connection alive.
        // Application-level ping frames are redundant but harmless; we keep the runnable as a
        // belt-and-suspenders fallback in case the server expects Kick-specific ping JSON.
        stopPing()
        val runnable = object : Runnable {
            override fun run() {
                if (!isConnected) return
                try {
                    val json = JSONObject()
                    json.put("type", "ping")
                    webSocket?.send(json.toString())
                } catch (e: Exception) {
                    // Ignore
                }
                reconnectHandler.postDelayed(this, 30000L)
            }
        }
        pingRunnable = runnable
        reconnectHandler.postDelayed(runnable, 30000L)
    }

    private fun stopPing() {
        pingRunnable?.let { reconnectHandler.removeCallbacks(it) }
        pingRunnable = null
    }

    /**
     * Disconnect with intentional flag to control auto-reconnect behavior
     */
    private fun disconnect(intentional: Boolean) {
        if (intentional) {
            shouldReconnect.set(false)
            cancelReconnect()
            currentToken = null
            currentChannelId = null
            currentLivestreamId = null
        }
        
        stopPing()
        stopHandshakeLoop()
        stopWatchEventLoop()
        if (intentional) {
            reconnectHandler.removeCallbacksAndMessages(null)
        }
        webSocket?.close(1000, "Disconnecting")
        webSocket = null
        isConnected = false
    }

    /**
     * Public disconnect - intentional, disables auto-reconnect
     */
    fun disconnect() {
        disconnect(intentional = true)
    }
}

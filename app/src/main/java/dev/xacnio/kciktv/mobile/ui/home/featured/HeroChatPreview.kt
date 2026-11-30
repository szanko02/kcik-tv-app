package dev.xacnio.kciktv.mobile.ui.home.featured

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.xacnio.kciktv.shared.data.chat.KcikChatWebSocket
import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class HeroChatPreview(
    private val context: Context,
    private val container: FrameLayout,
    private val isCompact: Boolean,

    private val fetchHistory: (suspend (Long) -> List<ChatMessage>)? = null,
) {
    private val TAG = "HeroChatPreview"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val maxMessages = if (isCompact) 20 else 50

    private val adapter = MiniChatAdapter(isCompact, ThemeEngine.resolve(context))

    private val pendingLock = Any()
    private val pendingMessages = ArrayDeque<ChatMessage>()
    private var flushScheduled = false
    private val flushRunnable = Runnable { flushPendingMessages() }

    private val recyclerView: RecyclerView = RecyclerView(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        layoutManager = LinearLayoutManager(context).apply {
            stackFromEnd = true
        }
        adapter = this@HeroChatPreview.adapter
        isNestedScrollingEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    private var webSocket: KcikChatWebSocket? = null
    private var currentChatroomId: Long? = null
    private var currentChannelId: Long? = null
    private var isPaused = false

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var historyJob: Job? = null

    init {
        container.addView(recyclerView)
    }

    fun switchTo(chatroomId: Long?, channelId: Long?, force: Boolean = false) {
        if (chatroomId == null) return
        if (!force && chatroomId == currentChatroomId) return
        currentChatroomId = chatroomId
        currentChannelId = channelId
        disconnect()
        adapter.clear()
        recyclerView.alpha = 0f
        if (!isPaused) {
            connect(chatroomId, channelId)
        }
    }

    fun pause() {
        isPaused = true
        disconnect()
    }

    fun resume() {
        isPaused = false
        val id = currentChatroomId ?: return
        if (webSocket == null) {
            connect(id, currentChannelId)
        }
    }

    fun reconnect() {
        isPaused = false
        val chatroomId = currentChatroomId ?: return
        val channelId = currentChannelId
        disconnect()
        adapter.clear()
        recyclerView.alpha = 0f
        connect(chatroomId, channelId)
    }

    fun refreshTheme() {
        adapter.updateTheme(ThemeEngine.resolve(context))
    }

    fun release() {
        disconnect()
        scope.cancel()
        container.removeView(recyclerView)
    }

    private fun connect(chatroomId: Long, channelId: Long?) {

        historyJob?.cancel()
        if (channelId != null && fetchHistory != null) {
            historyJob = scope.launch {
                val msgs = try { fetchHistory.invoke(channelId) } catch (_: Exception) { emptyList() }
                if (msgs.isNotEmpty()) {
                    mainHandler.post {
                        adapter.appendBatch(msgs, maxMessages)
                        if (adapter.itemCount > 0) {
                            recyclerView.scrollToPosition(adapter.itemCount - 1)
                        }
                        recyclerView.animate().alpha(1f).setDuration(400).start()
                    }
                } else {
                    mainHandler.post {
                        recyclerView.animate().alpha(1f).setDuration(400).start()
                    }
                }
            }
        } else {
            mainHandler.post {
                recyclerView.animate().alpha(1f).setDuration(400).start()
            }
        }

        webSocket = KcikChatWebSocket(
            context = context,
            onMessageReceived = { msg ->
                enqueueMessage(msg)
            },
            onConnectionStateChanged = { connected ->
                if (connected) {
                    webSocket?.subscribeToChat(chatroomId)
                }
            }
        )
        webSocket?.connect()
        Log.d(TAG, "Connecting to chatroom $chatroomId (channelId=$channelId)")
    }

    private fun disconnect() {
        historyJob?.cancel()
        historyJob = null
        mainHandler.removeCallbacks(flushRunnable)
        synchronized(pendingLock) {
            pendingMessages.clear()
            flushScheduled = false
        }
        try { webSocket?.disconnect() } catch (_: Exception) {}
        webSocket = null
    }

    private fun enqueueMessage(msg: ChatMessage) {
        var shouldSchedule = false
        synchronized(pendingLock) {
            pendingMessages.addLast(msg)
            while (pendingMessages.size > maxMessages) {
                pendingMessages.removeFirst()
            }
            if (!flushScheduled) {
                flushScheduled = true
                shouldSchedule = true
            }
        }
        if (shouldSchedule) {
            mainHandler.postDelayed(flushRunnable, FLUSH_INTERVAL_MS)
        }
    }

    private fun flushPendingMessages() {
        val batch: List<ChatMessage>
        synchronized(pendingLock) {
            flushScheduled = false
            if (pendingMessages.isEmpty()) return
            batch = ArrayList(pendingMessages)
            pendingMessages.clear()
        }
        if (isPaused) return
        adapter.appendBatch(batch, maxMessages)
        if (adapter.itemCount > 0) {
            recyclerView.scrollToPosition(adapter.itemCount - 1)
        }
    }

    companion object {
        private const val FLUSH_INTERVAL_MS = 300L
    }
}

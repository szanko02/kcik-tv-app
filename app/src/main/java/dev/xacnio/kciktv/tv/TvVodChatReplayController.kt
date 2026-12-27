/**
 * File: TvVodChatReplayController.kt
 *
 * Description: Android TV VOD chat replay controller. Coordinates anchor resolution
 * (parallel Kick getChatInfo + 5s-timeout OkHttp HLS #EXT-X-PROGRAM-DATE-TIME probe with
 * metadata fallback), bounded VodChatReplayBuffer ticking on the Main thread, and IO
 * 5-second history page fetching. Never falls back to live Pusher chat.
 *
 * Threading:
 * - All public entry points and ALL VodChatReplayBuffer mutations run on the Main thread
 *   (or [mainDispatcher] in unit tests).
 * - Network calls (`getChatInfo`, HLS `.m3u8` probe, `getChatHistoryForVod`) run strictly
 *   on [ioDispatcher] (`Dispatchers.IO`).
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.tv

import android.util.Log
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.data.model.ListChannelVideo
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.shared.ui.adapter.ChatAdapter
import dev.xacnio.kciktv.shared.ui.chat.VodChatReplayBuffer
import dev.xacnio.kciktv.shared.ui.tv.TvVodChatPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

class TvVodChatReplayController internal constructor(
    private val scope: CoroutineScope,
    private val dataSource: DataSource,
    private val chatSink: ChatSink,
    private val playerSnapshotProvider: () -> PlayerSnapshot?,
    private val hasPendingInitialSeekProvider: () -> Boolean,
    private val isPausedProvider: () -> Boolean,
    private val onHeaderStateChanged: (HeaderState) -> Unit,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val randomUnit: () -> Double = { Math.random() },
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val autoScheduleTicker: Boolean = true,
    private val logger: (String) -> Unit = { msg -> runCatching { Log.d(TAG, msg) } },
    private val messageFilter: (List<ChatMessage>) -> List<ChatMessage> = { it }
) {

    constructor(
        scope: CoroutineScope,
        repository: ChannelRepository,
        prefs: AppPreferences,
        okHttpClient: OkHttpClient,
        playerProvider: () -> Player?,
        hasPendingInitialSeekProvider: () -> Boolean,
        isPausedProvider: () -> Boolean,
        chatAdapterProvider: () -> ChatAdapter?,
        onScrollChatToBottom: () -> Unit,
        onHeaderStateChanged: (HeaderState) -> Unit,
        messageFilter: (List<ChatMessage>) -> List<ChatMessage> = { it }
    ) : this(
        scope = scope,
        dataSource = KickVodChatDataSource(repository, prefs, okHttpClient),
        chatSink = ChatAdapterSink(chatAdapterProvider, onScrollChatToBottom),
        playerSnapshotProvider = {
            playerProvider()?.let { player ->
                PlayerSnapshot(
                    positionMs = player.position.coerceAtLeast(0L),
                    state = mapPlayerState(player.state)
                )
            }
        },
        hasPendingInitialSeekProvider = hasPendingInitialSeekProvider,
        isPausedProvider = isPausedProvider,
        onHeaderStateChanged = onHeaderStateChanged,
        messageFilter = messageFilter
    )

    enum class HeaderState {
        HIDDEN,
        REPLAYING,
        UNAVAILABLE
    }

    data class VodChatInfoResult(
        val channelId: Long?,
        val subscriberBadges: Map<Int, String> = emptyMap()
    )

    data class PlayerSnapshot(
        val positionMs: Long,
        val state: TvVodChatPolicy.PlayerStateKind
    )

    internal interface ChatSink {
        fun setVodMode(enabled: Boolean)
        fun setSubscriberBadges(badges: Map<Int, String>)
        fun clearMessages()
        fun addMessages(messages: List<ChatMessage>, onCommit: () -> Unit)
    }

    internal interface DataSource {
        suspend fun fetchChatInfo(slug: String): VodChatInfoResult?
        suspend fun probeHlsStartTimeMs(playbackUrl: String): Long?
        suspend fun fetchChatHistoryPage(channelId: Long, startTimeIso: String): Result<List<ChatMessage>>
    }

    private data class VodAnchor(
        val channelId: Long,
        val videoStartMs: Long,
        val subscriberBadges: Map<Int, String>
    )

    private data class VodSession(
        val sessionGeneration: Long,
        val video: ListChannelVideo,
        val channel: ChannelItem,
        val playbackUrl: String,
        var pendingAnchorOffsetMs: Long,
        var resolvedAnchor: VodAnchor? = null,
        var anchorFailed: Boolean = false
    )

    private val replayBuffer = VodChatReplayBuffer(
        nowMs = nowMs,
        randomUnit = randomUnit,
        maxPages = TvVodChatPolicy.TV_VOD_MAX_PAGES
    )

    private var isReleased: Boolean = false
    private var isVodBound: Boolean = false
    private var sessionGeneration: Long = 0L
    private var currentSession: VodSession? = null

    private var isChatVisible: Boolean = false
    private var isPipMode: Boolean = false
    private var isActivityStarted: Boolean = true
    private var isScrubbing: Boolean = false

    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekRequestedAtMs: Long = 0L

    private var setupJob: Job? = null
    private var tickJob: Job? = null
    private var fetchJob: Job? = null

    private var lastHeaderState: HeaderState? = null

    val isVodActive: Boolean
        get() = isVodBound && !isReleased

    internal val isBufferActive: Boolean
        get() = replayBuffer.isActive

    internal val hasResolvedAnchor: Boolean
        get() = currentSession?.resolvedAnchor != null

    internal val currentHeaderState: HeaderState?
        get() = lastHeaderState

    /**
     * Binds a new VOD session. Preserves the caller's current environment flags (`isChatVisible`,
     * `isPipMode`, `isActivityStarted`). If chat is hidden, stays completely idle (zero HTTP calls
     * and zero timers) until chat is opened.
     */
    fun bindVod(
        video: ListChannelVideo,
        channel: ChannelItem,
        playbackUrl: String,
        initialOffsetMs: Long
    ) {
        if (isReleased) return

        cancelActiveJobs()
        replayBuffer.stop()
        isScrubbing = false
        pendingSeekTargetMs = null

        sessionGeneration++
        isVodBound = true
        currentSession = VodSession(
            sessionGeneration = sessionGeneration,
            video = video,
            channel = channel,
            playbackUrl = playbackUrl,
            pendingAnchorOffsetMs = initialOffsetMs.coerceAtLeast(0L)
        )

        chatSink.setVodMode(true)
        chatSink.clearMessages()
        chatSink.setSubscriberBadges(emptyMap())

        reconcileActiveState(clearMessagesOnPause = false)
    }

    /**
     * Updates visibility / PiP / Activity lifecycle flags. Idempotent when the effective
     * active replay state has not changed.
     */
    fun updateEnvironment(
        isChatVisible: Boolean,
        isPipMode: Boolean,
        isActivityStarted: Boolean
    ) {
        if (isReleased) return
        this.isChatVisible = isChatVisible
        this.isPipMode = isPipMode
        this.isActivityStarted = isActivityStarted

        if (!isVodBound) return
        reconcileActiveState(clearMessagesOnPause = !isChatVisible || isPipMode)
    }

    /**
     * Notifies the replay buffer when the user starts or stops scrubbing the VOD seekbar.
     */
    fun onScrubbingChanged(sliding: Boolean) {
        if (isReleased || !isVodBound) return
        isScrubbing = sliding
        replayBuffer.setSliding(sliding)
        if (sliding) {
            fetchJob?.cancel()
            fetchJob = null
        }
    }

    /**
     * Handles discrete seeks (-15s/+15s, media keys, seekbar release, initial resume seek, replay).
     */
    fun onExplicitSeek(targetPositionMs: Long) {
        if (isReleased || !isVodBound) return
        val clampedTarget = targetPositionMs.coerceAtLeast(0L)
        currentSession?.pendingAnchorOffsetMs = clampedTarget
        pendingSeekTargetMs = clampedTarget
        pendingSeekRequestedAtMs = nowMs()

        if (!replayBuffer.isActive) return

        fetchJob?.cancel()
        fetchJob = null
        chatSink.clearMessages()
        replayBuffer.onExplicitSeek(clampedTarget)
        runTick()
    }

    /**
     * Called when IVS Player reports seek completion so live player position resumes immediately
     * when the completed position correlates with the latest pending seek target.
     */
    fun onSeekCompleted(positionMs: Long) {
        if (isReleased || !isVodBound) return
        val target = pendingSeekTargetMs ?: return
        if (abs(positionMs - target) <= VodChatReplayBuffer.SEEK_FORWARD_THRESHOLD_MS) {
            pendingSeekTargetMs = null
        }
    }

    /**
     * Exits VOD mode cleanly, restoring `isVodMode = false`, hiding the VOD header, cancelling
     * all coroutines/timers, and clearing VOD messages. Safe no-op if not currently in VOD mode.
     */
    fun stopVod() {
        val hadActiveState = isVodBound ||
            currentSession != null ||
            setupJob != null ||
            tickJob != null ||
            fetchJob != null ||
            replayBuffer.isActive

        sessionGeneration++
        isVodBound = false
        currentSession = null
        isScrubbing = false
        pendingSeekTargetMs = null
        cancelActiveJobs()
        replayBuffer.stop()

        if (hadActiveState) {
            chatSink.setVodMode(false)
            chatSink.setSubscriberBadges(emptyMap())
            chatSink.clearMessages()
        }
        emitHeaderState(HeaderState.HIDDEN)
    }

    /**
     * Permanently releases this controller on Activity teardown.
     */
    fun release() {
        if (isReleased) return
        stopVod()
        isReleased = true
    }

    private fun reconcileActiveState(clearMessagesOnPause: Boolean) {
        val session = currentSession
        if (isReleased || !isVodBound || session == null) {
            cancelActiveJobs()
            replayBuffer.stop()
            emitHeaderState(HeaderState.HIDDEN)
            return
        }

        val shouldRun = TvVodChatPolicy.shouldRunReplay(
            isVodActive = true,
            isChatVisible = isChatVisible,
            isPipMode = isPipMode,
            isActivityStarted = isActivityStarted
        )

        if (!shouldRun) {
            cancelActiveJobs()
            replayBuffer.stop()
            if (clearMessagesOnPause) {
                chatSink.clearMessages()
            }
            emitHeaderState(
                if (session.anchorFailed) HeaderState.UNAVAILABLE else HeaderState.REPLAYING
            )
            return
        }

        if (session.anchorFailed) {
            cancelActiveJobs()
            replayBuffer.stop()
            emitHeaderState(HeaderState.UNAVAILABLE)
            return
        }

        emitHeaderState(HeaderState.REPLAYING)

        val anchor = session.resolvedAnchor
        if (anchor != null) {
            // Already running for this session: idempotent no-op.
            if (replayBuffer.isActive && (!autoScheduleTicker || tickJob?.isActive == true)) {
                return
            }
            startReplayWithAnchor(session, anchor)
            return
        }

        // Anchor resolution is already in flight for this session.
        if (setupJob?.isActive == true) return
        launchAnchorResolution(session)
    }

    private fun launchAnchorResolution(session: VodSession) {
        setupJob?.cancel()
        val gen = session.sessionGeneration
        val video = session.video
        val channel = session.channel
        val playbackUrl = session.playbackUrl

        setupJob = scope.launch(mainDispatcher) {
            val (chatInfo, hlsStartMs) = withContext(ioDispatcher) {
                coroutineScope {
                    val chatInfoDeferred = async {
                        val slug = channel.slug.trim()
                        if (slug.isEmpty()) {
                            null
                        } else {
                            try {
                                dataSource.fetchChatInfo(slug)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                logger("getChatInfo failed for slug=$slug: ${e.message}")
                                null
                            }
                        }
                    }
                    val hlsDeferred = async {
                        if (playbackUrl.isBlank()) {
                            null
                        } else {
                            try {
                                dataSource.probeHlsStartTimeMs(playbackUrl)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                logger("HLS start-time probe failed: ${e.message}")
                                null
                            }
                        }
                    }
                    chatInfoDeferred.await() to hlsDeferred.await()
                }
            }

            if (!isActive || isReleased || !isVodBound || sessionGeneration != gen || currentSession !== session) {
                return@launch
            }

            val channelId = TvVodChatPolicy.resolveChannelId(
                videoChannelId = video.channelId,
                nestedChannelId = video.channel?.id,
                channelItemId = channel.id,
                chatInfoChannelId = chatInfo?.channelId
            )
            val videoStartMs = TvVodChatPolicy.resolveVideoStartTimeMs(
                hlsProgramDateTimeMs = hlsStartMs,
                startTime = video.startTime,
                nestedCreatedAt = video.video?.createdAt,
                createdAt = video.createdAt
            )

            if (channelId == null || videoStartMs == null) {
                session.anchorFailed = true
                replayBuffer.stop()
                chatSink.clearMessages()
                emitHeaderState(HeaderState.UNAVAILABLE)
                logger("VOD chat replay unavailable (channelId=$channelId, videoStartMs=$videoStartMs, slug=${channel.slug})")
                return@launch
            }

            val anchor = VodAnchor(
                channelId = channelId,
                videoStartMs = videoStartMs,
                subscriberBadges = chatInfo?.subscriberBadges ?: emptyMap()
            )
            session.resolvedAnchor = anchor
            session.anchorFailed = false

            if (TvVodChatPolicy.shouldRunReplay(
                    isVodActive = isVodBound && !isReleased,
                    isChatVisible = isChatVisible,
                    isPipMode = isPipMode,
                    isActivityStarted = isActivityStarted
                )
            ) {
                startReplayWithAnchor(session, anchor)
            }
        }
    }

    private fun startReplayWithAnchor(session: VodSession, anchor: VodAnchor) {
        val offsetMs = computeEffectiveStartOffsetMs(session)
        fetchJob?.cancel()
        fetchJob = null
        tickJob?.cancel()
        tickJob = null

        chatSink.setVodMode(true)
        chatSink.setSubscriberBadges(anchor.subscriberBadges)
        chatSink.clearMessages()

        replayBuffer.start(
            channelId = anchor.channelId,
            videoStartMs = anchor.videoStartMs,
            initialOffsetMs = offsetMs
        )
        if (isScrubbing) {
            replayBuffer.setSliding(true)
        }
        emitHeaderState(HeaderState.REPLAYING)
        startTicker()
    }

    private fun computeEffectiveStartOffsetMs(session: VodSession): Long {
        if (hasPendingInitialSeekProvider()) {
            return session.pendingAnchorOffsetMs.coerceAtLeast(0L)
        }
        pendingSeekTargetMs?.let { target ->
            if (nowMs() - pendingSeekRequestedAtMs < SEEK_SETTLE_GRACE_MS) {
                return target.coerceAtLeast(0L)
            }
            pendingSeekTargetMs = null
        }
        val playerPos = playerSnapshotProvider()?.positionMs
        return (playerPos ?: session.pendingAnchorOffsetMs).coerceAtLeast(0L)
    }

    private fun startTicker() {
        if (!autoScheduleTicker) {
            runTick()
            return
        }
        tickJob?.cancel()
        tickJob = scope.launch(mainDispatcher) {
            while (isActive) {
                runTick()
                delayFn(VodChatReplayBuffer.DISPLAY_CADENCE_MS)
            }
        }
    }

    /**
     * Executes one replay sync tick on the Main thread.
     * Exposed `internal` for deterministic pure-JVM unit tests.
     */
    internal fun runTick() {
        if (isReleased || !isVodBound || !replayBuffer.isActive) return
        if (!TvVodChatPolicy.shouldRunReplay(
                isVodActive = true,
                isChatVisible = isChatVisible,
                isPipMode = isPipMode,
                isActivityStarted = isActivityStarted
            )
        ) {
            return
        }

        val snapshot = playerSnapshotProvider() ?: return
        val mode = TvVodChatPolicy.resolveTickMode(
            hasPendingInitialSeek = hasPendingInitialSeekProvider(),
            playerState = snapshot.state,
            isUserPaused = isPausedProvider()
        )
        if (mode == TvVodChatPolicy.TickMode.SKIP) return

        val effectivePositionMs = resolveEffectiveTickPosition(snapshot.positionMs)
        val result = replayBuffer.onPlaybackTick(
            progressMs = effectivePositionMs,
            isPlayingOrBuffering = (mode == TvVodChatPolicy.TickMode.DRAIN_AND_FETCH)
        )

        if (result.didSeekReset) {
            fetchJob?.cancel()
            fetchJob = null
            chatSink.clearMessages()
        }

        if (result.messagesToEmit.isNotEmpty()) {
            val filtered = messageFilter(result.messagesToEmit)
            if (filtered.isNotEmpty()) {
                chatSink.addMessages(filtered) {}
            }
        }

        result.nextFetch?.let { launchFetchChain(it) }
    }

    private fun resolveEffectiveTickPosition(rawPositionMs: Long): Long {
        val safePos = rawPositionMs.coerceAtLeast(0L)
        val target = pendingSeekTargetMs ?: return safePos
        val closeEnough = abs(safePos - target) <= VodChatReplayBuffer.SEEK_FORWARD_THRESHOLD_MS
        val timedOut = nowMs() - pendingSeekRequestedAtMs >= SEEK_SETTLE_GRACE_MS
        if (closeEnough || timedOut) {
            pendingSeekTargetMs = null
            return safePos
        }
        return target
    }

    private fun launchFetchChain(initial: VodChatReplayBuffer.FetchRequest) {
        fetchJob?.cancel()
        val gen = sessionGeneration
        fetchJob = scope.launch(mainDispatcher) {
            var request: VodChatReplayBuffer.FetchRequest? = initial
            while (isActive) {
                val req = request ?: break
                if (isReleased || !isVodBound || sessionGeneration != gen) break

                val startIso = TvVodChatPolicy.formatUtcIsoMillis(req.pageStartMs)
                val result = try {
                    withContext(ioDispatcher) {
                        dataSource.fetchChatHistoryPage(req.channelId, startIso)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }

                if (!isActive || isReleased || !isVodBound || sessionGeneration != gen) break

                val wasBackfilling = replayBuffer.isBackfilling
                request = result.fold(
                    onSuccess = { messages ->
                        val next = replayBuffer.onFetchSuccess(req, messages)
                        if (wasBackfilling) {
                            val ready = replayBuffer.drainReadyMessages()
                            if (ready.isNotEmpty()) {
                                val filtered = messageFilter(ready)
                                if (filtered.isNotEmpty()) {
                                    chatSink.addMessages(filtered) {}
                                }
                            }
                        }
                        next
                    },
                    onFailure = { e ->
                        val delayMs = replayBuffer.onFetchFailure(req)
                        logger("VOD chat page $startIso failed (${e.message}); retry in ${delayMs}ms")
                        null
                    }
                )
                if (request != null) {
                    val chainDelayMs = if (replayBuffer.isBackfilling) {
                        VodChatReplayBuffer.BACKFILL_CHAIN_DELAY_MS
                    } else {
                        TvVodChatPolicy.VOD_CHAIN_DELAY_MS
                    }
                    delayFn(chainDelayMs)
                }
            }
        }
    }

    private fun cancelActiveJobs() {
        setupJob?.cancel()
        setupJob = null
        tickJob?.cancel()
        tickJob = null
        fetchJob?.cancel()
        fetchJob = null
    }

    private fun emitHeaderState(state: HeaderState) {
        if (lastHeaderState != state) {
            lastHeaderState = state
            onHeaderStateChanged(state)
        }
    }

    private class ChatAdapterSink(
        private val chatAdapterProvider: () -> ChatAdapter?,
        private val onScrollChatToBottom: () -> Unit
    ) : ChatSink {
        override fun setVodMode(enabled: Boolean) {
            chatAdapterProvider()?.isVodMode = enabled
        }

        override fun setSubscriberBadges(badges: Map<Int, String>) {
            chatAdapterProvider()?.setSubscriberBadges(badges)
        }

        override fun clearMessages() {
            chatAdapterProvider()?.clearMessages()
        }

        override fun addMessages(messages: List<ChatMessage>, onCommit: () -> Unit) {
            chatAdapterProvider()?.addMessages(
                newMessages = messages,
                deduplicate = false,
                animate = false,
                onCommit = {
                    onScrollChatToBottom()
                    onCommit()
                }
            )
        }
    }

    private class KickVodChatDataSource(
        private val repository: ChannelRepository,
        private val prefs: AppPreferences,
        okHttpClient: OkHttpClient
    ) : DataSource {

        // Derived client shares okHttpClient's connection pool & dispatcher without mutating the singleton.
        // Strip HttpLoggingInterceptor so debug Level.BODY never buffers multi-MB .m3u8 playlists past our byte cap.
        private val hlsProbeClient: OkHttpClient = okHttpClient.newBuilder()
            .apply { interceptors().removeAll { it is okhttp3.logging.HttpLoggingInterceptor } }
            .callTimeout(TvVodChatPolicy.HLS_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()

        override suspend fun fetchChatInfo(slug: String): VodChatInfoResult? {
            return repository.getChatInfo(slug, prefs.authToken).getOrNull()?.let { info ->
                VodChatInfoResult(
                    channelId = info.channelId,
                    subscriberBadges = info.subscriberBadges
                )
            }
        }

        override suspend fun probeHlsStartTimeMs(playbackUrl: String): Long? {
            return try {
                val masterText = fetchTextCapped(
                    url = playbackUrl,
                    maxBytes = TvVodChatPolicy.HLS_MAX_MANIFEST_BYTES
                ) ?: return null

                // Support direct media playlists without requiring a second request.
                TvVodChatPolicy.extractHlsProgramDateTimeMs(masterText)?.let { return it }

                val variantUrl = TvVodChatPolicy.extractHlsVariantUrl(masterText, playbackUrl)
                    ?: return null
                val variantText = fetchTextCapped(
                    url = variantUrl,
                    maxBytes = TvVodChatPolicy.HLS_MAX_MANIFEST_BYTES
                ) ?: return null

                TvVodChatPolicy.extractHlsProgramDateTimeMs(variantText)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        override suspend fun fetchChatHistoryPage(
            channelId: Long,
            startTimeIso: String
        ): Result<List<ChatMessage>> {
            return repository.getChatHistoryForVod(channelId, startTimeIso).map { it.messages }
        }

        private suspend fun fetchTextCapped(url: String, maxBytes: Int): String? {
            val request = Request.Builder()
                .url(url)
                .get()
                .build()
            val call = hlsProbeClient.newCall(request)
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            return try {
                call.execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    readCappedUtf8(body.byteStream(), maxBytes)
                }
            } finally {
                cancelHandle?.dispose()
            }
        }

        private fun readCappedUtf8(input: InputStream, maxBytes: Int): String {
            val out = ByteArrayOutputStream(minOf(maxBytes, 8_192))
            val chunk = ByteArray(4_096)
            var remaining = maxBytes
            while (remaining > 0) {
                val read = input.read(chunk, 0, minOf(chunk.size, remaining))
                if (read <= 0) break
                out.write(chunk, 0, read)
                remaining -= read
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    companion object {
        private const val TAG = "TvVodChatReplayCtrl"
        private const val SEEK_SETTLE_GRACE_MS = 1_500L

        internal fun mapPlayerState(state: Player.State): TvVodChatPolicy.PlayerStateKind = when (state) {
            Player.State.IDLE -> TvVodChatPolicy.PlayerStateKind.IDLE
            Player.State.READY -> TvVodChatPolicy.PlayerStateKind.READY
            Player.State.BUFFERING -> TvVodChatPolicy.PlayerStateKind.BUFFERING
            Player.State.PLAYING -> TvVodChatPolicy.PlayerStateKind.PLAYING
            Player.State.ENDED -> TvVodChatPolicy.PlayerStateKind.ENDED
        }
    }
}

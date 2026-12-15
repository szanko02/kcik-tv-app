package dev.xacnio.kciktv.tv

import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.data.model.ChatSender
import dev.xacnio.kciktv.shared.data.model.ListChannelVideo
import dev.xacnio.kciktv.shared.data.model.ListChannelVideoDetail
import dev.xacnio.kciktv.shared.ui.chat.VodChatReplayBuffer
import dev.xacnio.kciktv.shared.ui.tv.TvVodChatPolicy
import dev.xacnio.kciktv.shared.ui.tv.TvVodChatPolicy.PlayerStateKind
import dev.xacnio.kciktv.tv.TvVodChatReplayController.HeaderState
import dev.xacnio.kciktv.tv.TvVodChatReplayController.PlayerSnapshot
import dev.xacnio.kciktv.tv.TvVodChatReplayController.VodChatInfoResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TvVodChatReplayControllerTest {

    private val baseStartMs = 1_750_000_000_000L
    private val sender = ChatSender(id = 7L, username = "viewer", color = "#53FC18", badges = null)

    private lateinit var scope: CoroutineScope
    private lateinit var dataSource: FakeDataSource
    private lateinit var chatSink: FakeChatSink
    private lateinit var controller: TvVodChatReplayController

    private var nowMs = 1_000_000L
    private var playerPositionMs = 0L
    private var playerState = PlayerStateKind.PLAYING
    private var hasPendingInitialSeek = false
    private var isPaused = false
    private val headerHistory = mutableListOf<HeaderState>()

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        dataSource = FakeDataSource()
        chatSink = FakeChatSink()
        nowMs = 1_000_000L
        playerPositionMs = 0L
        playerState = PlayerStateKind.PLAYING
        hasPendingInitialSeek = false
        isPaused = false
        headerHistory.clear()

        controller = TvVodChatReplayController(
            scope = scope,
            dataSource = dataSource,
            chatSink = chatSink,
            playerSnapshotProvider = { PlayerSnapshot(playerPositionMs, playerState) },
            hasPendingInitialSeekProvider = { hasPendingInitialSeek },
            isPausedProvider = { isPaused },
            onHeaderStateChanged = { headerHistory.add(it) },
            mainDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            nowMs = { nowMs },
            randomUnit = { 0.0 },
            delayFn = {},
            autoScheduleTicker = false,
            logger = {}
        )
    }

    @After
    fun tearDown() {
        controller.release()
        scope.cancel()
    }

    private fun makeChannel(id: String = "42", slug: String = "streamer") = ChannelItem(
        id = id,
        slug = slug,
        username = slug,
        title = "Title",
        viewerCount = 100,
        thumbnailUrl = null,
        profilePicUrl = null,
        playbackUrl = null,
        categoryName = null,
        categorySlug = null,
        language = "en",
        isLive = false
    )

    private fun makeVideo(
        id: Long = 100L,
        channelId: Long? = 42L,
        startTime: String? = TvVodChatPolicy.formatUtcIsoMillis(baseStartMs),
        createdAt: String? = null
    ) = ListChannelVideo(
        id = id,
        slug = "vod-$id",
        channelId = channelId,
        createdAt = createdAt,
        sessionTitle = "VOD $id",
        isLive = false,
        startTime = startTime,
        source = "https://stream.kick.com/vod/$id/master.m3u8",
        duration = 3_600_000L,
        language = "en",
        viewerCount = 0,
        thumbnail = null,
        views = 10,
        video = ListChannelVideoDetail(
            id = id,
            liveStreamId = id,
            slug = "vod-$id",
            uuid = "uuid-$id",
            createdAt = createdAt,
            updatedAt = createdAt
        ),
        channel = null,
        categories = null
    )

    private fun msg(id: String, anchorMs: Long, offsetMs: Long) = ChatMessage(
        id = id,
        content = id,
        sender = sender,
        createdAt = anchorMs + offsetMs
    )

    @Test
    fun enterVodWithChatOpenResolvesHlsAnchorAndEmitsChronologically() {
        val hlsStartMs = baseStartMs + 4_000L
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L, subscriberBadges = mapOf(3 to "https://badge/3")) }
        dataSource.hlsStartHandler = { hlsStartMs }
        dataSource.historyHandler = { channelId, iso ->
            assertEquals(42L, channelId)
            if (iso == TvVodChatPolicy.formatUtcIsoMillis(hlsStartMs)) {
                Result.success(listOf(msg("m2", hlsStartMs, 2_000L), msg("m1", hlsStartMs, 500L)))
            } else {
                Result.success(emptyList())
            }
        }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", 0L)

        assertTrue(chatSink.vodModeActive)
        assertEquals(mapOf(3 to "https://badge/3"), chatSink.badges)
        assertEquals(HeaderState.REPLAYING, controller.currentHeaderState)
        // Initial burst of 4 pages (20s target / 5s step) anchored to HLS time
        assertEquals(4, dataSource.historyCalls.size)
        assertEquals(TvVodChatPolicy.formatUtcIsoMillis(hlsStartMs), dataSource.historyCalls[0].second)
        assertTrue(chatSink.messages.isEmpty())

        // Advance to 750ms -> emits m1 only
        playerPositionMs = 750L
        controller.runTick()
        assertEquals(listOf("m1"), chatSink.messages.map { it.id })

        // Advance to 2000ms -> emits m2
        playerPositionMs = 2_000L
        controller.runTick()
        assertEquals(listOf("m1", "m2"), chatSink.messages.map { it.id })
    }

    @Test
    fun lazyChatOpenAtOffsetStartsZeroNetworkWhileHiddenAndCachesAnchorOnReopen() {
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L, subscriberBadges = mapOf(1 to "b1")) }
        dataSource.hlsStartHandler = { baseStartMs }
        dataSource.historyHandler = { _, _ -> Result.success(emptyList()) }

        // Enter VOD with chat hidden -> zero HTTP calls
        controller.updateEnvironment(isChatVisible = false, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", 0L)
        assertEquals(0, dataSource.chatInfoCalls.size)
        assertEquals(0, dataSource.hlsProbeCalls.size)
        assertEquals(0, dataSource.historyCalls.size)
        assertFalse(controller.isBufferActive)

        // Advance playback to 60s then open chat
        playerPositionMs = 60_000L
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)

        assertEquals(1, dataSource.chatInfoCalls.size)
        assertEquals(1, dataSource.hlsProbeCalls.size)
        assertTrue(controller.isBufferActive)
        // Anchored at 60s - 2.5s backfill = 57.5s
        val expectedFirstIso = TvVodChatPolicy.formatUtcIsoMillis(baseStartMs + 60_000L - VodChatReplayBuffer.SEEK_BACKFILL_MS)
        assertEquals(expectedFirstIso, dataSource.historyCalls.first().second)

        // Hide chat -> stops buffer, clears messages, retains cached anchor
        chatSink.clearCount = 0
        val historyCallsBeforeHide = dataSource.historyCalls.size
        controller.updateEnvironment(isChatVisible = false, isPipMode = false, isActivityStarted = true)
        assertFalse(controller.isBufferActive)
        assertTrue(controller.hasResolvedAnchor)
        assertTrue(chatSink.clearCount >= 1)
        playerPositionMs = 120_000L
        controller.runTick()
        assertEquals(historyCallsBeforeHide, dataSource.historyCalls.size)

        // Re-open chat at 120s -> uses cached anchor (no new getChatInfo or HLS probe)
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        assertEquals(1, dataSource.chatInfoCalls.size)
        assertEquals(1, dataSource.hlsProbeCalls.size)
        val expectedReopenIso = TvVodChatPolicy.formatUtcIsoMillis(baseStartMs + 120_000L - VodChatReplayBuffer.SEEK_BACKFILL_MS)
        assertEquals(expectedReopenIso, dataSource.historyCalls[historyCallsBeforeHide].second)
    }

    @Test
    fun pendingInitialResumeSeekPreventsFalseResetToZero() {
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L) }
        dataSource.hlsStartHandler = { baseStartMs }
        dataSource.historyHandler = { _, _ -> Result.success(emptyList()) }

        // Player is still at 0ms while pendingVodResumePos = 300s has not yet been seeked
        playerPositionMs = 0L
        playerState = PlayerStateKind.BUFFERING
        hasPendingInitialSeek = true

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", initialOffsetMs = 300_000L)

        // Ticks while pending seek is active must NOT fetch from 00:00
        controller.runTick()
        assertEquals(0, dataSource.historyCalls.size)

        // Resume seek executes while IVS position transiently lags at 0ms
        hasPendingInitialSeek = false
        controller.onExplicitSeek(300_000L)
        assertTrue(dataSource.historyCalls.isNotEmpty())
        val expectedIso = TvVodChatPolicy.formatUtcIsoMillis(baseStartMs + 300_000L - VodChatReplayBuffer.SEEK_BACKFILL_MS)
        assertEquals(expectedIso, dataSource.historyCalls.first().second)

        // Even before onSeekCompleted, next tick with lagging playerPositionMs=0 does not backward-seek
        val callsAfterResumeSeek = dataSource.historyCalls.size
        controller.runTick()
        assertEquals(callsAfterResumeSeek, dataSource.historyCalls.size)

        // Player arrives at 300_250ms
        playerPositionMs = 300_250L
        controller.onSeekCompleted(300_250L)
        controller.runTick()
        assertEquals(callsAfterResumeSeek, dataSource.historyCalls.size)
    }

    @Test
    fun scrubAndExplicitSeekResetBufferClearMessagesAndDiscardStaleFetch() {
        val pendingFirstPage = CompletableDeferred<Result<List<ChatMessage>>>()
        var callIndex = 0
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L) }
        dataSource.hlsStartHandler = { baseStartMs }
        dataSource.historyHandler = { _, iso ->
            callIndex++
            if (callIndex == 1) {
                pendingFirstPage.await()
            } else if (iso == TvVodChatPolicy.formatUtcIsoMillis(baseStartMs + 90_000L - VodChatReplayBuffer.SEEK_BACKFILL_MS)) {
                Result.success(listOf(msg("after_seek", baseStartMs, 89_500L)))
            } else {
                Result.success(emptyList())
            }
        }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", 0L)

        // First page fetch is in flight; user begins scrubbing
        controller.onScrubbingChanged(true)
        playerPositionMs = 50_000L
        controller.runTick()
        assertEquals(1, dataSource.historyCalls.size) // no fetch while scrubbing

        // Release scrub + explicit seek to 90s
        playerPositionMs = 90_000L
        controller.onScrubbingChanged(false)
        val clearsBeforeSeek = chatSink.clearCount
        controller.onExplicitSeek(90_000L)
        assertTrue(chatSink.clearCount > clearsBeforeSeek)

        // Complete the old pre-seek deferred late -> must be discarded
        pendingFirstPage.complete(Result.success(listOf(msg("stale_pre_seek", baseStartMs, 500L))))

        // Tick at 90s emits only the post-seek message
        controller.runTick()
        assertEquals(listOf("after_seek"), chatSink.messages.map { it.id })
    }

    @Test
    fun pauseHaltsHttpFetchesAndResumeRestoresFetching() {
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L) }
        dataSource.hlsStartHandler = { baseStartMs }
        dataSource.historyHandler = { _, _ -> Result.success(emptyList()) }

        isPaused = true
        playerPositionMs = 0L
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", 0L)

        // While paused, zero history fetches should be issued
        controller.runTick()
        assertEquals(0, dataSource.historyCalls.size)

        // Resume playback -> fetches immediately
        isPaused = false
        controller.runTick()
        assertEquals(4, dataSource.historyCalls.size)
    }

    @Test
    fun vodSwitchCancelsAndDiscardsStaleGenerationResponses() {
        val vod1ChatInfoDeferred = CompletableDeferred<VodChatInfoResult?>()
        dataSource.chatInfoHandler = { slug ->
            if (slug == "vod1-channel") {
                vod1ChatInfoDeferred.await()
            } else {
                VodChatInfoResult(channelId = 99L, subscriberBadges = mapOf(6 to "vod2-badge"))
            }
        }
        dataSource.hlsStartHandler = { url ->
            if (url.contains("vod/1/")) baseStartMs else baseStartMs + 10_000_000L
        }
        dataSource.historyHandler = { channelId, iso ->
            val vod2Start = baseStartMs + 10_000_000L
            if (channelId == 99L && iso == TvVodChatPolicy.formatUtcIsoMillis(vod2Start)) {
                Result.success(listOf(msg("vod2_msg", vod2Start, 200L)))
            } else {
                Result.success(emptyList())
            }
        }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(id = 1L, channelId = 11L), makeChannel(id = "11", slug = "vod1-channel"), "https://stream.kick.com/vod/1/master.m3u8", 0L)

        // Switch to VOD 2 while VOD 1's getChatInfo is still in flight
        controller.bindVod(makeVideo(id = 2L, channelId = 99L), makeChannel(id = "99", slug = "vod2-channel"), "https://stream.kick.com/vod/2/master.m3u8", 0L)

        // Resolve stale VOD 1 getChatInfo after switch -> must be completely discarded
        vod1ChatInfoDeferred.complete(VodChatInfoResult(channelId = 11L, subscriberBadges = mapOf(1 to "stale-vod1-badge")))

        assertEquals(mapOf(6 to "vod2-badge"), chatSink.badges)
        assertTrue(dataSource.historyCalls.all { it.first == 99L })

        playerPositionMs = 500L
        controller.runTick()
        assertEquals(listOf("vod2_msg"), chatSink.messages.map { it.id })
    }

    @Test
    fun hlsProbeFailureFallsBackToMetadataTimestamp() {
        val metaStartMs = baseStartMs + 50_000L
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L) }
        dataSource.hlsStartHandler = { throw java.io.IOException("HLS timeout") }
        dataSource.historyHandler = { _, _ -> Result.success(emptyList()) }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(
            video = makeVideo(startTime = TvVodChatPolicy.formatUtcIsoMillis(metaStartMs)),
            channel = makeChannel(),
            playbackUrl = "https://stream.kick.com/vod/100/master.m3u8",
            initialOffsetMs = 0L
        )

        assertEquals(HeaderState.REPLAYING, controller.currentHeaderState)
        assertTrue(dataSource.historyCalls.isNotEmpty())
        assertEquals(TvVodChatPolicy.formatUtcIsoMillis(metaStartMs), dataSource.historyCalls.first().second)
    }

    @Test
    fun anchorUnavailableShowsUnavailableHeaderAndNeverFetchesLiveOrHistory() {
        dataSource.chatInfoHandler = { null }
        dataSource.hlsStartHandler = { null }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(
            video = makeVideo(channelId = null, startTime = "0001-01-01T00:00:00Z", createdAt = null),
            channel = makeChannel(id = "non-numeric-slug", slug = "non-numeric-slug"),
            playbackUrl = "https://stream.kick.com/vod/100/master.m3u8",
            initialOffsetMs = 0L
        )

        assertEquals(HeaderState.UNAVAILABLE, controller.currentHeaderState)
        assertFalse(controller.isBufferActive)
        assertTrue(dataSource.historyCalls.isEmpty())
        assertTrue(chatSink.messages.isEmpty())

        // Hiding and re-opening chat keeps UNAVAILABLE without retrying broken anchor endlessly
        controller.updateEnvironment(isChatVisible = false, isPipMode = false, isActivityStarted = true)
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        assertEquals(HeaderState.UNAVAILABLE, controller.currentHeaderState)
        assertTrue(dataSource.historyCalls.isEmpty())
    }

    @Test
    fun stopVodReturnsCleanlyToLiveAndIsIdempotentWhenAlreadyLive() {
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L, subscriberBadges = mapOf(1 to "vod-badge")) }
        dataSource.hlsStartHandler = { baseStartMs }
        dataSource.historyHandler = { _, iso ->
            if (iso == TvVodChatPolicy.formatUtcIsoMillis(baseStartMs)) {
                Result.success(listOf(msg("vod_m1", baseStartMs, 100L)))
            } else {
                Result.success(emptyList())
            }
        }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", 0L)
        playerPositionMs = 250L
        controller.runTick()
        assertEquals(listOf("vod_m1"), chatSink.messages.map { it.id })

        // Exit VOD -> Live
        controller.stopVod()
        assertFalse(controller.isVodActive)
        assertFalse(controller.isBufferActive)
        assertFalse(chatSink.vodModeActive)
        assertTrue(chatSink.badges.isEmpty())
        assertTrue(chatSink.messages.isEmpty())
        assertEquals(HeaderState.HIDDEN, controller.currentHeaderState)

        // Calling stopVod again while already in Live mode must NOT clear Live chat messages
        val clearsAfterStop = chatSink.clearCount
        controller.stopVod()
        assertEquals(clearsAfterStop, chatSink.clearCount)
    }

    @Test
    fun pipAndActivityStopPauseReplayAndResumeWithoutRefetchingAnchor() {
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L) }
        dataSource.hlsStartHandler = { baseStartMs }
        dataSource.historyHandler = { _, _ -> Result.success(emptyList()) }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", 0L)
        assertTrue(controller.isBufferActive)
        val callsInitial = dataSource.historyCalls.size

        // Enter PiP -> stops replay & clears messages
        controller.updateEnvironment(isChatVisible = false, isPipMode = true, isActivityStarted = true)
        assertFalse(controller.isBufferActive)
        playerPositionMs = 30_000L
        controller.runTick()
        assertEquals(callsInitial, dataSource.historyCalls.size)

        // Exit PiP + open chat -> resumes using cached anchor
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        assertTrue(controller.isBufferActive)
        assertEquals(1, dataSource.chatInfoCalls.size)

        // Activity onStop -> stops replay
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = false)
        assertFalse(controller.isBufferActive)

        // Activity onStart + onResume -> resumes idempotently (second call does not restart/clear)
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        assertTrue(controller.isBufferActive)
        val clearsAfterStart = chatSink.clearCount
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        assertEquals(clearsAfterStart, chatSink.clearCount)
    }

    @Test
    fun rapidDoubleSeekPreservesLatestGraceTargetAndExpiredPendingTargetFallsBackToPlayerPos() {
        dataSource.chatInfoHandler = { VodChatInfoResult(channelId = 42L) }
        dataSource.hlsStartHandler = { baseStartMs }
        dataSource.historyHandler = { _, _ -> Result.success(emptyList()) }

        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        controller.bindVod(makeVideo(), makeChannel(), "https://stream.kick.com/vod/100/master.m3u8", 0L)

        // Rapid double-seek: Seek #1 to 30s, immediately followed by Seek #2 to 120s
        playerPositionMs = 0L
        controller.onExplicitSeek(30_000L)
        val callsBeforeSecondSeek = dataSource.historyCalls.size
        controller.onExplicitSeek(120_000L)
        val expectedSecondIso = TvVodChatPolicy.formatUtcIsoMillis(
            baseStartMs + 120_000L - VodChatReplayBuffer.SEEK_BACKFILL_MS
        )
        assertEquals(expectedSecondIso, dataSource.historyCalls[callsBeforeSecondSeek].second)

        // Late onSeekCompleted from Seek #1 (30s) must NOT clear Seek #2's grace target (120s)
        playerPositionMs = 30_000L
        controller.onSeekCompleted(30_000L)
        val callsAfterSecondSeek = dataSource.historyCalls.size
        controller.runTick()
        assertEquals(callsAfterSecondSeek, dataSource.historyCalls.size)

        // Matching onSeekCompleted for Seek #2 (120s) clears the grace target cleanly
        playerPositionMs = 120_000L
        controller.onSeekCompleted(120_000L)
        controller.runTick()
        assertEquals(callsAfterSecondSeek, dataSource.historyCalls.size)

        // Seek performed while chat is hidden whose grace window expires before chat re-opens
        // falls back to actual playerPositionMs rather than stale pendingSeekTargetMs
        controller.updateEnvironment(isChatVisible = false, isPipMode = false, isActivityStarted = true)
        controller.onExplicitSeek(200_000L)
        nowMs += 2_000L // past SEEK_SETTLE_GRACE_MS (1500ms)
        playerPositionMs = 180_000L
        val callsBeforeReopen = dataSource.historyCalls.size
        controller.updateEnvironment(isChatVisible = true, isPipMode = false, isActivityStarted = true)
        val expectedLivePosIso = TvVodChatPolicy.formatUtcIsoMillis(
            baseStartMs + 180_000L - VodChatReplayBuffer.SEEK_BACKFILL_MS
        )
        assertEquals(expectedLivePosIso, dataSource.historyCalls[callsBeforeReopen].second)
    }

    private class FakeDataSource : TvVodChatReplayController.DataSource {
        val chatInfoCalls = mutableListOf<String>()
        val hlsProbeCalls = mutableListOf<String>()
        val historyCalls = mutableListOf<Pair<Long, String>>()

        var chatInfoHandler: suspend (String) -> VodChatInfoResult? = { null }
        var hlsStartHandler: suspend (String) -> Long? = { null }
        var historyHandler: suspend (Long, String) -> Result<List<ChatMessage>> = { _, _ -> Result.success(emptyList()) }

        override suspend fun fetchChatInfo(slug: String): VodChatInfoResult? {
            chatInfoCalls += slug
            return chatInfoHandler(slug)
        }

        override suspend fun probeHlsStartTimeMs(playbackUrl: String): Long? {
            hlsProbeCalls += playbackUrl
            return hlsStartHandler(playbackUrl)
        }

        override suspend fun fetchChatHistoryPage(channelId: Long, startTimeIso: String): Result<List<ChatMessage>> {
            historyCalls += (channelId to startTimeIso)
            return historyHandler(channelId, startTimeIso)
        }
    }

    private class FakeChatSink : TvVodChatReplayController.ChatSink {
        var vodModeActive: Boolean = false
        var badges: Map<Int, String> = emptyMap()
        val messages = mutableListOf<ChatMessage>()
        var clearCount: Int = 0

        override fun setVodMode(enabled: Boolean) {
            vodModeActive = enabled
        }

        override fun setSubscriberBadges(badges: Map<Int, String>) {
            this.badges = badges
        }

        override fun clearMessages() {
            clearCount++
            messages.clear()
        }

        override fun addMessages(messages: List<ChatMessage>, onCommit: () -> Unit) {
            this.messages.addAll(messages)
            onCommit()
        }
    }
}

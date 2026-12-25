package dev.xacnio.kciktv.mobile.ui.session

import dev.xacnio.kciktv.mobile.ui.chat.ChatroomSessionBinding
import dev.xacnio.kciktv.shared.data.model.ChatroomInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelSessionGuardTest {

    private data class FakeChatInfo(val channelId: Long, val chatroomId: Long, val slug: String)
    private data class FakeChatSettings(val slowModeSeconds: Int)

    @Test
    fun delayedChatInfoForA_arrivingAfterB_isRejectedAndDoesNotTouchB() = runBlocking {
        val guard = ChannelSessionGuard()
        var currentSlug: String? = "channel-a"
        var currentChannelId: Long? = null
        var connectedChannelId: Long? = null
        var disconnectedCount = 0
        val historyStartedFor = mutableListOf<Long>()
        val chatInfoLoadedFor = mutableListOf<Long>()
        val settingsLoadedFor = mutableListOf<Long>()

        val chatInfoA = CompletableDeferred<Result<FakeChatInfo>>()
        val chatInfoB = CompletableDeferred<Result<FakeChatInfo>>()

        val genA = guard.nextSession("channel-a")
        val jobA = launch(start = CoroutineStart.UNDISPATCHED) {
            guard.runGuardedChatInit(
                expectedGeneration = genA,
                expectedSlug = "channel-a",
                currentActivitySlug = { currentSlug },
                fetchChatInfo = { chatInfoA.await() },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = { chatInfoLoadedFor.add(it.channelId) },
                fetchChatSettings = { Result.success(FakeChatSettings(5)) },
                onChatSettingsLoaded = { info, _ -> settingsLoadedFor.add(info.channelId) },
                onSessionReady = { info ->
                    currentChannelId = info.channelId
                    if (connectedChannelId != null) disconnectedCount++
                    connectedChannelId = info.channelId
                    historyStartedFor.add(info.channelId)
                }
            )
        }

        // Switch to channel B (without even cancelling jobA, simulating a non-cancellable response delivery)
        currentSlug = "channel-b"
        val genB = guard.nextSession("channel-b")
        val jobB = launch(start = CoroutineStart.UNDISPATCHED) {
            guard.runGuardedChatInit(
                expectedGeneration = genB,
                expectedSlug = "channel-b",
                currentActivitySlug = { currentSlug },
                fetchChatInfo = { chatInfoB.await() },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = { chatInfoLoadedFor.add(it.channelId) },
                fetchChatSettings = { Result.success(FakeChatSettings(10)) },
                onChatSettingsLoaded = { info, _ -> settingsLoadedFor.add(info.channelId) },
                onSessionReady = { info ->
                    currentChannelId = info.channelId
                    if (connectedChannelId != null) disconnectedCount++
                    connectedChannelId = info.channelId
                    historyStartedFor.add(info.channelId)
                }
            )
        }

        // B responds first and connects
        chatInfoB.complete(Result.success(FakeChatInfo(channelId = 2L, chatroomId = 202L, slug = "channel-b")))
        jobB.join()
        assertEquals(2L, currentChannelId)
        assertEquals(2L, connectedChannelId)
        assertEquals(listOf(2L), historyStartedFor)

        // Delayed chatInfo for A arrives after B is already connected
        chatInfoA.complete(Result.success(FakeChatInfo(channelId = 1L, chatroomId = 101L, slug = "channel-a")))
        jobA.join()

        // B must remain intact; A must not have mutated state, disconnected B, or started A's history
        assertEquals(2L, currentChannelId)
        assertEquals(2L, connectedChannelId)
        assertEquals(0, disconnectedCount)
        assertEquals(listOf(2L), historyStartedFor)
        assertEquals(listOf(2L), chatInfoLoadedFor)
        assertEquals(listOf(2L), settingsLoadedFor)
    }

    @Test
    fun delayedChatSettingsForA_arrivingAfterB_isRejectedAndDoesNotDisconnectBOrStartAHistory() = runBlocking {
        val guard = ChannelSessionGuard()
        var currentSlug: String? = "channel-a"
        var currentChannelId: Long? = null
        var connectedChannelId: Long? = null
        var disconnectedCount = 0
        var appliedSettings: FakeChatSettings? = null
        val historyStartedFor = mutableListOf<Long>()

        val settingsA = CompletableDeferred<Result<FakeChatSettings>>()
        val settingsB = CompletableDeferred<Result<FakeChatSettings>>()

        val genA = guard.nextSession("channel-a")
        val jobA = launch(start = CoroutineStart.UNDISPATCHED) {
            guard.runGuardedChatInit(
                expectedGeneration = genA,
                expectedSlug = "channel-a",
                currentActivitySlug = { currentSlug },
                fetchChatInfo = { Result.success(FakeChatInfo(channelId = 1L, chatroomId = 101L, slug = "channel-a")) },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = {},
                fetchChatSettings = { settingsA.await() },
                onChatSettingsLoaded = { _, settings -> appliedSettings = settings },
                onSessionReady = { info ->
                    currentChannelId = info.channelId
                    if (connectedChannelId != null) disconnectedCount++
                    connectedChannelId = info.channelId
                    historyStartedFor.add(info.channelId)
                }
            )
        }

        // A is now suspended inside getChatSettings(1). Switch to B and let B complete.
        currentSlug = "channel-b"
        val genB = guard.nextSession("channel-b")
        val jobB = launch(start = CoroutineStart.UNDISPATCHED) {
            guard.runGuardedChatInit(
                expectedGeneration = genB,
                expectedSlug = "channel-b",
                currentActivitySlug = { currentSlug },
                fetchChatInfo = { Result.success(FakeChatInfo(channelId = 2L, chatroomId = 202L, slug = "channel-b")) },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = {},
                fetchChatSettings = { settingsB.await() },
                onChatSettingsLoaded = { _, settings -> appliedSettings = settings },
                onSessionReady = { info ->
                    currentChannelId = info.channelId
                    if (connectedChannelId != null) disconnectedCount++
                    connectedChannelId = info.channelId
                    historyStartedFor.add(info.channelId)
                }
            )
        }

        settingsB.complete(Result.success(FakeChatSettings(slowModeSeconds = 30)))
        jobB.join()
        assertEquals(2L, currentChannelId)
        assertEquals(2L, connectedChannelId)
        assertEquals(FakeChatSettings(30), appliedSettings)
        assertEquals(listOf(2L), historyStartedFor)

        // Now deliver A's delayed settings response
        settingsA.complete(Result.success(FakeChatSettings(slowModeSeconds = 5)))
        jobA.join()

        assertEquals(2L, currentChannelId)
        assertEquals(2L, connectedChannelId)
        assertEquals(0, disconnectedCount)
        assertEquals(FakeChatSettings(30), appliedSettings)
        assertEquals(listOf(2L), historyStartedFor)
    }

    @Test
    fun switchAToBToA_rejectsFirstAStaleResponsesAndAcceptsSecondAFreshGeneration() = runBlocking {
        val guard = ChannelSessionGuard()
        var currentSlug: String? = "channel-a"
        val appliedSlowModes = mutableListOf<Int>()
        val readyChatrooms = mutableListOf<Long>()

        val firstASettings = CompletableDeferred<Result<FakeChatSettings>>()
        val secondASettings = CompletableDeferred<Result<FakeChatSettings>>()

        // 1) Visit A (generation 1)
        val genA1 = guard.nextSession("channel-a")
        val jobA1 = launch(start = CoroutineStart.UNDISPATCHED) {
            guard.runGuardedChatInit(
                expectedGeneration = genA1,
                expectedSlug = "channel-a",
                currentActivitySlug = { currentSlug },
                fetchChatInfo = { Result.success(FakeChatInfo(channelId = 1L, chatroomId = 101L, slug = "channel-a")) },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = {},
                fetchChatSettings = { firstASettings.await() },
                onChatSettingsLoaded = { _, settings -> appliedSlowModes.add(settings.slowModeSeconds) },
                onSessionReady = { info -> readyChatrooms.add(info.chatroomId) }
            )
        }

        // 2) Switch to B (generation 2)
        currentSlug = "channel-b"
        val genB = guard.nextSession("channel-b")
        assertTrue(genB > genA1)
        assertFalse(guard.isSessionActive(genA1, "channel-a", currentSlug))

        // 3) Switch back to A (generation 3) — slug is "channel-a" again!
        currentSlug = "channel-a"
        val genA2 = guard.nextSession("channel-a")
        assertTrue(genA2 > genB)
        assertFalse(guard.isSessionActive(genA1, "channel-a", currentSlug))
        assertTrue(guard.isSessionActive(genA2, "channel-a", currentSlug))

        val jobA2 = launch(start = CoroutineStart.UNDISPATCHED) {
            guard.runGuardedChatInit(
                expectedGeneration = genA2,
                expectedSlug = "channel-a",
                currentActivitySlug = { currentSlug },
                fetchChatInfo = { Result.success(FakeChatInfo(channelId = 1L, chatroomId = 199L, slug = "channel-a")) },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = {},
                fetchChatSettings = { secondASettings.await() },
                onChatSettingsLoaded = { _, settings -> appliedSlowModes.add(settings.slowModeSeconds) },
                onSessionReady = { info -> readyChatrooms.add(info.chatroomId) }
            )
        }

        // Stale A#1 response arrives while current channel IS "channel-a" — must be rejected
        firstASettings.complete(Result.success(FakeChatSettings(slowModeSeconds = 11)))
        jobA1.join()
        assertTrue(appliedSlowModes.isEmpty())
        assertTrue(readyChatrooms.isEmpty())

        // Fresh A#2 response arrives — must be accepted
        secondASettings.complete(Result.success(FakeChatSettings(slowModeSeconds = 22)))
        jobA2.join()
        assertEquals(listOf(22), appliedSlowModes)
        assertEquals(listOf(199L), readyChatrooms)
    }

    @Test
    fun cancellationExceptionFromSettings_isRethrownAndNeverFallsThroughToConnect() = runBlocking {
        val guard = ChannelSessionGuard()
        val genA = guard.nextSession("channel-a")
        var sessionReadyCalled = false
        var caughtCancellation = false

        // Case 1: Repository wraps CancellationException inside Result.failure(...)
        try {
            guard.runGuardedChatInit<FakeChatInfo, FakeChatSettings>(
                expectedGeneration = genA,
                expectedSlug = "channel-a",
                currentActivitySlug = { "channel-a" },
                fetchChatInfo = { Result.success(FakeChatInfo(1L, 101L, "channel-a")) },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = {},
                fetchChatSettings = { Result.failure(CancellationException("cancelled in repo")) },
                onChatSettingsLoaded = { _, _ -> },
                onSessionReady = { sessionReadyCalled = true }
            )
        } catch (e: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
        assertFalse(sessionReadyCalled)

        // Case 2: fetchChatSettings throws CancellationException directly
        caughtCancellation = false
        try {
            guard.runGuardedChatInit<FakeChatInfo, FakeChatSettings>(
                expectedGeneration = genA,
                expectedSlug = "channel-a",
                currentActivitySlug = { "channel-a" },
                fetchChatInfo = { Result.success(FakeChatInfo(1L, 101L, "channel-a")) },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = {},
                fetchChatSettings = { throw CancellationException("direct cancel") },
                onChatSettingsLoaded = { _, _ -> },
                onSessionReady = { sessionReadyCalled = true }
            )
        } catch (e: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
        assertFalse(sessionReadyCalled)
    }

    @Test
    fun settingsNonCancellationError_proceedsOnlyIfSessionStillActive() = runBlocking {
        val guard = ChannelSessionGuard()
        var currentSlug: String? = "channel-a"
        var readyCount = 0
        var errorCount = 0

        // Still active -> resiliently connects even if settings endpoint fails
        val genActive = guard.nextSession("channel-a")
        val ranActive = guard.runGuardedChatInit<FakeChatInfo, FakeChatSettings>(
            expectedGeneration = genActive,
            expectedSlug = "channel-a",
            currentActivitySlug = { currentSlug },
            fetchChatInfo = { Result.success(FakeChatInfo(1L, 101L, "channel-a")) },
            channelIdOf = { it.channelId },
            onChatInfoLoaded = {},
            fetchChatSettings = { throw IllegalStateException("transient 500") },
            onChatSettingsLoaded = { _, _ -> },
            onChatSettingsError = { errorCount++ },
            onSessionReady = { readyCount++ }
        )
        assertTrue(ranActive)
        assertEquals(1, errorCount)
        assertEquals(1, readyCount)

        // Switched away before settings error returns -> must NOT connect stale channel
        val genStale = guard.nextSession("channel-a")
        val ranStale = guard.runGuardedChatInit<FakeChatInfo, FakeChatSettings>(
            expectedGeneration = genStale,
            expectedSlug = "channel-a",
            currentActivitySlug = { currentSlug },
            fetchChatInfo = { Result.success(FakeChatInfo(1L, 101L, "channel-a")) },
            channelIdOf = { it.channelId },
            onChatInfoLoaded = {},
            fetchChatSettings = {
                currentSlug = "channel-b"
                guard.nextSession("channel-b")
                throw IllegalStateException("late failure")
            },
            onChatSettingsLoaded = { _, _ -> },
            onChatSettingsError = { errorCount++ },
            onSessionReady = { readyCount++ }
        )
        assertFalse(ranStale)
        assertEquals(2, errorCount)
        assertEquals(1, readyCount)
    }

    @Test
    fun changingRooms_neverSendsToAWhileWaitingForBOrAfterItsSettingsFail() = runBlocking {
        val guard = ChannelSessionGuard()
        val binding = ChatroomSessionBinding()
        val roomA = ChatroomInfo(101L, "channel", false, false, false, false, 0, 0, null)
        val roomB = roomA.copy(id = 202L)
        val generationA = guard.nextSession("channel-a")
        binding.bind(roomA, 101L)
        val queued = binding.sendDestination(generationA, true)
        val generationB = guard.nextSession("channel-b")
        binding.clear()

        class FakeRepository {
            val chatInfo = CompletableDeferred<Result<FakeChatInfo>>()
            val settings = CompletableDeferred<Result<FakeChatSettings>>()
            val sentTo = mutableListOf<Long>()
            fun sendChatMessage(id: Long) { sentTo += id }
        }
        val repository = FakeRepository()
        fun destination() = binding.sendDestination(
            generationB, guard.isSessionActive(generationB, "channel-b", "channel-b")
        )
        fun send() { destination()?.let { repository.sendChatMessage(it.chatroomId) } }

        var connected: Long? = null
        val init = launch(start = CoroutineStart.UNDISPATCHED) {
            guard.runGuardedChatInit(
                expectedGeneration = generationB,
                expectedSlug = "channel-b",
                currentActivitySlug = { "channel-b" },
                fetchChatInfo = { repository.chatInfo.await() },
                channelIdOf = { it.channelId },
                onChatInfoLoaded = { binding.bind(roomB, it.chatroomId) },
                fetchChatSettings = { repository.settings.await() },
                onChatSettingsLoaded = { _, _ -> error("settings should not load") },
                onSessionReady = { connected = it.chatroomId }
            )
        }
        send()
        assertTrue(repository.sentTo.isEmpty())
        repository.chatInfo.complete(Result.success(FakeChatInfo(20L, 202L, "channel-b")))
        kotlinx.coroutines.yield()
        assertFalse(queued == destination())
        binding.refineOrClear(roomA)
        send()
        assertEquals(listOf(202L), repository.sentTo)
        repository.settings.complete(Result.failure(IllegalStateException("settings unavailable")))
        init.join()
        assertEquals(202L, connected)
        send()
        assertEquals(listOf(202L, 202L), repository.sentTo)
    }

    @Test
    fun vodClipAccountSwitchAndPlayerClose_invalidateSessionAndRejectStaleResponses() = runBlocking {
        val guard = ChannelSessionGuard()
        var currentSlug: String? = "Channel-A"
        var isLive = true
        var authToken: String? = "token-account-1"

        val gen = guard.nextSession("channel-a", authToken)
        assertTrue(
            guard.isSessionActive(
                expectedGeneration = gen,
                expectedSlug = "CHANNEL-A",
                currentActivityChannelSlug = currentSlug,
                isLivePlayback = isLive,
                currentAuthToken = authToken
            )
        )

        // Switching to a clip/VOD of the SAME channel rejects live chat session even before invalidate()
        isLive = false
        assertFalse(
            guard.isSessionActive(
                expectedGeneration = gen,
                expectedSlug = "channel-a",
                currentActivityChannelSlug = currentSlug,
                isLivePlayback = isLive,
                currentAuthToken = authToken
            )
        )
        isLive = true

        // Account token change rejects old-account session even for same channel
        authToken = "token-account-2"
        assertFalse(
            guard.isSessionActive(
                expectedGeneration = gen,
                expectedSlug = "channel-a",
                currentActivityChannelSlug = currentSlug,
                isLivePlayback = isLive,
                currentAuthToken = authToken
            )
        )

        // Explicit invalidate (player close / disconnect / clip switch) bumps generation and clears active slug
        val gen2 = guard.nextSession("channel-a", authToken)
        assertTrue(guard.isSessionActive(gen2, "channel-a", currentSlug, isLive, authToken))
        val invalidatedGen = guard.invalidate()
        assertTrue(invalidatedGen > gen2)
        assertNull(guard.activeChannelSlug)
        assertFalse(guard.isSessionActive(gen2, "channel-a", currentSlug, isLive, authToken))
    }
}

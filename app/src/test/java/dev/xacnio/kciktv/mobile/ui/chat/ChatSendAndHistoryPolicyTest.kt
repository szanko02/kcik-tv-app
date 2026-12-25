package dev.xacnio.kciktv.mobile.ui.chat

import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.data.model.ChatMetadata
import dev.xacnio.kciktv.shared.data.model.ChatSender
import dev.xacnio.kciktv.shared.data.model.ChatroomInfo
import dev.xacnio.kciktv.shared.data.model.MessageType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSendAndHistoryPolicyTest {

    @Test
    fun chatroomDestination_isRequiredAndMustBeCurrentSessionBound() {
        val binding = ChatroomSessionBinding()
        assertNull(binding.sendDestination(1L, true))
        binding.bind(null, 0L)
        assertNull(binding.sendDestination(1L, true))
        binding.bind(null, 202L)
        assertNull(binding.sendDestination(1L, false))
        val target = binding.sendDestination(1L, true)
        assertEquals(202L, target?.chatroomId)
        assertFalse(target == binding.sendDestination(2L, true))
    }

    @Test
    fun chatroomBinding_resetsOldRoomAndRejectsLateOtherRoomUpdates() {
        val binding = ChatroomSessionBinding()
        val roomA = ChatroomInfo(101L, "channel", false, false, false, false, 0, 0, null)
        val roomB = ChatroomInfo(202L, "channel", true, false, false, false, 4, 0, null)

        binding.bind(roomA, 101L)
        assertEquals(101L, binding.chatroomId)

        binding.clear()
        binding.refineOrClear(roomA)
        assertNull(binding.chatroomId)
        binding.bind(roomA, 202L)
        assertNull(binding.sendDestination(2L, true))

        binding.bind(roomB, 202L)
        binding.refineOrClear(roomA)
        assertEquals(202L, binding.chatroomId)
        assertEquals(roomB, binding.chatroom)

        binding.refineOrClear(null)
        assertNull(binding.sendDestination(2L, true))
    }

    private val knownCommands = setOf("clear", "ban", "unban", "timeout", "slow")
    private val isKnownCommand: (String) -> Boolean = { input ->
        val name = input.trim().split(" ", limit = 2)[0].drop(1).lowercase()
        name in knownCommands
    }

    @Test
    fun resolveSendAction_blankInput_ignored() {
        assertEquals(ChatSendAction.IGNORE_EMPTY, ChatSendPolicy.resolveSendAction("", true, isKnownCommand))
        assertEquals(ChatSendAction.IGNORE_EMPTY, ChatSendPolicy.resolveSendAction("   \n\t ", false, isKnownCommand))
    }

    @Test
    fun resolveSendAction_copyAndSendSlashMessages_neverExecuteCommandOrSendDirectly() {
        assertEquals(
            ChatSendAction.INSERT_INTO_EDITOR,
            ChatSendPolicy.resolveSendAction("/clear", allowCommands = false, isKnownCommand = isKnownCommand)
        )
        assertEquals(
            ChatSendAction.INSERT_INTO_EDITOR,
            ChatSendPolicy.resolveSendAction("  /ban alice", allowCommands = false, isKnownCommand = isKnownCommand)
        )
        assertEquals(
            ChatSendAction.INSERT_INTO_EDITOR,
            ChatSendPolicy.resolveSendAction("/timeout bob 60", allowCommands = false, isKnownCommand = isKnownCommand)
        )
        assertEquals(
            ChatSendAction.INSERT_INTO_EDITOR,
            ChatSendPolicy.resolveSendAction("/unknowncmd", allowCommands = false, isKnownCommand = isKnownCommand)
        )
    }

    @Test
    fun resolveSendAction_copyAndSendSlashWithExistingDraft_preservesDraftCopiedOnly() {
        assertEquals(
            ChatSendAction.KEEP_DRAFT_COPIED_ONLY,
            ChatSendPolicy.resolveSendAction(
                message = "/clear",
                allowCommands = false,
                isKnownCommand = isKnownCommand,
                hasExistingDraft = true
            )
        )
        assertEquals(
            ChatSendAction.KEEP_DRAFT_COPIED_ONLY,
            ChatSendPolicy.resolveSendAction(
                message = "  /ban alice",
                allowCommands = false,
                isKnownCommand = isKnownCommand,
                hasExistingDraft = true
            )
        )
        assertEquals(
            ChatSendAction.KEEP_DRAFT_COPIED_ONLY,
            ChatSendPolicy.resolveSendAction(
                message = "/unknowncmd",
                allowCommands = false,
                isKnownCommand = isKnownCommand,
                hasExistingDraft = true
            )
        )
        // Non-command Copy & Send still sends directly without disturbing draft/reply/celebration
        assertEquals(
            ChatSendAction.SEND_MESSAGE,
            ChatSendPolicy.resolveSendAction(
                message = "hello chat",
                allowCommands = false,
                isKnownCommand = isKnownCommand,
                hasExistingDraft = true
            )
        )
        // Explicit user send still executes commands regardless of draft flag
        assertEquals(
            ChatSendAction.EXECUTE_COMMAND,
            ChatSendPolicy.resolveSendAction(
                message = "/clear",
                allowCommands = true,
                isKnownCommand = isKnownCommand,
                hasExistingDraft = true
            )
        )
    }

    @Test
    fun resolveSendAction_explicitSend_executesKnownCommandsAndSendsOtherText() {
        assertEquals(
            ChatSendAction.EXECUTE_COMMAND,
            ChatSendPolicy.resolveSendAction("/clear", allowCommands = true, isKnownCommand = isKnownCommand)
        )
        assertEquals(
            ChatSendAction.EXECUTE_COMMAND,
            ChatSendPolicy.resolveSendAction("  /ban alice", allowCommands = true, isKnownCommand = isKnownCommand)
        )
        assertEquals(
            ChatSendAction.SEND_MESSAGE,
            ChatSendPolicy.resolveSendAction("/hello", allowCommands = true, isKnownCommand = isKnownCommand)
        )
        assertEquals(
            ChatSendAction.SEND_MESSAGE,
            ChatSendPolicy.resolveSendAction("hello chat", allowCommands = true, isKnownCommand = isKnownCommand)
        )
        assertEquals(
            ChatSendAction.SEND_MESSAGE,
            ChatSendPolicy.resolveSendAction("hello chat", allowCommands = false, isKnownCommand = isKnownCommand)
        )
    }

    @Test
    fun fetchUntilVisible_firstPageHasVisibleMessages_stopsAfterOnePage() = runBlocking {
        val requestedCursors = mutableListOf<String?>()
        val result = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = null,
            fetchPage = { cursor ->
                requestedCursors.add(cursor)
                Result.success(ChatHistoryPageResult(listOf("ok"), "c1", rawCount = 1))
            },
            filterMessages = { it }
        )

        val fetched = result.getOrThrow()
        assertEquals(listOf<String?>(null), requestedCursors)
        assertEquals(listOf("ok"), fetched.messages)
        assertEquals("c1", fetched.lastCursor)
        assertTrue(fetched.hasMore)
        assertEquals(1, fetched.pagesFetched)
    }

    @Test
    fun fetchUntilVisible_firstPageFullyFiltered_advancesAndPreservesCursor() = runBlocking {
        val requestedCursors = mutableListOf<String?>()
        val result = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = null,
            fetchPage = { cursor ->
                requestedCursors.add(cursor)
                when (cursor) {
                    null -> Result.success(ChatHistoryPageResult(listOf("blocked1", "blocked2"), "c1", rawCount = 2))
                    "c1" -> Result.success(ChatHistoryPageResult(listOf("blocked3", "visible"), "c2", rawCount = 2))
                    else -> error("Unexpected cursor: $cursor")
                }
            },
            filterMessages = { msgs -> msgs.filterNot { it.startsWith("blocked") } }
        )

        val fetched = result.getOrThrow()
        assertEquals(listOf(null, "c1"), requestedCursors)
        assertEquals(listOf("visible"), fetched.messages)
        assertEquals("c2", fetched.lastCursor)
        assertTrue(fetched.hasMore)
        assertEquals(2, fetched.pagesFetched)
    }

    @Test
    fun fetchUntilVisible_allPagesFiltered_respectsMaxPagesAndPreservesCursor() = runBlocking {
        val requestedCursors = mutableListOf<String?>()
        var pageIndex = 0
        val result = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = null,
            maxPages = 5,
            fetchPage = { cursor ->
                requestedCursors.add(cursor)
                pageIndex++
                Result.success(ChatHistoryPageResult(listOf("blocked_$pageIndex"), "c$pageIndex", rawCount = 1))
            },
            filterMessages = { emptyList() }
        )

        val fetched = result.getOrThrow()
        assertEquals(5, requestedCursors.size)
        assertEquals(listOf(null, "c1", "c2", "c3", "c4"), requestedCursors)
        assertTrue(fetched.messages.isEmpty())
        assertEquals("c5", fetched.lastCursor)
        assertTrue(fetched.hasMore)
        assertEquals(5, fetched.pagesFetched)
    }

    @Test
    fun fetchUntilVisible_repeatingCursor_stopsAndMarksEnd() = runBlocking {
        val requestedCursors = mutableListOf<String?>()
        val result = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = "c0",
            fetchPage = { cursor ->
                requestedCursors.add(cursor)
                when (cursor) {
                    "c0" -> Result.success(ChatHistoryPageResult(listOf("blocked"), "c1", rawCount = 1))
                    "c1" -> Result.success(ChatHistoryPageResult(listOf("blocked"), "c1", rawCount = 1))
                    else -> error("Unexpected cursor: $cursor")
                }
            },
            filterMessages = { emptyList() }
        )

        val fetched = result.getOrThrow()
        assertEquals(listOf("c0", "c1"), requestedCursors)
        assertTrue(fetched.messages.isEmpty())
        assertEquals("c1", fetched.lastCursor)
        assertFalse(fetched.hasMore)
        assertEquals(2, fetched.pagesFetched)
    }

    @Test
    fun fetchUntilVisible_nullCursorOrEmptyRawPage_stopsAndMarksEnd() = runBlocking {
        val nullCursorResult = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = null,
            fetchPage = {
                Result.success(ChatHistoryPageResult(listOf("visible"), null, rawCount = 1))
            },
            filterMessages = { it }
        ).getOrThrow()
        assertEquals(listOf("visible"), nullCursorResult.messages)
        assertNull(nullCursorResult.lastCursor)
        assertFalse(nullCursorResult.hasMore)

        val emptyRawResult = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = null,
            fetchPage = {
                Result.success(ChatHistoryPageResult(emptyList<String>(), "c_next", rawCount = 0))
            },
            filterMessages = { it }
        ).getOrThrow()
        assertTrue(emptyRawResult.messages.isEmpty())
        assertEquals("c_next", emptyRawResult.lastCursor)
        assertFalse(emptyRawResult.hasMore)
    }

    @Test
    fun fetchUntilVisible_propagatesFailure() = runBlocking {
        val failure = IllegalStateException("network down")
        val result = ChatHistoryPaginator.fetchUntilVisible<String>(
            initialCursor = null,
            fetchPage = { Result.failure(failure) },
            filterMessages = { it }
        )
        assertTrue(result.isFailure)
        assertEquals(failure, result.exceptionOrNull())
    }

    @Test
    fun emptyAfterFiveHiddenPages_allowsManualLoadMoreFromSavedCursorAndReachesPageSix() = runBlocking {
        val requestedCursors = mutableListOf<String?>()
        val pages = mapOf<String?, ChatHistoryPageResult<String>>(
            null to ChatHistoryPageResult(listOf("blocked_1"), "c1", rawCount = 1),
            "c1" to ChatHistoryPageResult(listOf("blocked_2"), "c2", rawCount = 1),
            "c2" to ChatHistoryPageResult(listOf("blocked_3"), "c3", rawCount = 1),
            "c3" to ChatHistoryPageResult(listOf("blocked_4"), "c4", rawCount = 1),
            "c4" to ChatHistoryPageResult(listOf("blocked_5"), "c5", rawCount = 1),
            "c5" to ChatHistoryPageResult(listOf("visible_page_6"), "c6", rawCount = 1)
        )

        val initial = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = null,
            maxPages = ChatHistoryPaginator.DEFAULT_MAX_PAGES,
            fetchPage = { cursor ->
                requestedCursors.add(cursor)
                Result.success(pages.getValue(cursor))
            },
            filterMessages = { msgs -> msgs.filterNot { it.startsWith("blocked_") } }
        ).getOrThrow()

        assertTrue(initial.messages.isEmpty())
        assertEquals("c5", initial.lastCursor)
        assertTrue(initial.hasMore)
        assertEquals(5, initial.pagesFetched)

        // Empty list with remaining cursor must expose LOAD_MORE and resolve saved cursor even with 0 adapter items
        assertTrue(
            ChatHistoryPaginator.canLoadMoreFromEmptyState(
                itemCount = 0,
                hasMoreHistory = initial.hasMore,
                lastRequestedCursor = initial.lastCursor,
                isHistoryLoading = false
            )
        )
        assertEquals(
            ChatEmptyStateAction.LOAD_MORE,
            ChatHistoryPaginator.resolveEmptyStateAction(
                itemCount = 0,
                hasMoreHistory = initial.hasMore,
                lastRequestedCursor = initial.lastCursor,
                isHistoryLoading = false
            )
        )
        assertEquals(
            ChatEmptyStateAction.LOADING_MORE,
            ChatHistoryPaginator.resolveEmptyStateAction(
                itemCount = 0,
                hasMoreHistory = initial.hasMore,
                lastRequestedCursor = initial.lastCursor,
                isHistoryLoading = true
            )
        )
        assertFalse(
            ChatHistoryPaginator.canLoadMoreFromEmptyState(
                itemCount = 0,
                hasMoreHistory = initial.hasMore,
                lastRequestedCursor = initial.lastCursor,
                isHistoryLoading = true
            )
        )

        val nextCursor = ChatHistoryPaginator.resolveOlderCursor(
            lastRequestedCursor = initial.lastCursor,
            oldestMessageCreatedAt = null
        )
        assertEquals("c5", nextCursor)

        val secondBatch = ChatHistoryPaginator.fetchUntilVisible(
            initialCursor = nextCursor,
            maxPages = ChatHistoryPaginator.DEFAULT_MAX_PAGES,
            fetchPage = { cursor ->
                requestedCursors.add(cursor)
                Result.success(pages.getValue(cursor))
            },
            filterMessages = { msgs -> msgs.filterNot { it.startsWith("blocked_") } }
        ).getOrThrow()

        assertEquals(listOf("visible_page_6"), secondBatch.messages)
        assertEquals("c6", secondBatch.lastCursor)
        assertEquals(listOf(null, "c1", "c2", "c3", "c4", "c5"), requestedCursors)
        assertEquals(
            ChatEmptyStateAction.HIDDEN,
            ChatHistoryPaginator.resolveEmptyStateAction(
                itemCount = secondBatch.messages.size,
                hasMoreHistory = secondBatch.hasMore,
                lastRequestedCursor = secondBatch.lastCursor,
                isHistoryLoading = false
            )
        )
        assertEquals(
            ChatEmptyStateAction.NO_MESSAGES,
            ChatHistoryPaginator.resolveEmptyStateAction(
                itemCount = 0,
                hasMoreHistory = false,
                lastRequestedCursor = "c6",
                isHistoryLoading = false
            )
        )
        assertEquals(
            ChatEmptyStateAction.NO_MESSAGES,
            ChatHistoryPaginator.resolveEmptyStateAction(
                itemCount = 0,
                hasMoreHistory = true,
                lastRequestedCursor = null,
                isHistoryLoading = false
            )
        )
    }

    @Test
    fun chatHistorySessionGuard_rejectsStaleResponsesAfterChannelSwitchOrReset() {
        val guard = ChatHistorySessionGuard()
        val channelAGen = guard.nextSession(100L)

        assertTrue(guard.isValid(channelAGen, expectedChannelId = 100L, currentActivityChannelId = 100L))
        assertFalse(guard.isValid(channelAGen, expectedChannelId = 100L, currentActivityChannelId = 200L))

        // Channel switch reset invalidates in-flight channel A session immediately
        val invalidatedGen = guard.invalidate()
        assertTrue(invalidatedGen > channelAGen)
        assertFalse(guard.isValid(channelAGen, expectedChannelId = 100L, currentActivityChannelId = 100L))

        // Starting channel B advances generation and binds activeChannelId to 200L
        val channelBGen = guard.nextSession(200L)
        assertTrue(channelBGen > invalidatedGen)
        assertFalse(guard.isValid(channelAGen, expectedChannelId = 100L, currentActivityChannelId = 200L))
        assertFalse(guard.isValid(channelBGen, expectedChannelId = 100L, currentActivityChannelId = 200L))
        assertTrue(guard.isValid(channelBGen, expectedChannelId = 200L, currentActivityChannelId = 200L))
    }

    @Test
    fun pinnedMessageFilterPolicy_blocksWordsUsersBotsAndRespectsLiveToggle() {
        val pinnedFromUser = ChatMessage(
            id = "pin-1",
            content = "Check out this SCAM link!",
            sender = ChatSender(1L, "Alice", null, emptyList()),
            type = MessageType.CHAT
        )
        val pinnedFromBot = ChatMessage(
            id = "pin-2",
            content = "Follow the channel!",
            sender = ChatSender(2L, "BotRix", null, emptyList()),
            type = MessageType.CHAT
        )

        // Initially no filters -> allowed
        assertNotNull(
            PinnedMessageFilterPolicy.filterPinnedMessage(
                message = pinnedFromUser,
                blockedWords = emptyList(),
                blockedUsers = emptySet(),
                hideBots = false
            )
        )

        // Blocked word -> hidden (live filter enabled)
        assertNull(
            PinnedMessageFilterPolicy.filterPinnedMessage(
                message = pinnedFromUser,
                blockedWords = listOf("scam"),
                blockedUsers = emptySet(),
                hideBots = false
            )
        )

        // Blocked sender -> hidden
        assertNull(
            PinnedMessageFilterPolicy.filterPinnedMessage(
                message = pinnedFromUser,
                blockedWords = emptyList(),
                blockedUsers = setOf("alice"),
                hideBots = false
            )
        )

        // Blocked pinner username -> hidden
        assertNull(
            PinnedMessageFilterPolicy.filterPinnedMessage(
                message = pinnedFromUser,
                pinnedByUsername = "@BlockedMod",
                blockedWords = emptyList(),
                blockedUsers = setOf("blockedmod"),
                hideBots = false
            )
        )

        // Bot filter toggle on/off
        assertNotNull(
            PinnedMessageFilterPolicy.filterPinnedMessage(
                message = pinnedFromBot,
                blockedWords = emptyList(),
                blockedUsers = emptySet(),
                hideBots = false
            )
        )
        assertNull(
            PinnedMessageFilterPolicy.filterPinnedMessage(
                message = pinnedFromBot,
                blockedWords = emptyList(),
                blockedUsers = emptySet(),
                hideBots = true
            )
        )
    }

    @Test
    fun pinnedMessageFilterPolicy_replyToHiddenMessage_sanitizesQuoteOrHidesIfReplyBlocked() {
        val cleanReplyToBlocked = ChatMessage(
            id = "pin-reply-1",
            content = "Great point everyone!",
            sender = ChatSender(10L, "ModUser", null, emptyList()),
            type = MessageType.CHAT,
            metadata = ChatMetadata(
                originalSender = ChatSender(20L, "TrollUser", null, emptyList()),
                originalMessageContent = "buy scam coins",
                originalMessageId = "hidden-1"
            )
        )

        val filtered = PinnedMessageFilterPolicy.filterPinnedMessage(
            message = cleanReplyToBlocked,
            blockedWords = listOf("scam"),
            blockedUsers = setOf("trolluser"),
            hideBots = true
        )
        assertNotNull(filtered)
        assertEquals("Great point everyone!", filtered!!.content)
        assertNull(filtered.metadata)

        val blockedReplyToClean = ChatMessage(
            id = "pin-reply-2",
            content = "visit scam site",
            sender = ChatSender(20L, "TrollUser", null, emptyList()),
            type = MessageType.CHAT,
            metadata = ChatMetadata(
                originalSender = ChatSender(10L, "ModUser", null, emptyList()),
                originalMessageContent = "welcome",
                originalMessageId = "clean-1"
            )
        )
        assertNull(
            PinnedMessageFilterPolicy.filterPinnedMessage(
                message = blockedReplyToClean,
                blockedWords = listOf("scam"),
                blockedUsers = setOf("trolluser"),
                hideBots = true
            )
        )
    }
}

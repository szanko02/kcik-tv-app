package dev.xacnio.kciktv.mobile.ui.channel

import dev.xacnio.kciktv.shared.data.model.ChannelUserMeResponse
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelLoadRequestTest {
    private val request = ChannelLoadRequest(4L, "channel-a", "token-a", 10L, "alice")
    private val chatInfo = CompletableDeferred<Result<ChannelRepository.ChatInfo>>()
    private val me = CompletableDeferred<Result<ChannelUserMeResponse>>()
    private val prefetch = ChannelPrefetch(request, chatInfo, me)

    @Test
    fun repeatedSelectionOfSameSlug_invalidatesFirstRequest() {
        val next = ChannelLoadRequest(5L, "channel-a", "token-a", 10L, "alice")
        assertFalse(request.isSelectionCurrent(5L))
        assertTrue(next.isSelectionCurrent(5L))
    }

    @Test
    fun sameAccountAndChannel_reuseBothRequests() {
        val owned = prefetch.forSession("CHANNEL-A", "token-a", 10L, "alice")
        assertSame(chatInfo, owned?.chatInfo)
        assertSame(me, owned?.userMe)
    }

    @Test
    fun accountSwitchBeforeChannelDetails_discardsBothRequests() {
        assertNull(prefetch.forSession("channel-a", "token-b", 20L, "bob"))
        assertTrue(chatInfo.isCancelled)
        assertTrue(me.isCancelled)
    }

    @Test
    fun completedRequestForAnotherChannelOrAccount_isNeverUsed() {
        me.complete(Result.failure(IllegalStateException("old response")))
        assertNull(prefetch.forSession("channel-b", "token-a", 10L, "alice"))
        assertFalse(request.canUsePrefetch("channel-a", "new-token", 10L, "alice"))
        assertFalse(request.canUsePrefetch("channel-a", "token-a", 20L, "alice"))
        assertFalse(request.canUsePrefetch("channel-a", "token-a", 10L, "bob"))
        assertFalse(request.canUsePrefetch("channel-a", null, 0L, null))
    }
}

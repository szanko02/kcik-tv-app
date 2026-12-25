package dev.xacnio.kciktv.shared.data.repository

import dev.xacnio.kciktv.shared.data.model.ChannelInfo
import dev.xacnio.kciktv.shared.data.model.FollowedChannelItem
import dev.xacnio.kciktv.shared.data.model.FollowedChannelsResponse
import dev.xacnio.kciktv.shared.data.model.LiveStreamItem
import dev.xacnio.kciktv.shared.worker.LiveCheckFailure
import dev.xacnio.kciktv.shared.worker.LiveCheckFailureAction
import dev.xacnio.kciktv.shared.worker.classifyLiveCheckFailure
import dev.xacnio.kciktv.shared.worker.resolveLiveCheckFailureAction
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class FollowingNotificationsFetchTest {

    private fun liveItem(id: String, slug: String) = LiveStreamItem(
        id = id,
        title = "Live $slug",
        sessionTitle = null,
        viewerCount = 100,
        viewers = null,
        thumbnail = null,
        startTime = null,
        channel = ChannelInfo(
            id = 10L,
            slug = slug,
            username = slug,
            profilePic = null,
            verified = false,
            user = null
        ),
        category = null,
        categories = null,
        language = "en",
        isMature = false,
        tags = null
    )

    private fun v2Channel(slug: String, isLive: Boolean) = FollowedChannelItem(
        isLive = isLive,
        profilePicture = null,
        bannerPicture = null,
        channelSlug = slug,
        viewerCount = if (isLive) 50 else 0,
        categoryName = "Just Chatting",
        userUsername = slug,
        sessionTitle = if (isLive) "Streaming" else null
    )

    private fun <T> httpErr(code: Int): Response<T> =
        Response.error(code, "".toResponseBody(null))

    @Test
    fun v1Success_returnsLiveChannelsWithoutCallingV2OrSessionCheck() = runBlocking {
        var v2Calls = 0
        var sessionCalls = 0

        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { Response.success(listOf(liveItem("1", "alice"))) },
            v2Call = {
                v2Calls++
                Response.success(FollowedChannelsResponse(null, emptyList()))
            },
            sessionCheckCall = {
                sessionCalls++
                Response.success("ok")
            }
        )

        assertTrue(result.isSuccess)
        assertEquals(listOf("alice"), result.getOrThrow().map { it.slug })
        assertEquals(0, v2Calls)
        assertEquals(0, sessionCalls)
    }

    @Test
    fun v1Unauthorized_v2Success_returnsLiveOnlyChannelsWithoutCancelling() = runBlocking {
        var sessionCalls = 0

        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = {
                Response.success(
                    FollowedChannelsResponse(
                        nextCursor = null,
                        channels = listOf(v2Channel("bob", true), v2Channel("offline_user", false))
                    )
                )
            },
            sessionCheckCall = {
                sessionCalls++
                Response.success("ok")
            }
        )

        assertTrue(result.isSuccess)
        assertEquals(listOf("bob"), result.getOrThrow().map { it.slug })
        assertEquals(0, sessionCalls)
    }

    @Test
    fun v1Unauthorized_v2Transient500_returnsTransientNotUnauthorized() = runBlocking {
        var sessionCalls = 0

        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { httpErr(500) },
            sessionCheckCall = {
                sessionCalls++
                Response.success("ok")
            }
        )

        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()!!
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(err))
        assertEquals(500, (err as HttpException).code())
        assertEquals(0, sessionCalls)
    }

    @Test
    fun v1Unauthorized_v2NullBody_returnsIoErrorNotUnauthorized() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { Response.success(null) },
            sessionCheckCall = { Response.success("ok") }
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(result.exceptionOrNull()!!))
    }

    @Test
    fun v1Unauthorized_v2Unauthorized_sessionValid_doesNotCancel() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { Response.success("valid-user") }
        )

        assertTrue(result.isFailure)
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(result.exceptionOrNull()!!))
    }

    @Test
    fun v1Unauthorized_v2Unauthorized_session500_returnsTransient() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { httpErr<String>(500) }
        )

        assertTrue(result.isFailure)
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(result.exceptionOrNull()!!))
    }

    @Test
    fun allEndpoints401_returnsUnauthorized() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { httpErr<String>(401) }
        )

        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()!!
        assertEquals(401, (err as HttpException).code())
        assertEquals(LiveCheckFailure.UNAUTHORIZED, classifyLiveCheckFailure(err))
    }

    @Test
    fun v1NotFound_v2Unauthorized_sessionConfirmed401_returnsUnauthorized() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(404) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { httpErr<String>(401) }
        )

        assertTrue(result.isFailure)
        assertEquals(LiveCheckFailure.UNAUTHORIZED, classifyLiveCheckFailure(result.exceptionOrNull()!!))
    }

    @Test
    fun v1NotFound_v2Unauthorized_sessionValid_doesNotReturnUnauthorized() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(404) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { Response.success("valid-user") }
        )

        assertTrue(result.isFailure)
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(result.exceptionOrNull()!!))
    }

    @Test
    fun v1RateLimited429_doesNotCallV2OrSessionCheck() = runBlocking {
        var v2Calls = 0
        var sessionCalls = 0

        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(429) },
            v2Call = {
                v2Calls++
                Response.success(FollowedChannelsResponse(null, emptyList()))
            },
            sessionCheckCall = {
                sessionCalls++
                Response.success("ok")
            }
        )

        assertTrue(result.isFailure)
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(result.exceptionOrNull()!!))
        assertEquals(0, v2Calls)
        assertEquals(0, sessionCalls)
    }

    @Test
    fun v1Unauthorized_v2Forbidden_sessionForbidden_doesNotCancelNotifications() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { httpErr(403) },
            sessionCheckCall = { httpErr<String>(403) }
        )

        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()!!
        assertEquals(403, (err as HttpException).code())
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(err))
        assertEquals(
            LiveCheckFailureAction.BACKOFF_AND_KEEP_PERIODIC_ONLY,
            resolveLiveCheckFailureAction(err)
        )
    }

    @Test
    fun v1Unauthorized_v2Unauthorized_sessionForbidden_doesNotCancelNotifications() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { httpErr<String>(403) }
        )

        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()!!
        assertEquals(403, (err as HttpException).code())
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(err))
        assertEquals(
            LiveCheckFailureAction.BACKOFF_AND_KEEP_PERIODIC_ONLY,
            resolveLiveCheckFailureAction(err)
        )
    }

    @Test
    fun v1NotFound_v2Unauthorized_sessionForbidden_doesNotCancelNotifications() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(404) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { httpErr<String>(403) }
        )

        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()!!
        assertEquals(403, (err as HttpException).code())
        assertEquals(LiveCheckFailure.PERMANENT, classifyLiveCheckFailure(err))
        assertEquals(
            LiveCheckFailureAction.BACKOFF_AND_KEEP_PERIODIC_ONLY,
            resolveLiveCheckFailureAction(err)
        )
    }

    @Test
    fun v1Unauthorized_v2Forbidden_sessionConfirmed401_returnsUnauthorized() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { httpErr(401) },
            v2Call = { httpErr(403) },
            sessionCheckCall = { httpErr<String>(401) }
        )

        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()!!
        assertEquals(401, (err as HttpException).code())
        assertEquals(LiveCheckFailure.UNAUTHORIZED, classifyLiveCheckFailure(err))
        assertEquals(LiveCheckFailureAction.CANCEL_ALL, resolveLiveCheckFailureAction(err))
    }

    @Test
    fun v1NullBody_v2Unauthorized_doesNotReturnUnauthorized() = runBlocking {
        val result = fetchFollowingLiveStreamsForNotifications(
            v1Call = { Response.success(null) },
            v2Call = { httpErr(401) },
            sessionCheckCall = { httpErr<String>(401) }
        )

        assertTrue(result.isFailure)
        assertEquals(LiveCheckFailure.TRANSIENT, classifyLiveCheckFailure(result.exceptionOrNull()!!))
    }
}

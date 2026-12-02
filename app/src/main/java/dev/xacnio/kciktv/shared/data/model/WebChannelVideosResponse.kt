/**
 * File: WebChannelVideosResponse.kt
 *
 * Description: Models and mappers for Kick's web.kick.com v1 channel videos API.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.data.model

import com.google.gson.annotations.SerializedName

/**
 * Response from GET https://web.kick.com/api/v1/channels/{channelId}/videos
 */
data class WebChannelVideosResponse(
    @SerializedName("data") val data: List<WebChannelVideoItem>? = null,
    @SerializedName("message") val message: String? = null
)

/**
 * Response from GET https://web.kick.com/api/v1/channels/{channelId}/videos/{videoId}
 */
data class WebChannelVideoDetailResponse(
    @SerializedName("data") val data: WebChannelVideoItem? = null,
    @SerializedName("message") val message: String? = null
)

data class WebVideoThumbnail(
    @SerializedName("src") val src: String? = null,
    @SerializedName(value = "srcSet", alternate = ["srcset"]) val srcSet: String? = null,
    @SerializedName("frame_ms") val frameMs: Long? = null
)

data class WebVideoCategory(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("slug") val slug: String? = null
)

data class WebVideoChannel(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("slug") val slug: String? = null,
    @SerializedName("username") val username: String? = null
)

/**
 * Video item returned by web.kick.com v1 channel videos endpoints.
 * Note: [duration] is in SECONDS (unlike legacy v2 API which used milliseconds).
 */
data class WebChannelVideoItem(
    @SerializedName("id") val id: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("is_live") val isLive: Boolean? = null,
    @SerializedName("duration") val duration: Long? = null,
    @SerializedName("start_time") val startTime: String? = null,
    @SerializedName("end_time") val endTime: String? = null,
    @SerializedName("recording_url") val recordingUrl: String? = null,
    @SerializedName("thumbnail") val thumbnail: WebVideoThumbnail? = null,
    @SerializedName("viewer_count") val viewerCount: Int? = null,
    @SerializedName("language") val language: String? = null,
    @SerializedName("is_mature") val isMature: Boolean? = null,
    @SerializedName("channel_id") val channelId: Long? = null,
    @SerializedName("category") val category: WebVideoCategory? = null,
    @SerializedName("channel") val channel: WebVideoChannel? = null
)

private fun WebChannelVideoItem.resolvedChannelId(fallbackChannelId: Long?): Long? {
    return channelId?.takeIf { it > 0L }
        ?: channel?.id?.takeIf { it > 0L }
        ?: fallbackChannelId?.takeIf { it > 0L }
}

private fun WebChannelVideoItem.normalizedSource(): String? {
    return recordingUrl?.takeIf { it.isNotBlank() }
}

private fun WebChannelVideoItem.durationMillis(): Long {
    return (duration ?: 0L).coerceAtLeast(0L) * 1000L
}

private fun WebChannelVideoItem.mappedThumbnail(): VideoThumbnail? {
    val src = thumbnail?.src?.takeIf { it.isNotBlank() } ?: return null
    val srcSet = thumbnail.srcSet?.takeIf { it.isNotBlank() }
    return VideoThumbnail(src = src, srcset = srcSet)
}

private fun WebChannelVideoItem.mappedChannel(resolvedChannelId: Long?): ChannelVideoChannel? {
    if (channel == null && resolvedChannelId == null) return null
    return ChannelVideoChannel(
        id = channel?.id?.takeIf { it > 0L } ?: resolvedChannelId,
        userId = null,
        slug = channel?.slug,
        playbackUrl = null,
        vodEnabled = null,
        subscriptionEnabled = null,
        followersCount = null,
        user = channel?.username?.let { username ->
            ChannelVideoUser(username = username, profilePic = null, bio = null)
        }
    )
}

private fun WebChannelVideoItem.mappedCategories(): List<TopCategory>? {
    val cat = category ?: return null
    val catName = cat.name?.takeIf { it.isNotBlank() } ?: return null
    val catId = cat.id ?: 0L
    return listOf(
        TopCategory(
            id = catId,
            categoryId = catId,
            name = catName,
            slug = cat.slug ?: "",
            tags = null,
            description = null,
            viewers = 0,
            followersCount = null,
            banner = null,
            parentCategory = null
        )
    )
}

fun WebChannelVideoItem.toListChannelVideo(fallbackChannelId: Long? = null): ListChannelVideo {
    val videoUuid = id?.takeIf { it.isNotBlank() }
    val syntheticId = videoUuid?.hashCode()?.toLong() ?: 0L
    val resolvedChannelId = resolvedChannelId(fallbackChannelId)
    val durationMs = durationMillis()
    val sourceUrl = normalizedSource()
    val thumb = mappedThumbnail()
    val mappedViews = viewerCount ?: 0

    return ListChannelVideo(
        id = syntheticId,
        slug = videoUuid,
        channelId = resolvedChannelId,
        createdAt = startTime,
        sessionTitle = title,
        isLive = isLive ?: false,
        startTime = startTime,
        source = sourceUrl,
        duration = durationMs,
        language = language,
        viewerCount = mappedViews,
        thumbnail = thumb,
        views = mappedViews,
        video = ListChannelVideoDetail(
            id = syntheticId,
            liveStreamId = null,
            slug = videoUuid,
            uuid = videoUuid,
            createdAt = startTime,
            updatedAt = endTime ?: startTime
        ),
        channel = mappedChannel(resolvedChannelId),
        categories = mappedCategories()
    )
}

fun WebChannelVideoItem.toChannelVideo(fallbackChannelId: Long? = null): ChannelVideo {
    val videoUuid = id?.takeIf { it.isNotBlank() }
    val syntheticId = videoUuid?.hashCode()?.toLong() ?: 0L
    val resolvedChannelId = resolvedChannelId(fallbackChannelId)
    val durationMs = durationMillis()
    val sourceUrl = normalizedSource()
    val thumb = mappedThumbnail()
    val mappedViews = viewerCount ?: 0
    val mappedChannel = mappedChannel(resolvedChannelId)
    val mappedCategories = mappedCategories()
    val mature = isMature ?: false
    val live = isLive ?: false

    return ChannelVideo(
        topId = syntheticId,
        topLiveStreamId = null,
        uuid = videoUuid,
        createdAt = startTime,
        updatedAt = endTime ?: startTime,
        topSessionTitle = title,
        topDuration = durationMs,
        topViewerCount = mappedViews,
        views = mappedViews,
        topLanguage = language,
        topIsMature = mature,
        topCategories = mappedCategories,
        topThumbnail = thumb,
        topThumb = thumb?.src,
        topIsLive = live,
        source = sourceUrl,
        livestream = ChannelVideoLivestream(
            id = syntheticId,
            slug = videoUuid,
            sessionTitle = title,
            createdAt = startTime,
            isLive = live,
            startTime = startTime,
            duration = durationMs,
            language = language,
            isMature = mature,
            viewerCount = mappedViews,
            thumbnailUrl = thumb?.src,
            channel = mappedChannel,
            categories = mappedCategories
        )
    )
}

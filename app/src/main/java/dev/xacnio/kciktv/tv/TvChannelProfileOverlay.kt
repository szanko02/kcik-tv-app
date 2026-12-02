/**
 * File: TvChannelProfileOverlay.kt
 *
 * Description: Self-contained TV channel profile overlay displaying channel header,
 * live status action, and past broadcasts (VODs) grid with D-pad navigation.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.tv

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.bumptech.glide.Glide
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.databinding.LayoutTvChannelProfileBinding
import dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ListChannelVideo
import dev.xacnio.kciktv.shared.data.model.LivestreamResponse
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.util.TimeUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

class TvChannelProfileOverlay(
    private val activity: FragmentActivity,
    private val binding: LayoutTvChannelProfileBinding,
    private val repository: ChannelRepository,
    private val prefs: AppPreferences,
    private val accentColorProvider: () -> Int,
    private val onWatchLive: (ChannelItem) -> Unit,
    private val onPlayVod: (ListChannelVideo, ChannelItem) -> Unit,
    private val onClose: () -> Unit
) {

    val isVisible: Boolean
        get() = binding.tvChannelProfileOverlay.visibility == View.VISIBLE

    var currentSlug: String? = null

    private var loadJob: Job? = null
    private var initialChannel: ChannelItem? = null
    private var fallbackTitle: String? = null
    private var resolvedChannelItem: ChannelItem? = null
    private var liveChannelItem: ChannelItem? = null
    private var isChannelLive: Boolean = false

    private val vodAdapter: TvVodAdapter = TvVodAdapter(
        prefs = prefs,
        accentColorProvider = accentColorProvider,
        onVodClick = { video ->
            val channel = resolvedChannelItem ?: initialChannel ?: createFallbackChannel(
                slug = currentSlug.orEmpty(),
                title = fallbackTitle
            )
            onPlayVod(video, channel)
        }
    )

    init {
        binding.tvProfileVodsRecycler.apply {
            layoutManager = GridLayoutManager(activity, 3)
            adapter = vodAdapter
            itemAnimator = null
        }

        binding.btnTvProfileWatchLive.setOnClickListener {
            liveChannelItem?.let { liveChannel ->
                onWatchLive(liveChannel)
            }
        }

        binding.btnTvProfileBack.setOnClickListener {
            hide()
            onClose()
        }

        binding.btnTvProfileRetry.setOnClickListener {
            val slug = currentSlug ?: return@setOnClickListener
            loadProfile(slug, initialChannel, fallbackTitle)
        }

        applyTheme()
    }

    fun show(channel: ChannelItem) {
        currentSlug = channel.slug
        initialChannel = channel
        fallbackTitle = channel.username
        resolvedChannelItem = channel
        liveChannelItem = if (channel.isLive) channel else null
        isChannelLive = channel.isLive

        binding.tvChannelProfileOverlay.visibility = View.VISIBLE
        bindInitialHeader(channel)
        applyTheme()

        loadProfile(channel.slug, channel, channel.username)
    }

    fun showBySlug(slug: String, fallbackTitle: String? = null) {
        currentSlug = slug
        initialChannel = null
        this.fallbackTitle = fallbackTitle
        resolvedChannelItem = null
        liveChannelItem = null
        isChannelLive = false

        binding.tvChannelProfileOverlay.visibility = View.VISIBLE
        binding.tvProfileUsername.text = fallbackTitle?.takeIf { it.isNotBlank() } ?: slug
        binding.tvProfileVerified.visibility = View.GONE
        binding.tvProfileFollowers.text = ""
        binding.tvProfileFollowers.visibility = View.GONE
        binding.tvProfileBio.text = ""
        binding.tvProfileStatusBadge.text = activity.getString(R.string.offline_badge)
        binding.btnTvProfileWatchLive.visibility = View.GONE
        binding.tvProfileBanner.setImageDrawable(null)
        binding.tvProfileAvatar.setImageDrawable(null)
        applyTheme()

        loadProfile(slug, null, fallbackTitle)
    }

    fun hide() {
        loadJob?.cancel()
        loadJob = null
        binding.tvChannelProfileOverlay.visibility = View.GONE
    }

    fun applyTheme() {
        val palette = ThemeEngine.resolve(activity, prefs)
        val accent = accentColorProvider()
        val density = activity.resources.displayMetrics.density

        binding.tvProfileVodsLoading.indeterminateTintList = ColorStateList.valueOf(accent)

        // Primary Watch Live button
        binding.btnTvProfileWatchLive.background = makePrimaryButtonDrawable(accent, 10f, density)
        binding.btnTvProfileWatchLive.setTextColor(palette.onAccent)

        // Secondary buttons (Back / Retry)
        binding.btnTvProfileBack.background = makeSecondaryButtonDrawable(accent, 10f, density)
        binding.btnTvProfileBack.setTextColor(Color.WHITE)

        binding.btnTvProfileRetry.background = makeSecondaryButtonDrawable(accent, 10f, density)
        binding.btnTvProfileRetry.setTextColor(Color.WHITE)

        // Live / Offline status badge
        if (isChannelLive) {
            binding.tvProfileStatusBadge.background = ThemeEngine.makeRoundedBg(accent, 6f, density)
            binding.tvProfileStatusBadge.setTextColor(palette.onAccent)
        } else {
            binding.tvProfileStatusBadge.background =
                ThemeEngine.makeRoundedBg(Color.parseColor("#33FFFFFF"), 6f, density)
            binding.tvProfileStatusBadge.setTextColor(Color.parseColor("#CCFFFFFF"))
        }

        vodAdapter.notifyDataSetChanged()
    }

    fun refreshVodProgress() {
        vodAdapter.notifyDataSetChanged()
    }

    private fun bindInitialHeader(channel: ChannelItem) {
        binding.tvProfileUsername.text = channel.username.ifBlank { channel.slug }
        binding.tvProfileVerified.visibility = if (channel.verified) View.VISIBLE else View.GONE
        binding.tvProfileFollowers.text = ""
        binding.tvProfileFollowers.visibility = View.GONE
        binding.tvProfileBio.text = ""
        binding.tvProfileStatusBadge.text = if (channel.isLive) {
            activity.getString(R.string.live_badge)
        } else {
            activity.getString(R.string.offline_badge)
        }
        binding.btnTvProfileWatchLive.visibility = if (channel.isLive) View.VISIBLE else View.GONE

        if (!activity.isDestroyed && !activity.isFinishing) {
            Glide.with(activity)
                .load(channel.getEffectiveProfilePicUrl())
                .circleCrop()
                .into(binding.tvProfileAvatar)

            Glide.with(activity)
                .load(channel.getEffectiveOfflineBannerUrl())
                .centerCrop()
                .into(binding.tvProfileBanner)
        }
    }

    private fun loadProfile(
        slug: String,
        seedChannel: ChannelItem?,
        fallbackName: String?
    ) {
        loadJob?.cancel()

        binding.tvProfileVodsLoading.visibility = View.VISIBLE
        binding.tvProfileVodsEmpty.visibility = View.GONE
        binding.btnTvProfileRetry.visibility = View.GONE
        binding.tvProfileVodsRecycler.visibility = View.INVISIBLE
        binding.tvProfileVodsCount.text = ""
        vodAdapter.submitList(emptyList())

        loadJob = activity.lifecycleScope.launch {
            val seedChannelId = seedChannel?.id?.toLongOrNull()?.takeIf { it > 0L }
            val detailsDeferred = async { repository.getChannelDetails(slug) }
            val livestreamDeferred = async { repository.getLiveStreamDetails(slug) }
            val videosDeferred = if (seedChannelId != null) {
                async { repository.getChannelVideos(slug, seedChannelId) }
            } else {
                null
            }

            val detailsResult = detailsDeferred.await()
            val details = detailsResult.getOrNull()
            val videosResult = if (videosDeferred != null) {
                videosDeferred.await()
            } else {
                repository.getChannelVideos(slug, details?.id?.takeIf { it > 0L })
            }
            val livestreamResult = livestreamDeferred.await()

            if (!isVisible || currentSlug != slug) return@launch

            val lsResponse = livestreamResult.getOrNull()
            val videos = videosResult.getOrNull()

            binding.tvProfileVodsLoading.visibility = View.GONE

            // Total failure with no cached header
            if (details == null && videos == null && seedChannel == null) {
                isChannelLive = false
                liveChannelItem = null
                binding.btnTvProfileWatchLive.visibility = View.GONE
                binding.tvProfileVodsRecycler.visibility = View.GONE
                binding.tvProfileVodsEmpty.text = activity.getString(R.string.error_network_unavailable)
                binding.tvProfileVodsEmpty.visibility = View.VISIBLE
                binding.btnTvProfileRetry.visibility = View.VISIBLE
                applyTheme()
                binding.btnTvProfileRetry.post { binding.btnTvProfileRetry.requestFocus() }
                return@launch
            }

            val isLive = (lsResponse?.isLive == true) || (details?.livestream?.isLive == true)
            isChannelLive = isLive

            val freshChannel = buildChannelItem(
                slug = slug,
                details = details,
                lsResponse = lsResponse,
                seedChannel = seedChannel,
                fallbackName = fallbackName,
                isLive = isLive
            )
            resolvedChannelItem = freshChannel
            liveChannelItem = if (isLive) freshChannel else null

            bindLoadedHeader(details, freshChannel, isLive)

            if (videosResult.isFailure) {
                binding.tvProfileVodsRecycler.visibility = View.GONE
                binding.tvProfileVodsEmpty.text = activity.getString(R.string.error_network_unavailable)
                binding.tvProfileVodsEmpty.visibility = View.VISIBLE
                binding.btnTvProfileRetry.visibility = View.VISIBLE
                binding.tvProfileVodsCount.text = ""
                applyTheme()
                requestInitialFocus(isLive = isLive, hasVods = false, hasRetry = true)
            } else {
                val videoList = videos.orEmpty()
                binding.btnTvProfileRetry.visibility = View.GONE
                binding.tvProfileVodsCount.text = activity.getString(R.string.tv_vod_count, videoList.size)

                if (videoList.isEmpty()) {
                    binding.tvProfileVodsRecycler.visibility = View.GONE
                    binding.tvProfileVodsEmpty.text = activity.getString(R.string.no_videos_found)
                    binding.tvProfileVodsEmpty.visibility = View.VISIBLE
                    applyTheme()
                    requestInitialFocus(isLive = isLive, hasVods = false, hasRetry = false)
                } else {
                    binding.tvProfileVodsEmpty.visibility = View.GONE
                    binding.tvProfileVodsRecycler.visibility = View.VISIBLE
                    vodAdapter.submitList(videoList)
                    applyTheme()
                    requestInitialFocus(isLive = isLive, hasVods = true, hasRetry = false)
                }
            }
        }
    }

    private fun bindLoadedHeader(
        details: ChannelDetailResponse?,
        channel: ChannelItem,
        isLive: Boolean
    ) {
        val displayName = details?.user?.username?.takeIf { it.isNotBlank() }
            ?: channel.username.takeIf { it.isNotBlank() }
            ?: channel.slug
        binding.tvProfileUsername.text = displayName

        val isVerified = details?.verified ?: channel.verified
        binding.tvProfileVerified.visibility = if (isVerified) View.VISIBLE else View.GONE

        binding.tvProfileStatusBadge.text = if (isLive) {
            activity.getString(R.string.live_badge)
        } else {
            activity.getString(R.string.offline_badge)
        }

        val followers = details?.followersCount
        if (followers != null) {
            binding.tvProfileFollowers.text = formatFollowers(followers)
            binding.tvProfileFollowers.visibility = View.VISIBLE
        } else {
            binding.tvProfileFollowers.visibility = View.GONE
        }

        val bio = details?.user?.bio?.trim()
        binding.tvProfileBio.text = if (!bio.isNullOrEmpty()) {
            bio
        } else {
            activity.getString(R.string.no_channel_info)
        }

        binding.btnTvProfileWatchLive.visibility = if (isLive) View.VISIBLE else View.GONE

        if (!activity.isDestroyed && !activity.isFinishing) {
            val bannerUrl = resolveBannerUrl(details, channel)
            Glide.with(activity)
                .load(bannerUrl)
                .centerCrop()
                .into(binding.tvProfileBanner)

            val avatarUrl = details?.getEffectiveProfilePicUrl() ?: channel.getEffectiveProfilePicUrl()
            Glide.with(activity)
                .load(avatarUrl)
                .circleCrop()
                .into(binding.tvProfileAvatar)
        }
    }

    private fun resolveBannerUrl(details: ChannelDetailResponse?, channel: ChannelItem): String {
        val offlineBanner = details?.offlineBannerImage?.src?.takeIf { it.isNotBlank() }
            ?: details?.offlineBannerImage?.url?.takeIf { it.isNotBlank() }
        val channelBanner = details?.bannerImage?.url?.takeIf { it.isNotBlank() }
            ?: details?.bannerImage?.src?.takeIf { it.isNotBlank() }
        return offlineBanner
            ?: channelBanner
            ?: details?.getEffectiveBannerUrl()
            ?: channel.getEffectiveOfflineBannerUrl()
    }

    private fun buildChannelItem(
        slug: String,
        details: ChannelDetailResponse?,
        lsResponse: LivestreamResponse?,
        seedChannel: ChannelItem?,
        fallbackName: String?,
        isLive: Boolean
    ): ChannelItem {
        val base = when {
            details != null -> ChannelItem.fromChannelDetailResponse(details)
            seedChannel != null -> seedChannel
            else -> createFallbackChannel(slug, fallbackName)
        }

        val liveCategory = lsResponse?.categories?.firstOrNull()
        val liveThumb = ChannelItem.getBestImageUrl(
            lsResponse?.thumbnail?.src ?: lsResponse?.thumbnail?.url,
            lsResponse?.thumbnail?.srcset
        )
        val liveStartTime = TimeUtils.parseIso8601ToMillis(lsResponse?.createdAt)

        return base.copy(
            slug = base.slug.ifBlank { slug },
            username = base.username.ifBlank { fallbackName?.takeIf { it.isNotBlank() } ?: slug },
            title = lsResponse?.sessionTitle ?: base.title,
            viewerCount = lsResponse?.viewers ?: base.viewerCount,
            thumbnailUrl = liveThumb ?: base.thumbnailUrl,
            playbackUrl = lsResponse?.playbackUrl?.takeIf { it.isNotBlank() }
                ?: details?.playbackUrl?.takeIf { it.isNotBlank() }
                ?: base.playbackUrl,
            categoryName = liveCategory?.name ?: base.categoryName,
            categorySlug = liveCategory?.slug ?: base.categorySlug,
            categoryId = liveCategory?.id ?: base.categoryId,
            language = lsResponse?.language ?: details?.livestream?.langIso ?: base.language,
            isLive = isLive,
            isMature = lsResponse?.isMature ?: details?.livestream?.isMature ?: base.isMature,
            tags = lsResponse?.tags ?: base.tags,
            livestreamId = lsResponse?.id ?: base.livestreamId,
            livestreamSlug = lsResponse?.slug ?: base.livestreamSlug,
            startTimeMillis = liveStartTime ?: base.startTimeMillis
        )
    }

    private fun createFallbackChannel(slug: String, title: String?): ChannelItem {
        return ChannelItem(
            id = slug,
            slug = slug,
            username = title?.takeIf { it.isNotBlank() } ?: slug,
            title = null,
            viewerCount = 0,
            thumbnailUrl = null,
            profilePicUrl = null,
            playbackUrl = null,
            categoryName = null,
            categorySlug = null,
            language = null,
            isLive = false
        )
    }

    private fun requestInitialFocus(isLive: Boolean, hasVods: Boolean, hasRetry: Boolean) {
        when {
            isLive -> {
                binding.btnTvProfileWatchLive.post {
                    if (isVisible) binding.btnTvProfileWatchLive.requestFocus()
                }
            }
            hasVods -> {
                binding.tvProfileVodsRecycler.post {
                    if (!isVisible) return@post
                    val focused = binding.tvProfileVodsRecycler
                        .findViewHolderForAdapterPosition(0)
                        ?.itemView
                        ?.requestFocus()
                        ?: false
                    if (!focused) {
                        binding.tvProfileVodsRecycler.postDelayed({
                            if (!isVisible) return@postDelayed
                            val delayedFocused = binding.tvProfileVodsRecycler
                                .findViewHolderForAdapterPosition(0)
                                ?.itemView
                                ?.requestFocus()
                                ?: false
                            if (!delayedFocused) {
                                binding.btnTvProfileBack.requestFocus()
                            }
                        }, 80L)
                    }
                }
            }
            hasRetry -> {
                binding.btnTvProfileRetry.post {
                    if (isVisible) binding.btnTvProfileRetry.requestFocus()
                }
            }
            else -> {
                binding.btnTvProfileBack.post {
                    if (isVisible) binding.btnTvProfileBack.requestFocus()
                }
            }
        }
    }

    private fun formatFollowers(count: Int): String {
        return when {
            count >= 1_000_000 -> String.format(
                Locale.getDefault(),
                activity.getString(R.string.followers_millions),
                count / 1_000_000.0
            )
            count >= 1_000 -> String.format(
                Locale.getDefault(),
                activity.getString(R.string.followers_thousands),
                count / 1_000.0
            )
            else -> activity.getString(R.string.followers_count, count)
        }
    }

    private fun makePrimaryButtonDrawable(
        fillColor: Int,
        cornerRadiusDp: Float,
        density: Float
    ): StateListDrawable {
        val focused = ThemeEngine.makeRoundedBg(fillColor, cornerRadiusDp, density, Color.WHITE, 2.5f)
        val normal = ThemeEngine.makeRoundedBg(fillColor, cornerRadiusDp, density)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun makeSecondaryButtonDrawable(
        accentColor: Int,
        cornerRadiusDp: Float,
        density: Float
    ): StateListDrawable {
        val focusedFill = (accentColor and 0x00FFFFFF) or 0x4D000000 // 30% accent fill
        val focused = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusDp * density
            setColor(focusedFill)
            setStroke((2.5f * density).roundToInt().coerceAtLeast(1), accentColor)
        }
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusDp * density
            setColor(Color.parseColor("#26FFFFFF"))
            setStroke(0, Color.TRANSPARENT)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
    }
}

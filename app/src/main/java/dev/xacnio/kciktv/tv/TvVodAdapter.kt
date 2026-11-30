/**
 * File: TvVodAdapter.kt
 *
 * Description: TV D-pad focusable RecyclerView Adapter for displaying past broadcasts (VODs).
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.tv

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.databinding.ItemTvVodCardBinding
import dev.xacnio.kciktv.shared.data.model.ListChannelVideo
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.util.Constants
import dev.xacnio.kciktv.shared.util.FormatUtils
import dev.xacnio.kciktv.shared.util.TimeUtils
import java.util.Locale
import kotlin.math.roundToInt

class TvVodAdapter(
    private val prefs: AppPreferences,
    private val accentColorProvider: () -> Int,
    private val onVodClick: (ListChannelVideo) -> Unit
) : RecyclerView.Adapter<TvVodAdapter.VodViewHolder>() {

    private var videos: List<ListChannelVideo> = emptyList()

    fun submitList(newVideos: List<ListChannelVideo>) {
        videos = newVideos
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VodViewHolder {
        val binding = ItemTvVodCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return VodViewHolder(binding)
    }

    override fun onBindViewHolder(holder: VodViewHolder, position: Int) {
        holder.bind(videos[position])
    }

    override fun getItemCount(): Int = videos.size

    inner class VodViewHolder(
        private val binding: ItemTvVodCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(video: ListChannelVideo) {
            val context = binding.root.context
            val accent = accentColorProvider()

            binding.vodTitle.text = video.sessionTitle
                ?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.untitled_video)

            // Duration badge (ListChannelVideo.duration is in milliseconds)
            val durationMs = video.duration ?: 0L
            if (video.isLive == true) {
                binding.vodDuration.visibility = View.VISIBLE
                binding.vodDuration.text = context.getString(R.string.live_badge)
            } else if (durationMs > 0L) {
                binding.vodDuration.visibility = View.VISIBLE
                binding.vodDuration.text = formatDurationMs(durationMs)
            } else {
                binding.vodDuration.visibility = View.GONE
            }

            // Watch progress bar (max = 1000)
            val videoKey = video.uuid ?: video.id.toString()
            val savedProgress = prefs.getVodProgress(videoKey)
            val totalDurationMs = when {
                savedProgress != null && savedProgress.duration > 0L -> savedProgress.duration
                durationMs > 0L -> durationMs
                else -> 0L
            }
            if (savedProgress != null && savedProgress.watchedDuration > 0L && totalDurationMs > 0L) {
                val progress = ((savedProgress.watchedDuration.toFloat() / totalDurationMs.toFloat()) * 1000f)
                    .roundToInt()
                    .coerceIn(0, 1000)
                if (progress > 0) {
                    binding.vodWatchProgress.max = 1000
                    binding.vodWatchProgress.progress = progress
                    binding.vodWatchProgress.progressTintList = ColorStateList.valueOf(accent)
                    binding.vodWatchProgress.progressBackgroundTintList =
                        ColorStateList.valueOf(Color.parseColor("#4DFFFFFF"))
                    binding.vodWatchProgress.visibility = View.VISIBLE
                } else {
                    binding.vodWatchProgress.visibility = View.GONE
                }
            } else {
                binding.vodWatchProgress.visibility = View.GONE
            }

            // Metadata: views + relative date
            val views = video.views ?: video.viewerCount ?: 0
            val viewsSuffix = context.getString(R.string.view_count_suffix)
            val viewsText = "${FormatUtils.formatViewerCount(views)} $viewsSuffix"
            val relativeDate = TimeUtils.getRelativeTimeSpan(context, video.createdAt)
            binding.vodMeta.text = if (relativeDate.isNotEmpty()) {
                "$viewsText • $relativeDate"
            } else {
                viewsText
            }

            // Thumbnail with Glide & default fallback
            val thumbUrl = video.thumbnail?.src
            val defaultThumbBuilder = Glide.with(context)
                .load(Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL)
                .transform(CenterCrop())

            if (!thumbUrl.isNullOrEmpty()) {
                Glide.with(context)
                    .load(thumbUrl)
                    .transition(DrawableTransitionOptions.withCrossFade(200))
                    .transform(CenterCrop())
                    .error(defaultThumbBuilder)
                    .into(binding.vodThumbnail)
            } else {
                defaultThumbBuilder.into(binding.vodThumbnail)
            }

            // TV D-pad focus styling & scale animation
            val cardRoot = binding.vodCardRoot
            cardRoot.isFocusable = true
            cardRoot.isFocusableInTouchMode = false
            cardRoot.isClickable = true
            cardRoot.setOnFocusChangeListener { view, hasFocus ->
                applyFocusStyle(view, hasFocus, animate = true)
            }
            applyFocusStyle(cardRoot, cardRoot.hasFocus(), animate = false)

            cardRoot.setOnClickListener {
                onVodClick(video)
            }
        }

        private fun applyFocusStyle(view: View, hasFocus: Boolean, animate: Boolean) {
            val density = view.resources.displayMetrics.density
            val accent = accentColorProvider()
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * density
                if (hasFocus) {
                    val accentFill = (accent and 0x00FFFFFF) or 0x40000000 // 25% accent fill
                    setColor(accentFill)
                    setStroke((2.5f * density).roundToInt().coerceAtLeast(1), accent)
                } else {
                    setColor(Color.parseColor("#1AFFFFFF"))
                    setStroke(0, Color.TRANSPARENT)
                }
            }
            view.background = bg

            val targetScale = if (hasFocus) 1.04f else 1.0f
            view.animate().cancel()
            if (animate) {
                view.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .setDuration(120L)
                    .start()
            } else {
                view.scaleX = targetScale
                view.scaleY = targetScale
            }
            view.elevation = if (hasFocus) 8f * density else 0f
        }
    }

    companion object {
        internal fun formatDurationMs(ms: Long): String {
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%d:%02d", minutes, seconds)
            }
        }
    }
}

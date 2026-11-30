/**
 * File: ChannelSidebarAdapter.kt
 *
 * Description: RecyclerView Adapter for displaying Channel Sidebar lists.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.adapter

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.tv.PlayerActivity
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import dev.xacnio.kciktv.shared.util.Constants
import dev.xacnio.kciktv.shared.util.ShimmerDrawable
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.util.CategoryUtils

class ChannelSidebarAdapter(
    private var channels: MutableList<ChannelItem>,
    private var currentIndex: Int,
    private var themeColor: Int = 0xFF53FC18.toInt(),
    private var languageCode: String = "en",
    private var hasMore: Boolean = false,
    private val onChannelSelected: (Int) -> Unit,
    private val onLoadMore: () -> Unit,
    private val onChannelLongClick: ((Int) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_CHANNEL = 0
        private const val TYPE_LOAD_MORE = 1
    }

    class ChannelViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val channelNumber: TextView = view.findViewById(R.id.channelNumber)
        val thumbnailImage: ImageView = view.findViewById(R.id.thumbnailImage)
        val profileImage: ImageView = view.findViewById(R.id.profileImage)
        val channelName: TextView = view.findViewById(R.id.channelName)
        val streamTitle: TextView = view.findViewById(R.id.streamTitle)
        val viewerCount: TextView = view.findViewById(R.id.viewerCount)
        val categoryName: TextView = view.findViewById(R.id.categoryName)
        val liveBadge: View = view.findViewById(R.id.liveBadge)
        val matureBadge: View = view.findViewById(R.id.matureBadge)
        val selectionIndicator: View = view.findViewById(R.id.selectionIndicator)
    }

    class LoadMoreViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val txtLoadMore: TextView = view.findViewById(R.id.txtSettingItem)
    }

    override fun getItemViewType(position: Int): Int {
        return if (position < channels.size) TYPE_CHANNEL else TYPE_LOAD_MORE
    }

    override fun getItemCount(): Int = if (hasMore) channels.size + 1 else channels.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_CHANNEL) {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false)
            ChannelViewHolder(view)
        } else {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_setting, parent, false)
            LoadMoreViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is ChannelViewHolder) {
            val channel = channels[position]
            
            holder.channelNumber.text = String.format("%02d", position + 1)
            holder.channelName.text = channel.username
            
            // Check offline status
            if (!channel.isLive) {
                // Offline channel view
                holder.streamTitle.text = holder.itemView.context.getString(R.string.stream_ended)
                holder.viewerCount.visibility = View.GONE
                holder.categoryName.visibility = View.GONE
                holder.liveBadge.visibility = View.GONE
                holder.itemView.alpha = 0.5f
            } else {
                // Normal live channel view
                holder.streamTitle.text = channel.title
                holder.viewerCount.text = formatViewerCount(channel.viewerCount)
                holder.viewerCount.visibility = View.VISIBLE
                
                val rawCat = channel.categoryName
                val localizedCat = dev.xacnio.kciktv.shared.util.CategoryUtils.getLocalizedCategoryName(holder.itemView.context, rawCat, channel.categorySlug)
                holder.categoryName.text = localizedCat.ifEmpty { holder.itemView.context.getString(R.string.live_stream) }
                
                holder.categoryName.visibility = View.VISIBLE
                holder.liveBadge.visibility = View.VISIBLE
                holder.itemView.alpha = 1f
            }
            
            val palette = ThemeEngine.resolve(holder.itemView.context)
            val effectiveAccent = if (palette.isMaterialYou) palette.accent else themeColor
            holder.channelNumber.setTextColor(effectiveAccent)
            holder.selectionIndicator.setBackgroundColor(effectiveAccent)
            
            // Viewer icon in theme color, text in primary text color
            holder.viewerCount.setTextColor(palette.textPrimary)
            val viewerIcon = androidx.core.content.ContextCompat.getDrawable(holder.itemView.context, R.drawable.ic_viewers_small)?.mutate()
            viewerIcon?.let {
                it.setTint(effectiveAccent)
                val size = (14 * holder.itemView.resources.displayMetrics.density).toInt()
                it.setBounds(0, 0, size, size)
                holder.viewerCount.setCompoundDrawables(it, null, null, null)
            }

            holder.liveBadge.visibility = if (channel.isLive) View.VISIBLE else View.GONE
            holder.liveBadge.backgroundTintList = ColorStateList.valueOf(palette.accent)
            (holder.liveBadge as? TextView)?.setTextColor(palette.onAccent)
            holder.matureBadge.visibility = if (channel.isMature) View.VISIBLE else View.GONE

            val thumbUrl = if (channel.isLive) channel.thumbnailUrl else channel.getEffectiveOfflineBannerUrl()
            val defaultThumb = Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL
            val defaultThumbnailBuilder = Glide.with(holder.itemView.context)
                .load(defaultThumb)
                .transform(com.bumptech.glide.load.resource.bitmap.CenterCrop(), RoundedCorners(8))

            val glideRequest = Glide.with(holder.itemView.context)
                .load(thumbUrl ?: defaultThumb)
                .placeholder(ShimmerDrawable(false))
                .error(defaultThumbnailBuilder)


            glideRequest
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(250))
                .transform(com.bumptech.glide.load.resource.bitmap.CenterCrop(), RoundedCorners(8))
                .into(holder.thumbnailImage)

            Glide.with(holder.itemView.context)
                .load(channel.getEffectiveProfilePicUrl())
                .circleCrop()
                .into(holder.profileImage)

            val isPlaying = position == currentIndex
            holder.selectionIndicator.visibility = if (isPlaying) View.VISIBLE else View.GONE
            holder.channelName.setTextColor(if (isPlaying) effectiveAccent else palette.textPrimary)
            
            fun applyFocusStyle(view: View, hasFocus: Boolean) {
                val focusPalette = ThemeEngine.resolve(view.context)
                val accent = if (focusPalette.isMaterialYou) focusPalette.accent else themeColor
                val bg = GradientDrawable()
                val density = view.resources.displayMetrics.density
                bg.cornerRadius = 16f * density

                if (hasFocus) {
                    val alphaColor = (accent and 0x00FFFFFF) or 0x4D000000 // 30% alpha
                    bg.setColor(alphaColor)
                    bg.setStroke((2.5f * density).toInt(), accent)
                } else {
                    bg.setColor(if (focusPalette.isMaterialYou) focusPalette.surfaceCard else Color.parseColor("#141A26"))
                    bg.setStroke(0, Color.TRANSPARENT)
                }
                view.background = bg

                // Marquee only when focused
                holder.channelName.isSelected = hasFocus
                holder.streamTitle.isSelected = hasFocus
                holder.categoryName.isSelected = hasFocus
            }

            // Apply Focus Theme & Marquee (sync immediately for recycled holders)
            holder.itemView.setOnFocusChangeListener { view, hasFocus ->
                applyFocusStyle(view, hasFocus)
            }
            applyFocusStyle(holder.itemView, holder.itemView.hasFocus())

            holder.itemView.setOnClickListener {
                @Suppress("DEPRECATION")
                val adapterPos = holder.adapterPosition
                if (adapterPos == RecyclerView.NO_POSITION || adapterPos !in channels.indices) {
                    return@setOnClickListener
                }
                val clickedChannel = channels[adapterPos]
                val playerActivity = holder.itemView.context as? PlayerActivity
                if (adapterPos == currentIndex && clickedChannel.isLive && playerActivity?.isVodPlaybackActive() != true) {
                    // Close sidebar if same live channel is already playing
                    playerActivity?.hideAllOverlays()
                } else {
                    if (clickedChannel.isLive) {
                        // Update selection immediately for visual feedback
                        setCurrentIndex(adapterPos)
                    }
                    // Then change channel or open offline profile
                    onChannelSelected(adapterPos)
                }
            }
            holder.itemView.setOnLongClickListener {
                @Suppress("DEPRECATION")
                val adapterPos = holder.adapterPosition
                if (adapterPos != RecyclerView.NO_POSITION && adapterPos in channels.indices && onChannelLongClick != null) {
                    onChannelLongClick.invoke(adapterPos)
                    true
                } else {
                    false
                }
            }
        } else if (holder is LoadMoreViewHolder) {
            holder.txtLoadMore.text = holder.itemView.context.getString(R.string.load_more)

            fun applyLoadMoreFocusStyle(view: View, hasFocus: Boolean) {
                val bg = GradientDrawable()
                val density = view.resources.displayMetrics.density
                bg.cornerRadius = 14f * density // Consistent with drawer buttons

                if (hasFocus) {
                    val alphaColor = (themeColor and 0x00FFFFFF) or 0x4D000000 // 30% alpha
                    bg.setColor(alphaColor)
                    bg.setStroke((2.5f * density).toInt(), themeColor)
                    holder.txtLoadMore.setTextColor(Color.WHITE)
                    holder.txtLoadMore.typeface = android.graphics.Typeface.DEFAULT_BOLD
                } else {
                    bg.setColor(Color.TRANSPARENT)
                    bg.setStroke(0, Color.TRANSPARENT)
                    holder.txtLoadMore.setTextColor(themeColor)
                    holder.txtLoadMore.typeface = android.graphics.Typeface.DEFAULT
                }

                view.background = bg
            }

            holder.itemView.setOnFocusChangeListener { view, hasFocus ->
                applyLoadMoreFocusStyle(view, hasFocus)
            }
            applyLoadMoreFocusStyle(holder.itemView, holder.itemView.hasFocus())

            holder.itemView.setOnClickListener { onLoadMore() }
        }
        
        holder.itemView.isFocusable = true
        holder.itemView.isFocusableInTouchMode = false
    }

    fun setHasMore(more: Boolean) {
        if (hasMore != more) {
            hasMore = more
            notifyDataSetChanged()
        }
    }

    fun addChannels(newChannels: List<ChannelItem>, more: Boolean) {

        channels.addAll(newChannels)
        hasMore = more
        notifyDataSetChanged() // Easier to notify all when count logic changes
    }

    fun replaceChannels(newList: List<ChannelItem>, newIndex: Int, more: Boolean) {
        channels.clear()
        channels.addAll(newList)
        currentIndex = newIndex
        hasMore = more
        notifyDataSetChanged()
    }

    fun setCurrentIndex(index: Int) {
        val oldIndex = currentIndex
        currentIndex = index
        if (oldIndex in channels.indices) notifyItemChanged(oldIndex)
        if (currentIndex in channels.indices) notifyItemChanged(currentIndex)
    }

    fun updateThemeColor(color: Int) {
        themeColor = color
        notifyDataSetChanged()
    }
    
    fun updateLanguage(lang: String) { 
        languageCode = lang 
        notifyDataSetChanged() 
    }

    private fun formatViewerCount(count: Int): String {
        val ltrMark = "\u200E"
        return when {
            count >= 1000000 -> ltrMark + String.format("%.1fM", count / 1000000.0)
            count >= 1000 -> ltrMark + String.format("%.1fK", count / 1000.0)
            else -> ltrMark + count.toString()
        }
    }
}

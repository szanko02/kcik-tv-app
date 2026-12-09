package dev.xacnio.kciktv.mobile.ui.home.featured

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.ui.utils.EmoteManager
import java.util.regex.Pattern

class MiniChatAdapter(
    private val isCompact: Boolean = true,
    initialPalette: AppThemePalette? = null
) : RecyclerView.Adapter<MiniChatAdapter.MsgVH>() {

    private val items = mutableListOf<ChatMessage>()
    private var cachedPalette: AppThemePalette? = initialPalette

    private val emotePattern = Pattern.compile("\\[emote:(\\d+):([^\\]]+)\\]")

    fun updateTheme(palette: AppThemePalette) {
        cachedPalette = palette
        notifyDataSetChanged()
    }

    inner class MsgVH(val text: TextView) : RecyclerView.ViewHolder(text)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MsgVH {
        val tv = TextView(parent.context).apply {
            textSize = if (isCompact) 11f else 13f
            setTextColor(Color.WHITE)
            if (isCompact) {
                maxLines = 3
            }
            setPadding(if (isCompact) 24 else 32, if (isCompact) 5 else 12, if (isCompact) 24 else 32, if (isCompact) 5 else 12)
            gravity = Gravity.START
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            )
        }
        return MsgVH(tv)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: MsgVH, position: Int) {
        val msg = items[position]
        bindMessage(holder.text, msg)
    }

    override fun onViewRecycled(holder: MsgVH) {
        holder.text.animate().cancel()
        holder.text.alpha = 1f
        holder.text.translationY = 0f
        holder.text.tag = null
        EmoteManager.unregisterViewer(holder.text)
        holder.text.text = null
        super.onViewRecycled(holder)
    }

    private fun bindMessage(tv: TextView, msg: ChatMessage) {
        val sender = msg.sender
        val palette = cachedPalette ?: ThemeEngine.resolve(tv.context).also { cachedPalette = it }
        tv.setTextColor(palette.textPrimary)
        tv.tag = msg.id  // guard against stale async callbacks

        val badgeSize = (tv.textSize * 1.25f).toInt()
        val emoteSize = (tv.textSize * 1.4f).toInt()
        val builder = SpannableStringBuilder()


        sender.badges?.forEach { badge ->
            val resId: Int? = when (badge.type) {
                "broadcaster"  -> R.drawable.ic_badge_broadcaster
                "moderator"    -> R.drawable.ic_badge_moderator
                "vip"          -> R.drawable.ic_badge_vip
                "og"           -> R.drawable.ic_badge_og
                "verified"     -> R.drawable.ic_badge_verified
                "founder"      -> R.drawable.ic_badge_founder
                "staff"        -> R.drawable.ic_badge_staff
                "subscriber"   -> R.drawable.ic_badge_subscriber_default
                "sub_gifter"   -> dev.xacnio.kciktv.shared.ui.utils.BadgeRenderUtils
                    .subGifterBadge(badge.count)
                "sidekick"     -> R.drawable.ic_badge_sidekick
                "bot"          -> R.drawable.ic_badge_bot
                else           -> null
            }
            if (resId != null) {
                val d = ContextCompat.getDrawable(tv.context, resId)?.mutate() ?: return@forEach
                if (badge.type == "subscriber") {
                    d.setTint(palette.accent)
                }
                d.setBounds(0, 0, badgeSize, badgeSize)
                val s = builder.length
                builder.append(" ")
                builder.setSpan(CenterImageSpan(d), s, s + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.append(" ")
            }
        }


        val usernameStart = builder.length
        builder.append(sender.username)
        val usernameEnd = builder.length
        val nameColor = ThemeEngine.resolveChatterColor(msg.sender.color, palette)
        builder.setSpan(ForegroundColorSpan(nameColor), usernameStart, usernameEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        builder.setSpan(StyleSpan(Typeface.BOLD), usernameStart, usernameEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        builder.append(": ")


        val msgStartIndex = builder.length
        val content = msg.content
        val emotePlaceholders = mutableListOf<Triple<Int, Int, String>>() // start, end, emoteId

        val sb = StringBuilder()
        val matcher = emotePattern.matcher(content)
        var lastEnd = 0
        while (matcher.find()) {
            sb.append(content, lastEnd, matcher.start())
            val emoteId = matcher.group(1) ?: continue
            val emoteStart = msgStartIndex + sb.length
            sb.append(" ")  // one-char placeholder
            emotePlaceholders.add(Triple(emoteStart, emoteStart + 1, emoteId))
            lastEnd = matcher.end()
        }
        sb.append(content, lastEnd, content.length)
        builder.append(sb)


        emotePlaceholders.forEach { (s, e, _) ->
            val placeholder = ColorDrawable(Color.TRANSPARENT)
            placeholder.setBounds(0, 0, emoteSize, emoteSize)
            builder.setSpan(CenterImageSpan(placeholder), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        tv.text = builder


        val msgIdStr = msg.id
        if (!animatedItems.contains(msgIdStr)) {
            animatedItems.add(msgIdStr)
            tv.alpha = 0f
            tv.translationY = 20f
            tv.animate().alpha(1f).translationY(0f).setDuration(250).start()
        }


        val msgId = msg.id
        emotePlaceholders.forEach { (s, e, emoteId) ->
            EmoteManager.loadSynchronizedEmote(tv.context, emoteId, emoteSize, tv) { drawable ->
                if (tv.tag != msgId) return@loadSynchronizedEmote

                try {
                    val current = SpannableStringBuilder(tv.text)
                    current.getSpans(s, e, CenterImageSpan::class.java).forEach { current.removeSpan(it) }
                    current.setSpan(CenterImageSpan(drawable), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    tv.text = current
                } catch (_: Exception) {}
            }
        }
    }

    private val animatedItems = mutableSetOf<String>()

    fun append(msg: ChatMessage, maxSize: Int = 20) {
        if (items.size >= maxSize && items.isNotEmpty()) {
            val removed = items.removeAt(0)
            animatedItems.remove(removed.id)
            notifyItemRemoved(0)
        }
        items.add(msg)
        notifyItemInserted(items.size - 1)
    }

    fun appendBatch(batch: List<ChatMessage>, maxSize: Int = 20) {
        if (batch.isEmpty()) return
        val toAdd = if (batch.size > maxSize) batch.takeLast(maxSize) else batch
        val overflow = (items.size + toAdd.size) - maxSize
        if (overflow > 0) {
            val removeCount = overflow.coerceAtMost(items.size)
            for (i in 0 until removeCount) {
                animatedItems.remove(items[i].id)
            }
            items.subList(0, removeCount).clear()
            notifyItemRangeRemoved(0, removeCount)
        }
        val insertStart = items.size
        items.addAll(toAdd)
        notifyItemRangeInserted(insertStart, toAdd.size)
    }

    fun clear() {
        items.clear()
        animatedItems.clear()
        notifyDataSetChanged()
    }


    private class CenterImageSpan(drawable: Drawable) : ImageSpan(drawable) {
        override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val rect = drawable.bounds
            if (fm != null) {
                val pfm = paint.fontMetricsInt
                val mid = (pfm.ascent + pfm.descent) / 2
                fm.ascent = mid - rect.height() / 2
                fm.descent = mid + rect.height() / 2
                fm.top = fm.ascent
                fm.bottom = fm.descent
            }
            return rect.right
        }

        override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val b = drawable
            canvas.save()
            val fm = paint.fontMetricsInt
            val mid = (fm.ascent + fm.descent) / 2
            val transY = y + mid - b.bounds.height() / 2
            canvas.translate(x, transY.toFloat())
            b.draw(canvas)
            canvas.restore()
        }
    }
}

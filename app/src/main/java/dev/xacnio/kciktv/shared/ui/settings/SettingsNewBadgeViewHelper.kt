/**
 * File: SettingsNewBadgeViewHelper.kt
 *
 * Description: Reusable UI helper that creates and updates compact theme-matched "NEW" pill badges
 * for settings categories and rows without altering any other view's background or corner radius.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.settings

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import kotlin.math.roundToInt

object SettingsNewBadgeViewHelper {

    const val DEFAULT_LABEL = "NEW"
    private const val THEME_IGNORE_TAG = "theme_ignore"
    private const val PILL_CORNER_RADIUS_DP = 999f
    private const val HORIZONTAL_PADDING_DP = 6f
    private const val VERTICAL_PADDING_DP = 2f
    private const val TEXT_SIZE_SP = 9.5f
    private const val LETTER_SPACING = 0.06f
    private const val DEFAULT_MARGIN_DP = 8f

    /**
     * Builds a compact pill [TextView] styled from [palette] (`accentFill` + `onAccentFill`).
     * Tagged with `"theme_ignore"` so [ThemeEngine.applyToViewTree] leaves its pill drawable intact;
     * call [refreshBadgesInTree] after live theme changes.
     */
    fun createBadge(
        context: Context,
        palette: AppThemePalette = ThemeEngine.resolve(context),
        label: String = DEFAULT_LABEL,
        marginStartDp: Float = DEFAULT_MARGIN_DP,
        marginEndDp: Float = 0f
    ): TextView {
        val density = context.resources.displayMetrics.density
        val padH = (HORIZONTAL_PADDING_DP * density).roundToInt()
        val padV = (VERTICAL_PADDING_DP * density).roundToInt()
        return NewBadgeTextView(context).apply {
            tag = THEME_IGNORE_TAG
            text = label
            textSize = TEXT_SIZE_SP
            setTypeface(typeface, Typeface.BOLD)
            isAllCaps = true
            includeFontPadding = false
            letterSpacing = LETTER_SPACING
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(padH, padV, padH, padV)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (marginStartDp * density).roundToInt()
                marginEnd = (marginEndDp * density).roundToInt()
                gravity = Gravity.CENTER_VERTICAL
            }
            applyTheme(this, palette, density)
        }
    }

    /**
     * Updates the pill background fill and contrast text color on [badge] using [palette].
     * Safe to call on any badge created by this helper without touching sibling views.
     */
    fun applyTheme(
        badge: TextView,
        palette: AppThemePalette,
        density: Float = badge.resources.displayMetrics.density
    ) {
        badge.setTextColor(palette.onAccentFill)
        badge.background = ThemeEngine.makeRoundedBg(
            fillColor = palette.accentFill,
            cornerRadiusDp = PILL_CORNER_RADIUS_DP,
            density = density
        )
    }

    /**
     * Re-applies [palette] to all badges created by this helper inside [root].
     */
    fun refreshBadgesInTree(root: View?, palette: AppThemePalette) {
        if (root == null) return
        val density = root.resources.displayMetrics.density
        refreshRecursive(root, palette, density)
    }

    private fun refreshRecursive(view: View, palette: AppThemePalette, density: Float) {
        if (view is NewBadgeTextView) {
            applyTheme(view, palette, density)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                refreshRecursive(view.getChildAt(i), palette, density)
            }
        }
    }

    /**
     * Inserts or updates a "NEW" badge inside a horizontal [row] right before [trailingView]
     * (e.g., chevron icon or toggle switch). Never modifies [row] or sibling corner radii.
     */
    fun attachBeforeTrailingView(
        row: LinearLayout,
        trailingView: View?,
        palette: AppThemePalette,
        visible: Boolean,
        label: String = DEFAULT_LABEL
    ): TextView? {
        val existing = findDirectBadgeChild(row)
        if (existing != null) {
            existing.text = label
            existing.visibility = if (visible) View.VISIBLE else View.GONE
            applyTheme(existing, palette)
            return existing
        }
        if (!visible) return null

        val badge = createBadge(
            context = row.context,
            palette = palette,
            label = label,
            marginStartDp = DEFAULT_MARGIN_DP,
            marginEndDp = DEFAULT_MARGIN_DP
        )
        val insertIndex = trailingView?.let { row.indexOfChild(it) }?.takeIf { it >= 0 } ?: row.childCount
        row.addView(badge, insertIndex)
        return badge
    }

    /**
     * Attaches or updates a "NEW" badge inline immediately after [titleView] text.
     * Wraps [titleView] once in a horizontal [BadgeTitleRow] that keeps the badge visible even
     * when long localized titles approach the available width. Never modifies [titleView]'s
     * background, text color, or corner radius.
     */
    fun attachInlineAfterTitle(
        titleView: TextView,
        palette: AppThemePalette,
        visible: Boolean,
        label: String = DEFAULT_LABEL
    ): TextView? {
        val parent = titleView.parent
        if (parent is BadgeTitleRow) {
            val existing = findDirectBadgeChild(parent) ?: return null
            existing.text = label
            existing.visibility = if (visible) View.VISIBLE else View.GONE
            applyTheme(existing, palette)
            return existing
        }
        if (!visible) return null
        val container = parent as? ViewGroup ?: return null

        val index = container.indexOfChild(titleView)
        if (index < 0) return null

        val originalParams = titleView.layoutParams
        val wrapper = BadgeTitleRow(titleView.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = originalParams
        }
        val badge = createBadge(
            context = titleView.context,
            palette = palette,
            label = label,
            marginStartDp = DEFAULT_MARGIN_DP,
            marginEndDp = 0f
        )

        container.removeViewAt(index)
        wrapper.addView(
            titleView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        wrapper.addView(badge)
        container.addView(wrapper, index)
        return badge
    }

    private fun findDirectBadgeChild(container: ViewGroup): NewBadgeTextView? {
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child is NewBadgeTextView) return child
        }
        return null
    }

    private class NewBadgeTextView(context: Context) : AppCompatTextView(context)

    private class BadgeTitleRow(context: Context) : LinearLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val title = getChildAt(0)
            val badge = getChildAt(1)
            val widthMode = MeasureSpec.getMode(widthMeasureSpec)
            if (title != null && badge != null && badge.visibility != View.GONE &&
                widthMode != MeasureSpec.UNSPECIFIED
            ) {
                val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
                val badgeLp = badge.layoutParams as? MarginLayoutParams
                val badgeMargins = (badgeLp?.leftMargin ?: 0) + (badgeLp?.rightMargin ?: 0)
                badge.measure(
                    MeasureSpec.makeMeasureSpec(maxWidth.coerceAtLeast(0), MeasureSpec.AT_MOST),
                    heightMeasureSpec
                )
                val availableForTitle = (maxWidth - badge.measuredWidth - badgeMargins).coerceAtLeast(0)
                title.measure(
                    MeasureSpec.makeMeasureSpec(availableForTitle, MeasureSpec.AT_MOST),
                    heightMeasureSpec
                )
                val totalWidth = (title.measuredWidth + badge.measuredWidth + badgeMargins +
                    paddingLeft + paddingRight)
                val totalHeight = maxOf(title.measuredHeight, badge.measuredHeight) +
                    paddingTop + paddingBottom
                setMeasuredDimension(
                    resolveSize(totalWidth, widthMeasureSpec),
                    resolveSize(totalHeight, heightMeasureSpec)
                )
            } else {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }
    }
}

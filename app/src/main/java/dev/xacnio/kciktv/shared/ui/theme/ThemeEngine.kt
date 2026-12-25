/**
 * File: ThemeEngine.kt
 *
 * Description: Android theme palette resolver, process-wide cache, and universal reversible view/drawable engine.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.theme

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableContainer
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.drawable.VectorDrawable
import android.os.Build
import android.os.Message
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.graphics.drawable.DrawableWrapperCompat
import androidx.appcompat.widget.SwitchCompat
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.LayoutInflaterCompat
import androidx.core.widget.CompoundButtonCompat
import androidx.core.widget.ImageViewCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.Chip
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.slider.RangeSlider
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import java.lang.reflect.Field
import kotlin.math.roundToInt

object ThemeEngine {

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val AUTO_NS = "http://schemas.android.com/apk/res-auto"

    private val CLASS_PREFIX_LIST = arrayOf(
        "android.widget.",
        "android.webkit.",
        "android.app.",
        "android.view."
    )

    private val APP_TINT_ATTR = intArrayOf(androidx.appcompat.R.attr.tint)

    private val STATE_EVAL_SETS: Array<IntArray> = arrayOf(
        intArrayOf(-android.R.attr.state_enabled),
        intArrayOf(android.R.attr.state_checked, android.R.attr.state_pressed),
        intArrayOf(android.R.attr.state_checked),
        intArrayOf(android.R.attr.state_selected),
        intArrayOf(android.R.attr.state_activated),
        intArrayOf(android.R.attr.state_focused),
        intArrayOf(android.R.attr.state_pressed),
        intArrayOf()
    )

    private data class CacheKey(
        val enabled: Boolean,
        val normalizedSeed: String,
        val wallpaperSample: Int
    )

    private data class CacheEntry(
        val key: CacheKey,
        val palette: AppThemePalette
    )

    @Volatile
    private var cached: CacheEntry? = null

    fun invalidateCache() {
        cached = null
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    fun isWallpaperColorsSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun wallpaperSwatchColor(context: Context): Int {
        return if (isWallpaperColorsSupported()) {
            ContextCompat.getColor(context, android.R.color.system_accent1_500)
        } else {
            MaterialYouPalette.DEFAULT_FALLBACK_SEED_COLOR
        }
    }

    fun resolve(context: Context, prefs: AppPreferences): AppThemePalette {
        val enabled = prefs.systemPaletteEnabled
        if (!enabled) {
            val current = cached
            if (current != null && !current.key.enabled) {
                return current.palette
            }
            val key = CacheKey(enabled = false, normalizedSeed = "", wallpaperSample = 0)
            cached = CacheEntry(key, MaterialYouPalette.DEFAULT_KICK)
            return MaterialYouPalette.DEFAULT_KICK
        }

        val seed = prefs.systemPaletteSeed
        val useWallpaper = seed.isEmpty() && isWallpaperColorsSupported()
        val wallpaperSample = if (useWallpaper) wallpaperSwatchColor(context) else 0
        val key = CacheKey(
            enabled = true,
            normalizedSeed = seed,
            wallpaperSample = wallpaperSample
        )

        cached?.let { entry ->
            if (entry.key == key) return entry.palette
        }

        val resolved = if (useWallpaper) {
            MaterialYouPalette.fromWallpaperTones(
                accent200 = ContextCompat.getColor(context, android.R.color.system_accent1_200),
                accent600 = ContextCompat.getColor(context, android.R.color.system_accent1_600),
                accent700 = ContextCompat.getColor(context, android.R.color.system_accent1_700),
                accent800 = ContextCompat.getColor(context, android.R.color.system_accent1_800),
                neutral1_900 = ContextCompat.getColor(context, android.R.color.system_neutral1_900),
                neutral2_900 = ContextCompat.getColor(context, android.R.color.system_neutral2_900),
                neutral2_800 = ContextCompat.getColor(context, android.R.color.system_neutral2_800),
                neutral2_700 = ContextCompat.getColor(context, android.R.color.system_neutral2_700),
                neutral1_50 = ContextCompat.getColor(context, android.R.color.system_neutral1_50),
                neutral2_200 = ContextCompat.getColor(context, android.R.color.system_neutral2_200),
                neutral2_300 = ContextCompat.getColor(context, android.R.color.system_neutral2_300)
            )
        } else {
            MaterialYouPalette.fromSeed(seed.ifEmpty { MaterialYouPalette.DEFAULT_FALLBACK_SEED_HEX })
        }

        cached = CacheEntry(key, resolved)
        return resolved
    }

    fun resolve(context: Context): AppThemePalette = resolve(context, AppPreferences(context))

    fun resolveAccentColor(context: Context, prefs: AppPreferences): Int = resolve(context, prefs).accent

    // Pure color forwarding methods
    fun isKickAccentRgb(argbOrRgb: Int): Boolean = MaterialYouPalette.isKickAccentRgb(argbOrRgb)

    fun isKickDarkGreenContainerRgb(argbOrRgb: Int): Boolean =
        MaterialYouPalette.isKickDarkGreenContainerRgb(argbOrRgb)

    fun resolveChatterColor(
        rawHex: String?,
        palette: AppThemePalette,
        nullFallbackColor: Int = palette.accent
    ): Int = MaterialYouPalette.resolveChatterColor(rawHex, palette, nullFallbackColor)

    fun remapColor(argb: Int, palette: AppThemePalette, isThinDivider: Boolean = false): Int =
        MaterialYouPalette.remapColor(argb, palette, isThinDivider)

    fun toCssHex(argb: Int): String = MaterialYouPalette.toCssHex(argb)

    // Drawable & Tint Factories
    fun makeRoundedBg(
        fillColor: Int,
        cornerRadiusDp: Float,
        density: Float,
        strokeColor: Int? = null,
        strokeWidthDp: Float = 0f
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusDp * density
            if (strokeColor != null && strokeWidthDp > 0f) {
                setStroke((strokeWidthDp * density).roundToInt().coerceAtLeast(1), strokeColor)
            }
        }
    }

    fun makeTopRoundedSheetBg(
        fillColor: Int,
        topRadiusDp: Float = 24f,
        density: Float
    ): GradientDrawable {
        val radius = topRadiusDp * density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
        }
    }

    fun makeSwitchTrackTint(palette: AppThemePalette): ColorStateList {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf()
        )
        val colors = if (palette.isMaterialYou) {
            intArrayOf(palette.accentContainer, palette.divider)
        } else {
            intArrayOf(palette.accent, 0xFF333333.toInt())
        }
        return ColorStateList(states, colors)
    }

    fun makeSwitchThumbTint(palette: AppThemePalette): ColorStateList {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf()
        )
        val colors = if (palette.isMaterialYou) {
            intArrayOf(palette.accent, palette.textSecondary)
        } else {
            intArrayOf(palette.accent, 0xFFFFFFFF.toInt())
        }
        return ColorStateList(states, colors)
    }

    fun makeSeekBarTint(palette: AppThemePalette): ColorStateList = ColorStateList.valueOf(palette.accent)

    fun makeCheckableTint(palette: AppThemePalette): ColorStateList {
        val states = arrayOf(
            intArrayOf(-android.R.attr.state_enabled),
            intArrayOf(android.R.attr.state_checked),
            intArrayOf()
        )
        val unchecked = if (palette.isMaterialYou) palette.textMuted else 0xFF808080.toInt()
        val disabled = MaterialYouPalette.withAlpha(unchecked, 0.38f)
        return ColorStateList(states, intArrayOf(disabled, palette.accent, unchecked))
    }

    fun makeChipBackgroundTint(palette: AppThemePalette): ColorStateList {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(android.R.attr.state_selected),
            intArrayOf()
        )
        val checked = if (palette.isMaterialYou) palette.accentContainer else 0xFF1A3D0A.toInt()
        val unchecked = if (palette.isMaterialYou) palette.surfaceInput else 0xFF2A2A2A.toInt()
        return ColorStateList(states, intArrayOf(checked, checked, unchecked))
    }

    fun makeChipTextTint(palette: AppThemePalette): ColorStateList {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(android.R.attr.state_selected),
            intArrayOf()
        )
        val checked = palette.accent
        val unchecked = if (palette.isMaterialYou) palette.textSecondary else 0xFFAAAAAA.toInt()
        return ColorStateList(states, intArrayOf(checked, checked, unchecked))
    }

    fun remapColorStateList(
        csl: ColorStateList,
        palette: AppThemePalette,
        isThinDivider: Boolean = false,
        pairedWithAccentFill: Boolean = false
    ): ColorStateList {
        if (!palette.isMaterialYou) return csl
        if (!csl.isStateful) {
            val orig = csl.defaultColor
            val alpha = (orig ushr 24) and 0xFF
            val mapped = if (pairedWithAccentFill && (orig and 0x00FFFFFF) == 0x000000 && alpha >= 0x80) {
                (alpha shl 24) or (palette.onAccent and 0x00FFFFFF)
            } else {
                remapColor(orig, palette, isThinDivider)
            }
            return if (mapped != orig) ColorStateList.valueOf(mapped) else csl
        }

        var changed = false
        val mappedColors = IntArray(STATE_EVAL_SETS.size) { index ->
            val stateSet = STATE_EVAL_SETS[index]
            val orig = csl.getColorForState(stateSet, csl.defaultColor)
            val isActive = stateSet.any {
                it == android.R.attr.state_checked ||
                    it == android.R.attr.state_selected ||
                    it == android.R.attr.state_activated
            }
            val alpha = (orig ushr 24) and 0xFF
            val mapped = if (pairedWithAccentFill && isActive && (orig and 0x00FFFFFF) == 0x000000 && alpha > 0) {
                (alpha shl 24) or (palette.onAccent and 0x00FFFFFF)
            } else {
                remapColor(orig, palette, isThinDivider)
            }
            if (mapped != orig) changed = true
            mapped
        }
        return if (changed) ColorStateList(STATE_EVAL_SETS, mappedColors) else csl
    }

    fun remapDrawable(
        drawable: Drawable?,
        palette: AppThemePalette,
        isThinDivider: Boolean = false,
        resId: Int = 0
    ): Drawable? {
        if (drawable == null) return null

        if (isAllowlistedGreenVector(resId)) {
            val wrapped = DrawableCompat.wrap(drawable.mutate())
            val tint = if (palette.isMaterialYou) palette.accent else MaterialYouPalette.DEFAULT_KICK_ACCENT
            DrawableCompat.setTint(wrapped, tint)
            return wrapped
        }

        val unwrapped = DrawableCompat.unwrap<Drawable>(drawable)
        if (unwrapped is VectorDrawable || unwrapped is VectorDrawableCompat || unwrapped is BitmapDrawable) {
            return drawable
        }

        if (!palette.isMaterialYou) return drawable

        return when (drawable) {
            is ColorDrawable -> {
                val d = drawable.mutate() as ColorDrawable
                val mapped = remapColor(d.color, palette, isThinDivider)
                if (mapped != d.color) d.color = mapped
                d
            }
            is GradientDrawable -> {
                val d = drawable.mutate() as GradientDrawable
                remapGradientDrawableInPlace(d, palette, isThinDivider)
                d
            }
            is MaterialShapeDrawable -> {
                val d = drawable.mutate() as MaterialShapeDrawable
                d.fillColor?.let { csl ->
                    val mapped = remapColorStateList(csl, palette, isThinDivider)
                    if (mapped !== csl) d.fillColor = mapped
                }
                if (d.strokeWidth > 0f) {
                    d.strokeColor?.let { csl ->
                        val mapped = remapColorStateList(csl, palette)
                        if (mapped !== csl) d.strokeColor = mapped
                    }
                }
                d
            }
            is RippleDrawable -> {
                val d = drawable.mutate() as RippleDrawable
                for (i in 0 until d.numberOfLayers) {
                    val child = d.getDrawable(i) ?: continue
                    val prevLevel = child.level
                    val mapped = remapDrawable(child, palette, isThinDivider)
                    if (mapped != null && mapped !== child) {
                        mapped.level = prevLevel
                        d.setDrawable(i, mapped)
                    }
                }
                RippleReflection.getRippleColor(d)?.let { rippleCsl ->
                    val def = rippleCsl.defaultColor
                    val pressed = rippleCsl.getColorForState(intArrayOf(android.R.attr.state_pressed), def)
                    if (isKickAccentRgb(def) || isKickAccentRgb(pressed)) {
                        d.setColor(ColorStateList.valueOf(MaterialYouPalette.withAlpha(palette.accent, 0.24f)))
                    }
                }
                d
            }
            is LayerDrawable -> {
                val d = drawable.mutate() as LayerDrawable
                for (i in 0 until d.numberOfLayers) {
                    val child = d.getDrawable(i) ?: continue
                    val prevLevel = child.level
                    val mapped = remapDrawable(child, palette, isThinDivider)
                    if (mapped != null && mapped !== child) {
                        mapped.level = prevLevel
                        d.setDrawable(i, mapped)
                    }
                }
                d
            }
            is StateListDrawable -> {
                val d = drawable.mutate() as StateListDrawable
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Api29Helper.remapStateListDrawable(d, palette, isThinDivider)
                } else {
                    (d.constantState as? DrawableContainer.DrawableContainerState)?.let { cs ->
                        for (i in 0 until cs.childCount) {
                            cs.getChild(i)?.let { child ->
                                remapDrawable(child, palette, isThinDivider)
                            }
                        }
                    }
                }
                d
            }
            is DrawableWrapper -> {
                val d = drawable.mutate() as DrawableWrapper
                val inner = d.drawable
                if (inner != null) {
                    val prevLevel = inner.level
                    val mapped = remapDrawable(inner, palette, isThinDivider)
                    if (mapped != null && mapped !== inner) {
                        mapped.level = prevLevel
                        d.drawable = mapped
                    }
                }
                d
            }
            is DrawableWrapperCompat -> {
                val d = drawable.mutate() as DrawableWrapperCompat
                val inner = d.drawable
                if (inner != null) {
                    val prevLevel = inner.level
                    val mapped = remapDrawable(inner, palette, isThinDivider)
                    if (mapped != null && mapped !== inner) {
                        mapped.level = prevLevel
                        d.drawable = mapped
                    }
                }
                d
            }
            else -> {
                if (unwrapped !== drawable) {
                    remapDrawable(unwrapped, palette, isThinDivider)
                }
                drawable
            }
        }
    }

    fun applyToViewTree(root: View?, palette: AppThemePalette) {
        if (root == null || shouldSkipView(root)) return
        applyToView(root, palette)
        if (root is ViewGroup && root !is RecyclerView) {
            for (i in 0 until root.childCount) {
                applyToViewTree(root.getChildAt(i), palette)
            }
        }
    }

    fun applyToView(view: View, palette: AppThemePalette) {
        if (shouldSkipView(view)) return

        val snapshot = getOrCreateSnapshot(view)
        captureOrRefreshBaseline(view, snapshot)

        // Fast-path: cold start in default Kick mode when view was never themed
        if (!palette.isMaterialYou && !snapshot.wasThemed) {
            snapshot.lastPalette = palette
            if (view is RecyclerView) {
                hookRecyclerView(view, palette)
            }
            return
        }

        val density = view.resources.displayMetrics.density
        val maxDividerPx = (3f * density).roundToInt().coerceAtLeast(3)
        val lpHeight = view.layoutParams?.height ?: -1
        val isThinDivider = view !is ViewGroup && (
            (lpHeight in 1..maxDividerPx) ||
                (lpHeight <= 0 && view.height in 1..maxDividerPx)
            )

        // 1. Base View background, backgroundTintList, foreground, foregroundTintList
        val managesOwnInternalBg = view is CardView || view is MaterialButton || view is Chip
        if (!managesOwnInternalBg) {
            if (palette.isMaterialYou) {
                val freshBg = cloneBaselineDrawable(snapshot.origBgConstantState, snapshot.origBgColorFallback)
                if (freshBg != null) {
                    val remapped = remapDrawable(freshBg, palette, isThinDivider, snapshot.bgResId)
                    setViewBackgroundPreservingPadding(view, remapped)
                }
                snapshot.origBgTint?.let { origTint ->
                    view.backgroundTintList = remapColorStateList(origTint, palette, isThinDivider)
                }
            } else {
                if (snapshot.origBgConstantState != null || snapshot.origBgColorFallback != null) {
                    val restoredBg = cloneBaselineDrawable(snapshot.origBgConstantState, snapshot.origBgColorFallback)
                    setViewBackgroundPreservingPadding(view, restoredBg)
                }
                view.backgroundTintList = snapshot.origBgTint
            }
            snapshot.lastAppliedBgIdentity = System.identityHashCode(view.background)
            snapshot.lastAppliedBgTint = view.backgroundTintList
        }

        if (snapshot.origFgConstantState != null || snapshot.origFgTint != null) {
            if (palette.isMaterialYou) {
                snapshot.origFgConstantState?.let { cs ->
                    val freshFg = cloneBaselineDrawable(cs, null)
                    view.foreground = remapDrawable(freshFg, palette, isThinDivider)
                }
                snapshot.origFgTint?.let { origTint ->
                    view.foregroundTintList = remapColorStateList(origTint, palette, isThinDivider)
                }
            } else {
                snapshot.origFgConstantState?.let { cs ->
                    view.foreground = cloneBaselineDrawable(cs, null)
                }
                view.foregroundTintList = snapshot.origFgTint
            }
            snapshot.lastAppliedFgIdentity = System.identityHashCode(view.foreground)
        }

        // 2. CardView / MaterialCardView
        if (view is CardView) {
            if (palette.isMaterialYou) {
                snapshot.origCardBg?.let { view.setCardBackgroundColor(remapColorStateList(it, palette)) }
            } else {
                snapshot.origCardBg?.let { view.setCardBackgroundColor(it) }
            }
            snapshot.lastAppliedCardBg = view.cardBackgroundColor

            if (view is MaterialCardView) {
                if (palette.isMaterialYou) {
                    snapshot.origCardStroke?.let { view.setStrokeColor(remapColorStateList(it, palette)) }
                    snapshot.origCardRipple?.let { view.rippleColor = remapColorStateList(it, palette) }
                    snapshot.origCardCheckedTint?.let { view.checkedIconTint = remapColorStateList(it, palette) }
                } else {
                    snapshot.origCardStroke?.let { view.setStrokeColor(it) }
                    view.rippleColor = snapshot.origCardRipple
                    view.checkedIconTint = snapshot.origCardCheckedTint
                }
            }
        }

        // 3. MaterialButton
        if (view is MaterialButton) {
            if (palette.isMaterialYou) {
                snapshot.origBgTint?.let { view.backgroundTintList = remapColorStateList(it, palette) }
                snapshot.origBtnStroke?.let { view.strokeColor = remapColorStateList(it, palette) }
                if (snapshot.hasOpaqueAccentFill) {
                    view.setTextColor(palette.onAccent)
                    if (view.icon != null || snapshot.origBtnIconTint != null) {
                        view.iconTint = ColorStateList.valueOf(palette.onAccent)
                    }
                    view.rippleColor = ColorStateList.valueOf(MaterialYouPalette.withAlpha(palette.onAccent, 0.16f))
                } else {
                    snapshot.origBtnIconTint?.let { view.iconTint = remapColorStateList(it, palette) }
                    snapshot.origBtnRipple?.let { view.rippleColor = remapColorStateList(it, palette) }
                }
            } else {
                view.backgroundTintList = snapshot.origBgTint
                view.strokeColor = snapshot.origBtnStroke
                view.iconTint = snapshot.origBtnIconTint
                view.rippleColor = snapshot.origBtnRipple
            }
            snapshot.lastAppliedBgTint = view.backgroundTintList
        }

        // 4. Chip
        if (view is Chip) {
            if (palette.isMaterialYou) {
                snapshot.origChipBg?.let { view.chipBackgroundColor = remapColorStateList(it, palette) }
                snapshot.origChipStroke?.let { view.chipStrokeColor = remapColorStateList(it, palette) }
                snapshot.origChipCheckedTint?.let {
                    view.checkedIconTint = if (snapshot.chipPairedWithAccentFill) {
                        ColorStateList.valueOf(palette.onAccent)
                    } else {
                        remapColorStateList(it, palette)
                    }
                }
                snapshot.origChipIconTint?.let {
                    view.chipIconTint = remapColorStateList(it, palette, pairedWithAccentFill = snapshot.chipPairedWithAccentFill)
                }
                snapshot.origChipCloseTint?.let {
                    view.closeIconTint = remapColorStateList(it, palette, pairedWithAccentFill = snapshot.chipPairedWithAccentFill)
                }
                snapshot.origChipRipple?.let { view.rippleColor = remapColorStateList(it, palette) }
            } else {
                view.chipBackgroundColor = snapshot.origChipBg
                view.chipStrokeColor = snapshot.origChipStroke
                view.checkedIconTint = snapshot.origChipCheckedTint
                view.chipIconTint = snapshot.origChipIconTint
                view.closeIconTint = snapshot.origChipCloseTint
                view.rippleColor = snapshot.origChipRipple
            }
        }

        // 5. Switches & Checkables
        when {
            view is SwitchMaterial -> {
                view.isUseMaterialThemeColors = false
                view.trackTintList = makeSwitchTrackTint(palette)
                view.thumbTintList = makeSwitchThumbTint(palette)
            }
            view is SwitchCompat -> {
                view.trackTintList = makeSwitchTrackTint(palette)
                view.thumbTintList = makeSwitchThumbTint(palette)
            }
            view is Switch -> {
                view.trackTintList = makeSwitchTrackTint(palette)
                view.thumbTintList = makeSwitchThumbTint(palette)
            }
            view is CompoundButton && view !is Chip -> {
                if (view is MaterialRadioButton) view.isUseMaterialThemeColors = false
                if (view is MaterialCheckBox) view.isUseMaterialThemeColors = false
                if (palette.isMaterialYou) {
                    CompoundButtonCompat.setButtonTintList(view, makeCheckableTint(palette))
                } else {
                    CompoundButtonCompat.setButtonTintList(view, snapshot.origButtonTint ?: makeCheckableTint(palette))
                }
            }
        }

        if (view is CheckedTextView) {
            if (palette.isMaterialYou) {
                view.checkMarkTintList = snapshot.origCheckMarkTint?.let { remapColorStateList(it, palette) }
                    ?: makeCheckableTint(palette)
            } else {
                view.checkMarkTintList = snapshot.origCheckMarkTint
            }
        }

        // 6. ProgressBar & SeekBar
        if (view is ProgressBar) {
            applyToProgressBar(view, snapshot, palette)
        }

        // 7. Sliders
        if (view is Slider) {
            view.trackActiveTintList = ColorStateList.valueOf(palette.accent)
            view.thumbTintList = ColorStateList.valueOf(palette.accent)
            view.trackInactiveTintList = ColorStateList.valueOf(
                if (palette.isMaterialYou) palette.divider else 0xFF333333.toInt()
            )
            view.haloTintList = ColorStateList.valueOf(MaterialYouPalette.withAlpha(palette.accent, 0.24f))
        } else if (view is RangeSlider) {
            view.trackActiveTintList = ColorStateList.valueOf(palette.accent)
            view.thumbTintList = ColorStateList.valueOf(palette.accent)
            view.trackInactiveTintList = ColorStateList.valueOf(
                if (palette.isMaterialYou) palette.divider else 0xFF333333.toInt()
            )
            view.haloTintList = ColorStateList.valueOf(MaterialYouPalette.withAlpha(palette.accent, 0.24f))
        }

        // 8. TabLayout, BottomNavigationView, SwipeRefreshLayout, TextInputLayout, ShapeableImageView
        if (view is TabLayout) {
            if (palette.isMaterialYou) {
                view.setSelectedTabIndicatorColor(palette.accent)
                view.setTabTextColors(palette.textMuted, palette.accent)
                view.tabRippleColor = ColorStateList.valueOf(MaterialYouPalette.withAlpha(palette.accent, 0.20f))
            } else {
                view.setSelectedTabIndicatorColor(MaterialYouPalette.DEFAULT_KICK_ACCENT)
                snapshot.origTabTextColors?.let { view.tabTextColors = it }
                view.tabRippleColor = snapshot.origTabRipple
            }
        }

        if (view is BottomNavigationView || view is NavigationBarView) {
            val nav = view as NavigationBarView
            if (palette.isMaterialYou) {
                snapshot.origNavIconTint?.let { nav.itemIconTintList = remapColorStateList(it, palette) }
                snapshot.origNavTextColor?.let { nav.itemTextColor = remapColorStateList(it, palette) }
                nav.itemActiveIndicatorColor = snapshot.origNavActiveIndicator?.let {
                    remapColorStateList(it, palette)
                } ?: ColorStateList.valueOf(MaterialYouPalette.withAlpha(palette.accent, 0.25f))
            } else {
                nav.itemIconTintList = snapshot.origNavIconTint
                nav.itemTextColor = snapshot.origNavTextColor
                nav.itemActiveIndicatorColor = snapshot.origNavActiveIndicator
            }
        }

        if (view is SwipeRefreshLayout) {
            view.setColorSchemeColors(palette.accent)
            view.setProgressBackgroundColorSchemeColor(
                if (palette.isMaterialYou) palette.surfaceElevated else 0xFF222222.toInt()
            )
        }

        if (view is TextInputLayout) {
            if (palette.isMaterialYou) {
                if (snapshot.origTilBoxStrokeColor == 0 || isKickAccentRgb(snapshot.origTilBoxStrokeColor)) {
                    view.setBoxStrokeColorStateList(
                        ColorStateList(
                            arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                            intArrayOf(palette.accent, palette.divider)
                        )
                    )
                } else {
                    view.boxStrokeColor = remapColor(snapshot.origTilBoxStrokeColor, palette)
                }
                if (snapshot.origTilBoxBgColor != 0) {
                    view.boxBackgroundColor = remapColor(snapshot.origTilBoxBgColor, palette)
                }
                view.hintTextColor = snapshot.origTilHintColor?.let { remapColorStateList(it, palette) }
                    ?: ColorStateList.valueOf(palette.accent)
                view.cursorColor = ColorStateList.valueOf(palette.accent)
            } else {
                if (snapshot.origTilBoxStrokeColor != 0) {
                    view.boxStrokeColor = snapshot.origTilBoxStrokeColor
                }
                if (snapshot.origTilBoxBgColor != 0) {
                    view.boxBackgroundColor = snapshot.origTilBoxBgColor
                }
                view.hintTextColor = snapshot.origTilHintColor
                view.cursorColor = snapshot.origTilCursorColor
            }
        }

        if (view is ShapeableImageView) {
            if (palette.isMaterialYou) {
                snapshot.origShapeStroke?.let { view.strokeColor = remapColorStateList(it, palette) }
            } else {
                view.strokeColor = snapshot.origShapeStroke
            }
        }

        // 9. ImageView / ImageButton
        if (view is ImageView) {
            if (isAllowlistedGreenVector(snapshot.srcResId) && view.drawable != null) {
                val tinted = remapDrawable(view.drawable, palette, resId = snapshot.srcResId)
                if (tinted != null) {
                    view.setImageDrawable(tinted)
                }
            }
            if (palette.isMaterialYou) {
                val origTint = snapshot.origImageTint
                if (snapshot.hasOpaqueAccentFill) {
                    if (origTint == null || (origTint.defaultColor and 0x00FFFFFF) == 0x000000) {
                        ImageViewCompat.setImageTintList(view, ColorStateList.valueOf(palette.onAccent))
                    } else {
                        ImageViewCompat.setImageTintList(
                            view,
                            remapColorStateList(origTint, palette, pairedWithAccentFill = true)
                        )
                    }
                } else if (origTint != null) {
                    ImageViewCompat.setImageTintList(view, remapColorStateList(origTint, palette))
                }
            } else {
                ImageViewCompat.setImageTintList(view, snapshot.origImageTint)
            }
            snapshot.lastAppliedImageTint = ImageViewCompat.getImageTintList(view)
        }

        // 10. TextView / EditText
        if (view is TextView) {
            applyToTextView(view, snapshot, palette)
        }

        // 11. RecyclerView
        if (view is RecyclerView) {
            hookRecyclerView(view, palette)
        }

        snapshot.wasThemed = palette.isMaterialYou
        snapshot.lastPalette = palette
    }

    fun installInflaterFactory(activity: Activity, fontProvider: () -> Typeface? = { null }) {
        val inflater = LayoutInflater.from(activity)
        if (inflater.factory2 != null) return
        val base = inflater.cloneInContext(activity)
        LayoutInflaterCompat.setFactory2(
            inflater,
            object : LayoutInflater.Factory2 {
                override fun onCreateView(
                    parent: View?,
                    name: String,
                    context: Context,
                    attrs: AttributeSet
                ): View? {
                    var view: View? = null
                    if (activity is AppCompatActivity) {
                        view = runCatching {
                            activity.delegate.createView(parent, name, context, attrs)
                        }.getOrNull()
                    }
                    if (view == null) {
                        view = createPlatformView(base, context, name, attrs)
                    }
                    if (view == null) return null

                    // Recover app:tint on raw ImageView when Activity extends FragmentActivity
                    if (view is ImageView && ImageViewCompat.getImageTintList(view) == null) {
                        val ta = context.obtainStyledAttributes(attrs, APP_TINT_ATTR)
                        try {
                            if (ta.hasValue(0)) {
                                ta.getColorStateList(0)?.let { csl ->
                                    ImageViewCompat.setImageTintList(view, csl)
                                }
                            }
                        } finally {
                            ta.recycle()
                        }
                    }

                    // Extract XML resource IDs for background, src, and start compound drawable
                    val snapshot = getOrCreateSnapshot(view)
                    val bgRes = attrs.getAttributeResourceValue(ANDROID_NS, "background", 0)
                    if (bgRes != 0) snapshot.bgResId = bgRes

                    var srcRes = attrs.getAttributeResourceValue(ANDROID_NS, "src", 0)
                    if (srcRes == 0) {
                        srcRes = attrs.getAttributeResourceValue(AUTO_NS, "srcCompat", 0)
                        if (srcRes != 0 && view is ImageView && view.drawable == null) {
                            runCatching { AppCompatResources.getDrawable(context, srcRes) }
                                .getOrNull()
                                ?.let { view.setImageDrawable(it) }
                        }
                    }
                    if (srcRes != 0) snapshot.srcResId = srcRes

                    var startDrawableRes = attrs.getAttributeResourceValue(ANDROID_NS, "drawableStart", 0)
                    if (startDrawableRes == 0) {
                        startDrawableRes = attrs.getAttributeResourceValue(ANDROID_NS, "drawableLeft", 0)
                    }
                    if (startDrawableRes == 0) {
                        startDrawableRes = attrs.getAttributeResourceValue(AUTO_NS, "drawableStartCompat", 0)
                    }
                    if (startDrawableRes == 0) {
                        startDrawableRes = attrs.getAttributeResourceValue(AUTO_NS, "drawableLeftCompat", 0)
                    }
                    if (startDrawableRes != 0) snapshot.drawableStartResId = startDrawableRes

                    // Apply user-configured font
                    val tf = fontProvider()
                    if (tf != null && view is TextView && view.tag != "brand_font") {
                        val style = view.typeface?.style ?: Typeface.NORMAL
                        view.typeface = Typeface.create(tf, style)
                    }

                    applyToView(view, resolve(context))
                    return view
                }

                override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
                    onCreateView(null, name, context, attrs)
            }
        )
    }

    fun styleBottomSheet(sheet: BottomSheetDialog, palette: AppThemePalette = resolve(sheet.context)) {
        fun applySheetNow() {
            sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { bs ->
                applyToViewTree(bs, palette)
            }
            applyToViewTree(sheet.window?.decorView, palette)
            if (palette.isMaterialYou) {
                sheet.window?.navigationBarColor = palette.surface
            }
        }

        if (sheet.isShowing) {
            applySheetNow()
        } else {
            val existingShowMsg = DialogShowReflection.cloneShowMessage(sheet)
            sheet.setOnShowListener {
                existingShowMsg?.sendToTarget()
                applySheetNow()
            }
        }
    }

    fun <T : Dialog> styleAlertDialog(
        dialog: T,
        palette: AppThemePalette = resolve(dialog.context)
    ): T {
        fun applyNow() {
            val density = dialog.context.resources.displayMetrics.density
            val decorView = dialog.window?.decorView
            val origBg = decorView?.background
            val isTransparentBg = (origBg as? ColorDrawable)?.alpha == 0

            // Apply tree colors first so recolorDialogBackground runs last on the original window
            // background (preserving InsetDrawable insets and exact cornerRadius/shapeAppearanceModel).
            applyToViewTree(decorView, palette)

            val dialogStrokePx = (1f * density).roundToInt().coerceAtLeast(1)
            val recoloredBg = if (palette.isMaterialYou && !isTransparentBg) {
                recolorDialogBackground(
                    origBg,
                    palette.surfaceElevated,
                    palette.divider,
                    dialogStrokePx
                )
            } else {
                null
            }
            if (recoloredBg != null) {
                dialog.window?.setBackgroundDrawable(recoloredBg)
            }
            if (palette.isMaterialYou &&
                (recoloredBg != null || isTransparentBg) &&
                ColorUtils.calculateLuminance(palette.surfaceElevated) < 0.18
            ) {
                applyDarkDialogTextColors(decorView, palette)
            }

            val buttons: List<Button> = when (dialog) {
                is androidx.appcompat.app.AlertDialog -> listOfNotNull(
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE),
                    dialog.getButton(DialogInterface.BUTTON_NEGATIVE),
                    dialog.getButton(DialogInterface.BUTTON_NEUTRAL)
                )
                is android.app.AlertDialog -> listOfNotNull(
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE),
                    dialog.getButton(DialogInterface.BUTTON_NEGATIVE),
                    dialog.getButton(DialogInterface.BUTTON_NEUTRAL)
                )
                else -> emptyList()
            }

            val padH = (14f * density).roundToInt()
            val padV = (8f * density).roundToInt()
            val cornerPx = 8f * density
            val strokePx = (2.5f * density).roundToInt().coerceAtLeast(1)

            for (btn in buttons) {
                val wasFocusable = btn.isFocusable
                val wasFocusableInTouchMode = btn.isFocusableInTouchMode
                val currentColor = btn.currentTextColor
                if (!isSemanticRed(currentColor)) {
                    val snap = btn.getTag(R.id.tag_theme_snapshot) as? ViewThemeSnapshot
                    if (snap?.hasOpaqueAccentFill == true && palette.isMaterialYou) {
                        btn.setTextColor(palette.onAccent)
                    } else {
                        btn.setTextColor(palette.accent)
                    }
                }
                val focusedDrawable = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = cornerPx
                    setColor(ColorUtils.setAlphaComponent(palette.accent, 76))
                    setStroke(strokePx, palette.accent)
                }
                val pressedDrawable = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = cornerPx
                    setColor(ColorUtils.setAlphaComponent(palette.accent, 50))
                }
                btn.backgroundTintList = null
                btn.background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), focusedDrawable)
                    addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
                    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
                }
                btn.setPadding(padH, padV, padH, padV)
                if (wasFocusable) btn.isFocusable = true
                if (wasFocusableInTouchMode) btn.isFocusableInTouchMode = true
            }
        }

        if (dialog.isShowing) {
            applyNow()
        } else {
            val existingShowMsg = DialogShowReflection.cloneShowMessage(dialog)
            dialog.setOnShowListener {
                existingShowMsg?.sendToTarget()
                applyNow()
            }
        }
        return dialog
    }

    fun <T : Dialog> styleDialog(
        dialog: T,
        palette: AppThemePalette = resolve(dialog.context)
    ): T = styleAlertDialog(dialog, palette)

    // --- Internal Helpers ---

    /**
     * Clones and recolors a dialog window background in place so outer insets (InsetDrawable)
     * and exact corner radii / ShapeAppearanceModel remain identical to the default theme.
     * Returns null when the drawable type should be left untouched (e.g. transparent or 9-patch).
     */
    private fun recolorDialogBackground(
        original: Drawable?,
        fillColor: Int,
        strokeColor: Int,
        strokeWidthPx: Int
    ): Drawable? {
        if (original == null) return null
        if ((original as? ColorDrawable)?.alpha == 0) return null
        // Call newDrawable() without Resources so programmatic GradientDrawable/InsetDrawable/
        // LayerDrawable (whose ConstantState.mDensity is DENSITY_DEFAULT=160 with already-scaled
        // pixel radii/strokes/insets) are NOT density-scaled a second time by Android.
        val cloned = (original.constantState?.newDrawable() ?: original).mutate()
        return if (recolorDialogDrawableInPlace(cloned, fillColor, strokeColor, strokeWidthPx)) {
            cloned
        } else {
            null
        }
    }

    private fun recolorDialogDrawableInPlace(
        drawable: Drawable,
        fillColor: Int,
        strokeColor: Int,
        strokeWidthPx: Int
    ): Boolean {
        return when (drawable) {
            is ColorDrawable -> {
                if (drawable.alpha == 0) return false
                drawable.color = fillColor
                true
            }
            is GradientDrawable -> {
                drawable.setColor(fillColor)
                if (strokeWidthPx > 0) {
                    drawable.setStroke(strokeWidthPx, strokeColor)
                }
                true
            }
            is MaterialShapeDrawable -> {
                drawable.fillColor = ColorStateList.valueOf(fillColor)
                if (strokeWidthPx > 0) {
                    drawable.setStroke(strokeWidthPx.toFloat(), strokeColor)
                }
                true
            }
            is LayerDrawable -> {
                var changed = false
                for (i in 0 until drawable.numberOfLayers) {
                    if (drawable.getId(i) == android.R.id.mask) continue
                    val child = drawable.getDrawable(i) ?: continue
                    val mutated = child.mutate()
                    if (recolorDialogDrawableInPlace(mutated, fillColor, strokeColor, strokeWidthPx)) {
                        if (mutated !== child) drawable.setDrawable(i, mutated)
                        changed = true
                    }
                }
                changed
            }
            is DrawableWrapper -> {
                val inner = drawable.drawable ?: return false
                val mutated = inner.mutate()
                val changed = recolorDialogDrawableInPlace(mutated, fillColor, strokeColor, strokeWidthPx)
                if (changed && mutated !== inner) {
                    drawable.drawable = mutated
                }
                changed
            }
            is DrawableWrapperCompat -> {
                val inner = drawable.drawable ?: return false
                val mutated = inner.mutate()
                val changed = recolorDialogDrawableInPlace(mutated, fillColor, strokeColor, strokeWidthPx)
                if (changed && mutated !== inner) {
                    drawable.drawable = mutated
                }
                changed
            }
            else -> false
        }
    }

    private fun applyDarkDialogTextColors(view: View?, palette: AppThemePalette) {
        if (view == null || shouldSkipView(view)) return
        if (view is TextView && view !is Button) {
            if (isDarkNeutralText(view.currentTextColor)) {
                view.setTextColor(if (view.isEnabled) palette.textPrimary else palette.textSecondary)
            }
            if (view is EditText && isDarkNeutralText(view.currentHintTextColor)) {
                view.setHintTextColor(palette.textSecondary)
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyDarkDialogTextColors(view.getChildAt(index), palette)
            }
        }
    }

    private fun isDarkNeutralText(color: Int): Boolean {
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        return Color.alpha(color) > 0 && maxOf(red, green, blue) < 128 &&
            maxOf(red, green, blue) - minOf(red, green, blue) <= 12
    }

    private fun shouldSkipView(view: View): Boolean {
        if (view.tag == "theme_ignore") return true
        if (view is SurfaceView || view is TextureView || view is WebView) return true
        val clsName = view.javaClass.name
        return clsName == "com.amazonaws.ivs.player.PlayerView" ||
            clsName == "com.journeyapps.barcodescanner.DecoratedBarcodeView"
    }

    private fun isAllowlistedGreenVector(resId: Int): Boolean {
        return resId != 0 && (
            resId == R.drawable.ic_restore ||
                resId == R.drawable.ic_streak_bars ||
                resId == R.drawable.ic_streak
            )
    }

    private fun isSemanticRed(argb: Int): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return r >= 0xB0 && g <= 0x60 && b <= 0x60 && (r - maxOf(g, b)) >= 0x60
    }

    private fun createPlatformView(
        base: LayoutInflater,
        context: Context,
        name: String,
        attrs: AttributeSet
    ): View? {
        if (name.contains('.')) {
            return createSingleView(base, context, name, null, attrs)
        }
        for (prefix in CLASS_PREFIX_LIST) {
            val created = createSingleView(base, context, name, prefix, attrs)
            if (created != null) return created
        }
        return null
    }

    private fun createSingleView(
        base: LayoutInflater,
        context: Context,
        name: String,
        prefix: String?,
        attrs: AttributeSet
    ): View? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Api29Helper.createView(base, context, name, prefix, attrs)
            } else {
                val target = if (context === base.context) base else base.cloneInContext(context)
                @Suppress("DEPRECATION")
                target.createView(name, prefix, attrs)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyToProgressBar(view: ProgressBar, snapshot: ViewThemeSnapshot, palette: AppThemePalette) {
        if (palette.isMaterialYou) {
            if (snapshot.origIndeterminateTint != null) {
                view.indeterminateTintList = remapColorStateList(snapshot.origIndeterminateTint!!, palette)
            } else if (view.isIndeterminate) {
                view.indeterminateTintList = ColorStateList.valueOf(palette.accent)
            }

            val currentPd = view.progressDrawable
            if (snapshot.origProgressDrawableState != null && currentPd != null) {
                val prevBounds = Rect(currentPd.bounds)
                val prevLevel = currentPd.level
                val freshPd = cloneBaselineDrawable(snapshot.origProgressDrawableState, null)
                val mappedPd = remapDrawable(freshPd ?: currentPd, palette)
                if (mappedPd != null && mappedPd !== currentPd) {
                    if (!prevBounds.isEmpty) mappedPd.bounds = prevBounds
                    mappedPd.level = prevLevel
                    view.progressDrawable = mappedPd
                }
            }

            val origProgTint = snapshot.origProgressTint
            if (origProgTint != null) {
                val def = origProgTint.defaultColor
                if (isKickAccentRgb(def) || (def and 0x00FFFFFF) == 0x3BC710) {
                    view.progressTintList = ColorStateList.valueOf(palette.accent)
                    view.progressBackgroundTintList = ColorStateList.valueOf(palette.divider)
                } else {
                    view.progressTintList = remapColorStateList(origProgTint, palette)
                    snapshot.origProgressBgTint?.let {
                        view.progressBackgroundTintList = remapColorStateList(it, palette)
                    }
                }
            }

            if (view is SeekBar) {
                val seekTint = makeSeekBarTint(palette)
                view.progressTintList = seekTint
                view.thumbTintList = seekTint
                view.progressBackgroundTintList = ColorStateList.valueOf(palette.divider)
                val currentThumb = view.thumb
                if (snapshot.origThumbState != null && currentThumb != null) {
                    val prevBounds = Rect(currentThumb.bounds)
                    val freshThumb = cloneBaselineDrawable(snapshot.origThumbState, null)
                    val mappedThumb = remapDrawable(freshThumb ?: currentThumb, palette)
                    if (mappedThumb != null && mappedThumb !== currentThumb) {
                        if (!prevBounds.isEmpty) mappedThumb.bounds = prevBounds
                        view.thumb = mappedThumb
                    }
                }
            }
        } else {
            view.indeterminateTintList = snapshot.origIndeterminateTint
            val currentPd = view.progressDrawable
            if (snapshot.origProgressDrawableState != null && currentPd != null) {
                val prevBounds = Rect(currentPd.bounds)
                val prevLevel = currentPd.level
                val restoredPd = cloneBaselineDrawable(snapshot.origProgressDrawableState, null)
                if (restoredPd != null) {
                    if (!prevBounds.isEmpty) restoredPd.bounds = prevBounds
                    restoredPd.level = prevLevel
                    view.progressDrawable = restoredPd
                }
            }
            view.progressTintList = snapshot.origProgressTint
            view.progressBackgroundTintList = snapshot.origProgressBgTint

            if (view is SeekBar) {
                view.progressTintList = snapshot.origProgressTint ?: makeSeekBarTint(palette)
                view.thumbTintList = snapshot.origThumbTint ?: makeSeekBarTint(palette)
                view.progressBackgroundTintList = snapshot.origProgressBgTint
                val currentThumb = view.thumb
                if (snapshot.origThumbState != null && currentThumb != null) {
                    val prevBounds = Rect(currentThumb.bounds)
                    val restoredThumb = cloneBaselineDrawable(snapshot.origThumbState, null)
                    if (restoredThumb != null) {
                        if (!prevBounds.isEmpty) restoredThumb.bounds = prevBounds
                        view.thumb = restoredThumb
                    }
                }
            }
        }
        snapshot.lastAppliedProgressDrawableIdentity = System.identityHashCode(view.progressDrawable)
        if (view is SeekBar) {
            snapshot.lastAppliedThumbIdentity = System.identityHashCode(view.thumb)
        }
    }

    private fun applyToTextView(view: TextView, snapshot: ViewThemeSnapshot, palette: AppThemePalette) {
        if (palette.isMaterialYou) {
            if (snapshot.hasOpaqueAccentFill) {
                view.setTextColor(palette.onAccent)
            } else {
                val paired = view is Chip && snapshot.chipPairedWithAccentFill
                snapshot.origTextColors?.let { orig ->
                    val mapped = remapColorStateList(orig, palette, pairedWithAccentFill = paired)
                    if (mapped !== view.textColors) {
                        view.setTextColor(mapped)
                    }
                }
            }
            snapshot.origLinkColors?.let { orig ->
                val mapped = remapColorStateList(orig, palette)
                if (mapped !== view.linkTextColors) {
                    view.setLinkTextColor(mapped)
                }
            }
            snapshot.origCompoundTint?.let { orig ->
                TextViewCompat.setCompoundDrawableTintList(view, remapColorStateList(orig, palette))
            }
            remapTextViewCompoundDrawables(view, snapshot, palette)

            if (view is EditText) {
                view.highlightColor = MaterialYouPalette.withAlpha(palette.accent, 0.35f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Api29Helper.tintEditTextCursor(view, palette.accent)
                }
            }
        } else {
            snapshot.origTextColors?.let { view.setTextColor(it) }
            snapshot.origLinkColors?.let { view.setLinkTextColor(it) }
            TextViewCompat.setCompoundDrawableTintList(view, snapshot.origCompoundTint)
            remapTextViewCompoundDrawables(view, snapshot, palette)

            if (view is EditText) {
                view.highlightColor = snapshot.origHighlightColor
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Api29Helper.tintEditTextCursor(view, MaterialYouPalette.DEFAULT_KICK_ACCENT)
                }
            }
        }
        snapshot.lastAppliedTextColors = view.textColors
    }

    private fun remapTextViewCompoundDrawables(
        view: TextView,
        snapshot: ViewThemeSnapshot,
        palette: AppThemePalette
    ) {
        val rel = view.compoundDrawablesRelative
        var relChanged = false
        val newRel = Array<Drawable?>(4) { idx ->
            val d = rel[idx] ?: return@Array null
            val resId = if (idx == 0) snapshot.drawableStartResId else 0
            val prevBounds = Rect(d.bounds)
            val mapped = remapDrawable(d, palette, resId = resId)
            if (mapped != null && !prevBounds.isEmpty) {
                mapped.bounds = prevBounds
            }
            if (mapped !== d || isAllowlistedGreenVector(resId)) relChanged = true
            mapped
        }
        if (relChanged) {
            view.setCompoundDrawablesRelative(newRel[0], newRel[1], newRel[2], newRel[3])
        }
    }

    private fun hookRecyclerView(rv: RecyclerView, palette: AppThemePalette) {
        if (rv.getTag(R.id.tag_theme_rv_hooked) != true) {
            rv.setTag(R.id.tag_theme_rv_hooked, true)
            rv.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(child: View) {
                    applyToViewTree(child, resolve(child.context))
                }

                override fun onChildViewDetachedFromWindow(child: View) = Unit
            })
        }
        val prevPalette = rv.getTag(R.id.tag_theme_last_palette) as? AppThemePalette
        if (prevPalette != palette) {
            rv.setTag(R.id.tag_theme_last_palette, palette)
            if (prevPalette != null) {
                rv.recycledViewPool.clear()
            }
        }
        for (i in 0 until rv.childCount) {
            applyToViewTree(rv.getChildAt(i), palette)
        }
    }

    private fun setViewBackgroundPreservingPadding(view: View, bg: Drawable?) {
        val pL = view.paddingLeft
        val pT = view.paddingTop
        val pR = view.paddingRight
        val pB = view.paddingBottom
        view.background = bg
        if (view.paddingLeft != pL || view.paddingTop != pT || view.paddingRight != pR || view.paddingBottom != pB) {
            view.setPadding(pL, pT, pR, pB)
        }
    }

    /**
     * Clones a Drawable's ConstantState without passing Resources to newDrawable().
     * Passing Resources triggers GradientDrawable/InsetDrawable/LayerDrawable density scaling
     * from DENSITY_DEFAULT (160) to densityDpi on programmatically constructed drawables whose
     * corner radii, strokes, and insets are already in device pixels, multiplying them by density
     * a second time (e.g. 24dp bottom sheet corners becoming 48dp at 320dpi or 72dp at 480dpi).
     * Resource-inflated drawables already hold resolved device-density dimensions in ConstantState.
     */
    private fun clonePrivateConstantState(drawable: Drawable?): Drawable.ConstantState? {
        val cs = drawable?.constantState ?: return null
        return runCatching {
            cs.newDrawable().mutate().constantState ?: cs
        }.getOrElse { cs }
    }

    private fun cloneBaselineDrawable(
        cs: Drawable.ConstantState?,
        colorFallback: Int?
    ): Drawable? {
        if (cs != null) {
            val cloned = runCatching { cs.newDrawable().mutate() }.getOrNull()
            if (cloned != null) return cloned
        }
        if (colorFallback != null) {
            return ColorDrawable(colorFallback)
        }
        return null
    }

    private fun isColorFromPalette(argb: Int, palette: AppThemePalette?): Boolean {
        if (palette == null || !palette.isMaterialYou) return false
        val rgb = argb and 0x00FFFFFF
        return rgb == (palette.accent and 0x00FFFFFF) ||
            rgb == (palette.accentFill and 0x00FFFFFF) ||
            rgb == (palette.accentPressed and 0x00FFFFFF) ||
            rgb == (palette.accentContainer and 0x00FFFFFF) ||
            rgb == (palette.background and 0x00FFFFFF) ||
            rgb == (palette.surface and 0x00FFFFFF) ||
            rgb == (palette.surfaceQuickBar and 0x00FFFFFF) ||
            rgb == (palette.surfaceCard and 0x00FFFFFF) ||
            rgb == (palette.surfaceElevated and 0x00FFFFFF) ||
            rgb == (palette.surfaceInput and 0x00FFFFFF) ||
            rgb == (palette.divider and 0x00FFFFFF)
    }

    private fun hasOpaqueKickAccentFill(drawable: Drawable?, bgTint: ColorStateList?): Boolean {
        if (bgTint != null) {
            val def = bgTint.defaultColor
            val enabled = bgTint.getColorForState(intArrayOf(android.R.attr.state_enabled), def)
            if (isOpaqueKickAccent(def) || isOpaqueKickAccent(enabled)) {
                return true
            }
        }
        return hasOpaqueKickAccentDrawable(drawable)
    }

    private fun isOpaqueKickAccent(argb: Int): Boolean {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < 0xCC) return false
        val rgb = argb and 0x00FFFFFF
        return isKickAccentRgb(rgb) || rgb == 0x3BC710
    }

    private fun hasOpaqueKickAccentDrawable(drawable: Drawable?): Boolean {
        if (drawable == null) return false
        return when (drawable) {
            is ColorDrawable -> isOpaqueKickAccent(drawable.color)
            is GradientDrawable -> {
                val solid = GradientReflection.getSolidColors(drawable)
                if (solid != null) {
                    val def = solid.defaultColor
                    val enabled = solid.getColorForState(intArrayOf(android.R.attr.state_enabled), def)
                    if (isOpaqueKickAccent(def) || isOpaqueKickAccent(enabled)) return true
                }
                val grad = GradientReflection.getGradientColors(drawable)
                if (grad != null && grad.isNotEmpty()) {
                    grad.all { ((it ushr 24) and 0xFF) >= 0xCC } && grad.any { isOpaqueKickAccent(it) }
                } else {
                    false
                }
            }
            is MaterialShapeDrawable -> {
                val fill = drawable.fillColor
                if (fill != null) {
                    val def = fill.defaultColor
                    val enabled = fill.getColorForState(intArrayOf(android.R.attr.state_enabled), def)
                    isOpaqueKickAccent(def) || isOpaqueKickAccent(enabled)
                } else {
                    false
                }
            }
            is LayerDrawable -> {
                for (i in 0 until drawable.numberOfLayers) {
                    if (drawable is RippleDrawable && drawable.getId(i) == android.R.id.mask) continue
                    if (hasOpaqueKickAccentDrawable(drawable.getDrawable(i))) return true
                }
                false
            }
            is DrawableWrapper -> hasOpaqueKickAccentDrawable(drawable.drawable)
            is DrawableWrapperCompat -> hasOpaqueKickAccentDrawable(drawable.drawable)
            is StateListDrawable -> hasOpaqueKickAccentDrawable(drawable.current)
            else -> false
        }
    }

    private fun remapGradientDrawableInPlace(
        d: GradientDrawable,
        palette: AppThemePalette,
        isThinDivider: Boolean
    ) {
        val gradColors = GradientReflection.getGradientColors(d)
        if (gradColors != null && gradColors.isNotEmpty()) {
            var changed = false
            val out = IntArray(gradColors.size) { i ->
                val orig = gradColors[i]
                val alpha = (orig ushr 24) and 0xFF
                val rgb = orig and 0x00FFFFFF
                val mapped = if (gradColors.size >= 2 && rgb == 0x00FF8C && alpha > 0) {
                    val tip = MaterialYouPalette.blendArgb(palette.accent, 0xFFFFFFFF.toInt(), 0.2f)
                    (alpha shl 24) or (tip and 0x00FFFFFF)
                } else {
                    remapColor(orig, palette, isThinDivider)
                }
                if (mapped != orig) changed = true
                mapped
            }
            if (changed) {
                d.colors = out
            }
        }

        val solidColors = GradientReflection.getSolidColors(d)
        if (solidColors != null) {
            val mapped = remapColorStateList(solidColors, palette, isThinDivider)
            if (mapped !== solidColors) {
                d.color = mapped
            }
        }

        GradientReflection.remapStrokeIfNeeded(d, palette)
    }

    private fun getOrCreateSnapshot(view: View): ViewThemeSnapshot {
        val existing = view.getTag(R.id.tag_theme_snapshot) as? ViewThemeSnapshot
        if (existing != null) return existing
        return ViewThemeSnapshot().also { view.setTag(R.id.tag_theme_snapshot, it) }
    }

    private fun captureOrRefreshBaseline(view: View, s: ViewThemeSnapshot) {
        val managesOwnInternalBg = view is CardView || view is MaterialButton || view is Chip

        if (!s.baselineCaptured) {
            s.baselineCaptured = true
            if (!managesOwnInternalBg) {
                val bg = view.background
                s.origBgConstantState = clonePrivateConstantState(bg)
                s.origBgColorFallback = (bg as? ColorDrawable)?.color
                s.lastAppliedBgIdentity = System.identityHashCode(bg)
            }
            s.origBgTint = view.backgroundTintList
            s.lastAppliedBgTint = s.origBgTint
            s.hasOpaqueAccentFill = hasOpaqueKickAccentFill(
                if (managesOwnInternalBg) null else view.background,
                s.origBgTint
            )

            val fg = view.foreground
            s.origFgConstantState = clonePrivateConstantState(fg)
            s.lastAppliedFgIdentity = System.identityHashCode(fg)
            s.origFgTint = view.foregroundTintList

            if (view is CardView) {
                s.origCardBg = view.cardBackgroundColor
                s.lastAppliedCardBg = s.origCardBg
                if (view is MaterialCardView) {
                    s.origCardStroke = view.strokeColorStateList
                    s.origCardRipple = view.rippleColor
                    s.origCardCheckedTint = view.checkedIconTint
                }
            }
            if (view is MaterialButton) {
                s.origBtnStroke = view.strokeColor
                s.origBtnRipple = view.rippleColor
                s.origBtnIconTint = view.iconTint
            }
            if (view is Chip) {
                s.origChipBg = view.chipBackgroundColor
                s.origChipStroke = view.chipStrokeColor
                s.origChipCheckedTint = view.checkedIconTint
                s.origChipIconTint = view.chipIconTint
                s.origChipCloseTint = view.closeIconTint
                s.origChipRipple = view.rippleColor
                val bg = s.origChipBg
                if (bg != null) {
                    val checked = bg.getColorForState(intArrayOf(android.R.attr.state_checked), bg.defaultColor)
                    val selected = bg.getColorForState(intArrayOf(android.R.attr.state_selected), bg.defaultColor)
                    s.chipPairedWithAccentFill = isOpaqueKickAccent(checked) || isOpaqueKickAccent(selected)
                }
            }
            if (view is CompoundButton && view !is Chip) {
                s.origButtonTint = CompoundButtonCompat.getButtonTintList(view)
            }
            if (view is CheckedTextView) {
                s.origCheckMarkTint = view.checkMarkTintList
            }
            if (view is ProgressBar) {
                s.origIndeterminateTint = view.indeterminateTintList
                s.origProgressTint = view.progressTintList
                s.origProgressBgTint = view.progressBackgroundTintList
                s.origProgressDrawableState = clonePrivateConstantState(view.progressDrawable)
                s.lastAppliedProgressDrawableIdentity = System.identityHashCode(view.progressDrawable)
                if (view is SeekBar) {
                    s.origThumbTint = view.thumbTintList
                    s.origThumbState = clonePrivateConstantState(view.thumb)
                    s.lastAppliedThumbIdentity = System.identityHashCode(view.thumb)
                }
            }
            if (view is TabLayout) {
                s.origTabTextColors = view.tabTextColors
                s.origTabRipple = view.tabRippleColor
            }
            if (view is BottomNavigationView || view is NavigationBarView) {
                val nav = view as NavigationBarView
                s.origNavIconTint = nav.itemIconTintList
                s.origNavTextColor = nav.itemTextColor
                s.origNavActiveIndicator = nav.itemActiveIndicatorColor
            }
            if (view is TextInputLayout) {
                s.origTilBoxStrokeColor = view.boxStrokeColor
                s.origTilBoxBgColor = view.boxBackgroundColor
                s.origTilHintColor = view.hintTextColor
                s.origTilCursorColor = view.cursorColor
            }
            if (view is ShapeableImageView) {
                s.origShapeStroke = view.strokeColor
            }
            if (view is ImageView) {
                s.origImageTint = ImageViewCompat.getImageTintList(view)
                s.lastAppliedImageTint = s.origImageTint
            }
            if (view is TextView) {
                s.origTextColors = view.textColors
                s.lastAppliedTextColors = s.origTextColors
                s.origLinkColors = view.linkTextColors
                s.origCompoundTint = TextViewCompat.getCompoundDrawableTintList(view)
                if (view is EditText) {
                    s.origHighlightColor = view.highlightColor
                }
            }
            return
        }

        // Baseline already captured: check if external code dynamically replaced key properties
        val prevPalette = s.lastPalette
        if (!managesOwnInternalBg) {
            val currentBg = view.background
            val currentBgId = System.identityHashCode(currentBg)
            if (currentBgId != s.lastAppliedBgIdentity) {
                val colorFallback = (currentBg as? ColorDrawable)?.color
                if (colorFallback == null || !isColorFromPalette(colorFallback, prevPalette)) {
                    s.origBgConstantState = clonePrivateConstantState(currentBg)
                    s.origBgColorFallback = colorFallback
                    s.bgResId = 0
                }
                s.lastAppliedBgIdentity = currentBgId
            }
        }

        val currentBgTint = view.backgroundTintList
        if (currentBgTint !== s.lastAppliedBgTint) {
            if (currentBgTint == null || !isColorFromPalette(currentBgTint.defaultColor, prevPalette)) {
                s.origBgTint = currentBgTint
            }
            s.lastAppliedBgTint = currentBgTint
        }

        s.hasOpaqueAccentFill = hasOpaqueKickAccentFill(
            if (managesOwnInternalBg) null else view.background,
            s.origBgTint
        )

        if (view is CardView) {
            val currentCardBg = view.cardBackgroundColor
            if (currentCardBg !== s.lastAppliedCardBg) {
                if (!isColorFromPalette(currentCardBg.defaultColor, prevPalette)) {
                    s.origCardBg = currentCardBg
                }
                s.lastAppliedCardBg = currentCardBg
            }
        }

        if (view is ProgressBar) {
            val pd = view.progressDrawable
            val pdId = System.identityHashCode(pd)
            if (pdId != s.lastAppliedProgressDrawableIdentity) {
                s.origProgressDrawableState = clonePrivateConstantState(pd)
                s.lastAppliedProgressDrawableIdentity = pdId
            }
        }

        if (view is ImageView) {
            val currentImgTint = ImageViewCompat.getImageTintList(view)
            if (currentImgTint !== s.lastAppliedImageTint) {
                if (currentImgTint == null || !isColorFromPalette(currentImgTint.defaultColor, prevPalette)) {
                    s.origImageTint = currentImgTint
                }
                s.lastAppliedImageTint = currentImgTint
            }
        }

        if (view is TextView) {
            val currentTextColors = view.textColors
            if (currentTextColors !== s.lastAppliedTextColors && currentTextColors != null) {
                val def = currentTextColors.defaultColor
                val wasPrevOnAccent = prevPalette != null && prevPalette.isMaterialYou && s.hasOpaqueAccentFill && def == prevPalette.onAccent
                if (!wasPrevOnAccent && !isColorFromPalette(def, prevPalette)) {
                    s.origTextColors = currentTextColors
                }
                s.lastAppliedTextColors = currentTextColors
            }
        }
    }

    private class ViewThemeSnapshot {
        var baselineCaptured: Boolean = false
        var wasThemed: Boolean = false
        var lastPalette: AppThemePalette? = null

        var bgResId: Int = 0
        var srcResId: Int = 0
        var drawableStartResId: Int = 0

        var origBgConstantState: Drawable.ConstantState? = null
        var origBgColorFallback: Int? = null
        var lastAppliedBgIdentity: Int = 0
        var origBgTint: ColorStateList? = null
        var lastAppliedBgTint: ColorStateList? = null
        var hasOpaqueAccentFill: Boolean = false

        var origFgConstantState: Drawable.ConstantState? = null
        var lastAppliedFgIdentity: Int = 0
        var origFgTint: ColorStateList? = null

        var origCardBg: ColorStateList? = null
        var lastAppliedCardBg: ColorStateList? = null
        var origCardStroke: ColorStateList? = null
        var origCardRipple: ColorStateList? = null
        var origCardCheckedTint: ColorStateList? = null

        var origBtnStroke: ColorStateList? = null
        var origBtnRipple: ColorStateList? = null
        var origBtnIconTint: ColorStateList? = null

        var origChipBg: ColorStateList? = null
        var origChipStroke: ColorStateList? = null
        var origChipCheckedTint: ColorStateList? = null
        var origChipIconTint: ColorStateList? = null
        var origChipCloseTint: ColorStateList? = null
        var origChipRipple: ColorStateList? = null
        var chipPairedWithAccentFill: Boolean = false

        var origButtonTint: ColorStateList? = null
        var origCheckMarkTint: ColorStateList? = null

        var origIndeterminateTint: ColorStateList? = null
        var origProgressTint: ColorStateList? = null
        var origProgressBgTint: ColorStateList? = null
        var origProgressDrawableState: Drawable.ConstantState? = null
        var lastAppliedProgressDrawableIdentity: Int = 0
        var origThumbTint: ColorStateList? = null
        var origThumbState: Drawable.ConstantState? = null
        var lastAppliedThumbIdentity: Int = 0

        var origTabTextColors: ColorStateList? = null
        var origTabRipple: ColorStateList? = null

        var origNavIconTint: ColorStateList? = null
        var origNavTextColor: ColorStateList? = null
        var origNavActiveIndicator: ColorStateList? = null

        var origTilBoxStrokeColor: Int = 0
        var origTilBoxBgColor: Int = 0
        var origTilHintColor: ColorStateList? = null
        var origTilCursorColor: ColorStateList? = null

        var origShapeStroke: ColorStateList? = null

        var origImageTint: ColorStateList? = null
        var lastAppliedImageTint: ColorStateList? = null

        var origTextColors: ColorStateList? = null
        var lastAppliedTextColors: ColorStateList? = null
        var origLinkColors: ColorStateList? = null
        var origCompoundTint: ColorStateList? = null
        var origHighlightColor: Int = 0
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private object Api29Helper {
        fun remapStateListDrawable(d: StateListDrawable, palette: AppThemePalette, isThinDivider: Boolean) {
            for (i in 0 until d.stateCount) {
                d.getStateDrawable(i)?.let { child ->
                    remapDrawable(child, palette, isThinDivider)
                }
            }
        }

        fun tintEditTextCursor(editText: EditText, color: Int) {
            val cursor = editText.textCursorDrawable?.mutate() ?: return
            val wrapped = DrawableCompat.wrap(cursor)
            DrawableCompat.setTint(wrapped, color)
            editText.textCursorDrawable = wrapped
        }

        fun createView(
            base: LayoutInflater,
            context: Context,
            name: String,
            prefix: String?,
            attrs: AttributeSet
        ): View? = base.createView(context, name, prefix, attrs)
    }

    private object GradientReflection {
        @Volatile
        private var initialized = false
        private var solidColorsField: Field? = null
        private var gradientColorsField: Field? = null
        private var strokeWidthField: Field? = null
        private var strokeColorsField: Field? = null
        private var strokeDashWidthField: Field? = null
        private var strokeDashGapField: Field? = null

        private fun ensureInit(stateClass: Class<*>) {
            if (initialized) return
            synchronized(this) {
                if (initialized) return
                solidColorsField = runCatching {
                    stateClass.getDeclaredField("mSolidColors").apply { isAccessible = true }
                }.getOrNull()
                gradientColorsField = runCatching {
                    stateClass.getDeclaredField("mGradientColors").apply { isAccessible = true }
                }.getOrNull()
                strokeWidthField = runCatching {
                    stateClass.getDeclaredField("mStrokeWidth").apply { isAccessible = true }
                }.getOrNull()
                strokeColorsField = runCatching {
                    stateClass.getDeclaredField("mStrokeColors").apply { isAccessible = true }
                }.getOrNull()
                strokeDashWidthField = runCatching {
                    stateClass.getDeclaredField("mStrokeDashWidth").apply { isAccessible = true }
                }.getOrNull()
                strokeDashGapField = runCatching {
                    stateClass.getDeclaredField("mStrokeDashGap").apply { isAccessible = true }
                }.getOrNull()
                initialized = true
            }
        }

        fun getSolidColors(d: GradientDrawable): ColorStateList? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                return d.color
            }
            val cs = d.constantState ?: return null
            ensureInit(cs.javaClass)
            return runCatching { solidColorsField?.get(cs) as? ColorStateList }.getOrNull()
        }

        fun getGradientColors(d: GradientDrawable): IntArray? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                return d.colors
            }
            val cs = d.constantState ?: return null
            ensureInit(cs.javaClass)
            return runCatching { gradientColorsField?.get(cs) as? IntArray }.getOrNull()
        }

        fun remapStrokeIfNeeded(d: GradientDrawable, palette: AppThemePalette) {
            val cs = d.constantState ?: return
            ensureInit(cs.javaClass)
            runCatching {
                val width = strokeWidthField?.getInt(cs) ?: -1
                val strokeColors = strokeColorsField?.get(cs) as? ColorStateList
                if (width > 0 && strokeColors != null) {
                    val mapped = remapColorStateList(strokeColors, palette)
                    if (mapped !== strokeColors) {
                        val dashWidth = strokeDashWidthField?.getFloat(cs) ?: 0f
                        val dashGap = strokeDashGapField?.getFloat(cs) ?: 0f
                        d.setStroke(width, mapped, dashWidth, dashGap)
                    }
                }
            }
        }
    }

    private object RippleReflection {
        @Volatile
        private var initialized = false
        private var colorField: Field? = null

        fun getRippleColor(d: RippleDrawable): ColorStateList? {
            val cs = d.constantState ?: return null
            if (!initialized) {
                synchronized(this) {
                    if (!initialized) {
                        colorField = runCatching {
                            cs.javaClass.getDeclaredField("mColor").apply { isAccessible = true }
                        }.getOrNull()
                        initialized = true
                    }
                }
            }
            return runCatching { colorField?.get(cs) as? ColorStateList }.getOrNull()
        }
    }

    private object DialogShowReflection {
        @Volatile
        private var initialized = false
        private var showMessageField: Field? = null

        fun cloneShowMessage(dialog: Dialog): Message? {
            if (!initialized) {
                synchronized(this) {
                    if (!initialized) {
                        showMessageField = runCatching {
                            Dialog::class.java.getDeclaredField("mShowMessage").apply { isAccessible = true }
                        }.getOrNull()
                        initialized = true
                    }
                }
            }
            return runCatching {
                val orig = showMessageField?.get(dialog) as? Message
                if (orig != null) Message.obtain(orig) else null
            }.getOrNull()
        }
    }
}

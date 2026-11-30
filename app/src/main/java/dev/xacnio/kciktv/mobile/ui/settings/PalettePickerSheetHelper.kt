/**
 * File: PalettePickerSheetHelper.kt
 *
 * Description: Bottom sheet dialog for selecting Material You wallpaper colors, preset palettes, or a custom hex seed.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.font.FontManager
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.MaterialYouPalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import java.util.Locale
import kotlin.math.roundToInt

object PalettePickerSheetHelper {

    private const val OPTION_WALLPAPER = "__wallpaper__"
    private const val OPTION_CUSTOM = "__custom__"

    fun formatCurrentPaletteLabel(context: Context, prefs: AppPreferences): String {
        val seed = prefs.systemPaletteSeed
        if (seed.isEmpty() && ThemeEngine.isWallpaperColorsSupported()) {
            return context.getString(R.string.palette_wallpaper_colors)
        }
        val effective = seed.ifEmpty { MaterialYouPalette.DEFAULT_FALLBACK_SEED_HEX }
        val preset = MaterialYouPalette.findPresetBySeed(effective)
        return when (preset?.id) {
            "blue" -> context.getString(R.string.palette_preset_blue)
            "teal" -> context.getString(R.string.palette_preset_teal)
            "amber" -> context.getString(R.string.palette_preset_amber)
            "rose" -> context.getString(R.string.palette_preset_rose)
            "lilac" -> context.getString(R.string.palette_preset_lilac)
            else -> effective.uppercase(Locale.ROOT)
        }
    }

    @SuppressLint("SetTextI18n")
    fun show(activity: MobilePlayerActivity, prefs: AppPreferences, onSaved: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).roundToInt()

        val activePalette = ThemeEngine.resolve(activity, prefs)
        val wallpaperSupported = ThemeEngine.isWallpaperColorsSupported()
        val savedSeed = prefs.systemPaletteSeed

        var selectedOption: String = when {
            savedSeed.isEmpty() && wallpaperSupported -> OPTION_WALLPAPER
            else -> {
                val effective = savedSeed.ifEmpty { MaterialYouPalette.DEFAULT_FALLBACK_SEED_HEX }
                val preset = MaterialYouPalette.findPresetBySeed(effective)
                preset?.seedHex ?: OPTION_CUSTOM
            }
        }

        val initialCustomHex = if (selectedOption == OPTION_CUSTOM) savedSeed else ""
        val initialCustomColor = MaterialYouPalette.parseSeedHex(initialCustomHex)
            ?: activePalette.accent

        val dialog = BottomSheetDialog(activity, R.style.BottomSheetDialogTheme)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            background = ThemeEngine.makeTopRoundedSheetBg(activePalette.surface, 24f, density)
            setPadding(0, 0, 0, dp(20))
        }

        // Handle bar
        val handle = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
            background = ThemeEngine.makeRoundedBg(activePalette.divider, 2f, density)
        }
        root.addView(handle)

        // Title
        val titleView = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(dp(20), 0, dp(20), dp(12))
            text = activity.getString(R.string.setting_color_palette)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(activePalette.textPrimary)
        }
        root.addView(titleView)

        val scrollView = NestedScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            isFillViewport = true
        }
        val scrollContent = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scrollView.addView(scrollContent)
        root.addView(scrollView)

        // Compact live preview card
        val previewCard = LinearLayout(activity).apply {
            tag = "theme_ignore"
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(20)
                marginEnd = dp(20)
                bottomMargin = dp(12)
            }
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        val previewLabel = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            text = activity.getString(R.string.palette_preview_label)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
        }
        previewCard.addView(previewLabel)

        val previewChipsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val bgChip = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginEnd = dp(8)
            }
        }
        val surfaceChip = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginEnd = dp(8)
            }
        }
        val accentPill = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.3f).apply {
                marginEnd = dp(8)
            }
            gravity = Gravity.CENTER
            text = "Aa"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        }
        val switchPreviewThumbDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
        }
        val switchPreviewThumb = View(activity).apply {
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20)).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            background = switchPreviewThumbDrawable
        }
        val switchPreviewTrack = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(28))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(switchPreviewThumb)
        }

        previewChipsRow.addView(bgChip)
        previewChipsRow.addView(surfaceChip)
        previewChipsRow.addView(accentPill)
        previewChipsRow.addView(switchPreviewTrack)
        previewCard.addView(previewChipsRow)
        scrollContent.addView(previewCard)

        fun updatePreview(previewPalette: AppThemePalette) {
            previewCard.background = ThemeEngine.makeRoundedBg(
                fillColor = previewPalette.surfaceCard,
                cornerRadiusDp = 16f,
                density = density,
                strokeColor = previewPalette.divider,
                strokeWidthDp = 1f
            )
            previewLabel.setTextColor(previewPalette.textSecondary)
            bgChip.background = ThemeEngine.makeRoundedBg(
                fillColor = previewPalette.background,
                cornerRadiusDp = 10f,
                density = density,
                strokeColor = previewPalette.divider,
                strokeWidthDp = 1f
            )
            surfaceChip.background = ThemeEngine.makeRoundedBg(
                fillColor = previewPalette.surfaceElevated,
                cornerRadiusDp = 10f,
                density = density,
                strokeColor = previewPalette.divider,
                strokeWidthDp = 1f
            )
            accentPill.background = ThemeEngine.makeRoundedBg(
                fillColor = previewPalette.accent,
                cornerRadiusDp = 18f,
                density = density
            )
            accentPill.setTextColor(previewPalette.onAccent)
            switchPreviewTrack.background = ThemeEngine.makeRoundedBg(
                fillColor = previewPalette.accentContainer,
                cornerRadiusDp = 14f,
                density = density,
                strokeColor = previewPalette.accent,
                strokeWidthDp = 1f
            )
            switchPreviewThumbDrawable.setColor(previewPalette.accent)
        }

        val radioTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(activePalette.accent, activePalette.textMuted)
        )
        val optionRadios = mutableMapOf<String, RadioButton>()

        val customRowSwatchDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(initialCustomColor)
            setStroke(dp(1), activePalette.divider)
        }
        val customInputSwatchDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(initialCustomColor)
            setStroke(dp(1), activePalette.divider)
        }

        val customInputContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(20)
                marginEnd = dp(20)
                topMargin = dp(4)
                bottomMargin = dp(8)
            }
            visibility = if (selectedOption == OPTION_CUSTOM) View.VISIBLE else View.GONE
        }

        val hexEditText = EditText(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            hint = activity.getString(R.string.palette_custom_hex_hint)
            setTextColor(activePalette.textPrimary)
            setHintTextColor(activePalette.textMuted)
            textSize = 15f
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = ThemeEngine.makeRoundedBg(
                fillColor = activePalette.surfaceInput,
                cornerRadiusDp = 12f,
                density = density,
                strokeColor = activePalette.divider,
                strokeWidthDp = 1f
            )
            if (initialCustomHex.isNotEmpty()) {
                setText(initialCustomHex)
                setSelection(initialCustomHex.length)
            }
        }
        val customInputSwatch = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                marginStart = dp(12)
            }
            background = customInputSwatchDrawable
        }
        customInputContainer.addView(hexEditText)
        customInputContainer.addView(customInputSwatch)

        fun resolveSelectionPreview(): AppThemePalette {
            return when (selectedOption) {
                OPTION_WALLPAPER -> resolveWallpaperPreviewPalette(activity)
                OPTION_CUSTOM -> {
                    val raw = hexEditText.text?.toString()
                    if (MaterialYouPalette.parseSeedHex(raw) != null) {
                        MaterialYouPalette.fromSeed(MaterialYouPalette.normalizeSeedHex(raw))
                    } else {
                        activePalette
                    }
                }
                else -> MaterialYouPalette.fromSeed(selectedOption)
            }
        }

        fun selectOption(optionKey: String) {
            selectedOption = optionKey
            optionRadios.forEach { (key, radio) ->
                radio.isChecked = key == optionKey
            }
            val isCustom = optionKey == OPTION_CUSTOM
            customInputContainer.visibility = if (isCustom) View.VISIBLE else View.GONE
            if (!isCustom) {
                hexEditText.error = null
            }
            updatePreview(resolveSelectionPreview())
        }

        fun addOptionRow(optionKey: String, label: String, swatchDrawable: GradientDrawable) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setPadding(dp(20), dp(8), dp(20), dp(8))
                setBackgroundResource(R.drawable.bg_item_ripple)
                isClickable = true
                isFocusable = true
            }

            val radio = RadioButton(activity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                isClickable = false
                isFocusable = false
                buttonTintList = radioTint
                isChecked = optionKey == selectedOption
            }
            optionRadios[optionKey] = radio

            val labelView = TextView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginStart = dp(8)
                    marginEnd = dp(12)
                }
                text = label
                textSize = 15f
                setTextColor(activePalette.textPrimary)
            }

            val swatch = View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
                background = swatchDrawable
            }

            row.addView(radio)
            row.addView(labelView)
            row.addView(swatch)
            row.setOnClickListener { selectOption(optionKey) }
            scrollContent.addView(row)
        }

        fun makeSwatchDrawable(colorInt: Int): GradientDrawable {
            return GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colorInt)
                setStroke(dp(1), activePalette.divider)
            }
        }

        if (wallpaperSupported) {
            addOptionRow(
                optionKey = OPTION_WALLPAPER,
                label = activity.getString(R.string.palette_wallpaper_colors),
                swatchDrawable = makeSwatchDrawable(ThemeEngine.wallpaperSwatchColor(activity))
            )
        }

        MaterialYouPalette.PRESETS.forEach { preset ->
            val labelRes = when (preset.id) {
                "blue" -> R.string.palette_preset_blue
                "teal" -> R.string.palette_preset_teal
                "amber" -> R.string.palette_preset_amber
                "rose" -> R.string.palette_preset_rose
                "lilac" -> R.string.palette_preset_lilac
                else -> R.string.palette_custom_color
            }
            addOptionRow(
                optionKey = preset.seedHex,
                label = activity.getString(labelRes),
                swatchDrawable = makeSwatchDrawable(preset.colorInt)
            )
        }

        addOptionRow(
            optionKey = OPTION_CUSTOM,
            label = activity.getString(R.string.palette_custom_color),
            swatchDrawable = customRowSwatchDrawable
        )
        scrollContent.addView(customInputContainer)

        hexEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                hexEditText.error = null
                val raw = s?.toString()
                val parsed = MaterialYouPalette.parseSeedHex(raw)
                if (parsed != null) {
                    customRowSwatchDrawable.setColor(parsed)
                    customInputSwatchDrawable.setColor(parsed)
                    if (selectedOption == OPTION_CUSTOM) {
                        val normalized = MaterialYouPalette.normalizeSeedHex(raw)
                        updatePreview(MaterialYouPalette.fromSeed(normalized))
                    }
                }
            }
        })

        // Bottom actions
        val actionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(dp(20), dp(14), dp(20), 0)
        }

        val cancelButton = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            minimumHeight = dp(44)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            text = activity.getString(R.string.cancel)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(activePalette.textSecondary)
            setBackgroundResource(R.drawable.bg_item_ripple)
            isClickable = true
            isFocusable = true
            setOnClickListener { dialog.dismiss() }
        }

        val saveButton = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(8)
            }
            minimumHeight = dp(44)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(10), dp(20), dp(10))
            text = activity.getString(R.string.save)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(activePalette.onAccent)
            background = ThemeEngine.makeRoundedBg(activePalette.accent, 12f, density)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val chosenSeed = when (selectedOption) {
                    OPTION_WALLPAPER -> ""
                    OPTION_CUSTOM -> {
                        val raw = hexEditText.text?.toString()
                        if (MaterialYouPalette.parseSeedHex(raw) == null) {
                            hexEditText.error = activity.getString(R.string.palette_custom_hex_error)
                            hexEditText.requestFocus()
                            return@setOnClickListener
                        }
                        MaterialYouPalette.normalizeSeedHex(raw)
                    }
                    else -> selectedOption
                }
                prefs.systemPaletteSeed = chosenSeed
                dialog.dismiss()
                onSaved()
            }
        }

        actionsRow.addView(cancelButton)
        actionsRow.addView(saveButton)
        scrollContent.addView(actionsRow)

        updatePreview(resolveSelectionPreview())

        activity.currentAppTypeface?.let { FontManager.applyToView(root, it) }
            ?: FontManager.applyCurrentFont(activity, root, prefs.appFont)

        dialog.setContentView(root)
        val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.let {
            val behavior = BottomSheetBehavior.from(it)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
            it.background = ThemeEngine.makeTopRoundedSheetBg(activePalette.surface, 24f, density)
        }
        ThemeEngine.styleBottomSheet(dialog, activePalette)
        activity.trackBottomSheet(dialog)
        dialog.show()
    }

    @SuppressLint("InlinedApi")
    private fun resolveWallpaperPreviewPalette(context: Context): AppThemePalette {
        if (!ThemeEngine.isWallpaperColorsSupported()) {
            return MaterialYouPalette.fromSeed(MaterialYouPalette.DEFAULT_FALLBACK_SEED_HEX)
        }
        return MaterialYouPalette.fromWallpaperTones(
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
    }
}

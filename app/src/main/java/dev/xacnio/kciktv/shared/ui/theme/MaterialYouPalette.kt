/**
 * File: MaterialYouPalette.kt
 *
 * Description: Pure Kotlin Material You HCT tonal palette generator and theme palette model.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.theme

import android.annotation.SuppressLint
import com.google.android.material.color.utilities.CorePalette
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

data class PalettePreset(
    val id: String,
    val seedHex: String,
    val colorInt: Int
)

data class AppThemePalette(
    val isMaterialYou: Boolean,
    val seedHex: String,
    val accent: Int,
    val accentFill: Int,
    val accentPressed: Int,
    val accentContainer: Int,
    val onAccent: Int,
    val onAccentFill: Int,
    val background: Int,
    val surface: Int,
    val surfaceQuickBar: Int,
    val surfaceCard: Int,
    val surfaceElevated: Int,
    val surfaceInput: Int,
    val divider: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int
)

object MaterialYouPalette {
    const val DEFAULT_KICK_ACCENT: Int = 0xFF53FC18.toInt()
    const val DEFAULT_FALLBACK_SEED_HEX: String = "#3861A7"
    const val DEFAULT_FALLBACK_SEED_COLOR: Int = 0xFF3861A7.toInt()

    private val HEX_SEED_REGEX = Regex("^#[0-9a-fA-F]{6}$")

    val PRESETS: List<PalettePreset> = listOf(
        PalettePreset("blue", "#3861A7", 0xFF3861A7.toInt()),
        PalettePreset("teal", "#00796B", 0xFF00796B.toInt()),
        PalettePreset("amber", "#AA5727", 0xFFAA5727.toInt()),
        PalettePreset("rose", "#B14860", 0xFFB14860.toInt()),
        PalettePreset("lilac", "#76549A", 0xFF76549A.toInt())
    )

    val DEFAULT_KICK = AppThemePalette(
        isMaterialYou = false,
        seedHex = "",
        accent = DEFAULT_KICK_ACCENT,
        accentFill = DEFAULT_KICK_ACCENT,
        accentPressed = 0xFF3BC710.toInt(),
        accentContainer = 0x3353FC18,
        onAccent = 0xFF000000.toInt(),
        onAccentFill = 0xFF000000.toInt(),
        background = 0xFF0F0F0F.toInt(),
        surface = 0xFF1A1A1A.toInt(),
        surfaceQuickBar = 0xFF151515.toInt(),
        surfaceCard = 0xFF1C1C1E.toInt(),
        surfaceElevated = 0xFF222222.toInt(),
        surfaceInput = 0xFF2A2A2A.toInt(),
        divider = 0xFF2C2C2E.toInt(),
        textPrimary = 0xFFFFFFFF.toInt(),
        textSecondary = 0xFFAAAAAA.toInt(),
        textMuted = 0xFF808080.toInt()
    )

    fun parseSeedHex(raw: String?): Int? {
        val trimmed = raw?.trim() ?: return null
        if (!HEX_SEED_REGEX.matches(trimmed)) return null
        return 0xFF000000.toInt() or trimmed.substring(1).toInt(16)
    }

    fun normalizeSeedHex(raw: String?): String {
        if (parseSeedHex(raw) == null) return ""
        return raw!!.trim().uppercase(Locale.ROOT)
    }

    fun findPresetBySeed(seedHex: String): PalettePreset? {
        val normalized = normalizeSeedHex(seedHex)
        if (normalized.isEmpty()) return null
        return PRESETS.firstOrNull { it.seedHex == normalized }
    }

    fun contrastTextColor(backgroundArgb: Int): Int {
        val r = linearizeChannel((backgroundArgb ushr 16) and 0xFF)
        val g = linearizeChannel((backgroundArgb ushr 8) and 0xFF)
        val b = linearizeChannel(backgroundArgb and 0xFF)
        val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return if (luminance > 0.179) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }

    fun blendArgb(fromArgb: Int, toArgb: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val a1 = (fromArgb ushr 24) and 0xFF
        val r1 = (fromArgb ushr 16) and 0xFF
        val g1 = (fromArgb ushr 8) and 0xFF
        val b1 = fromArgb and 0xFF

        val a2 = (toArgb ushr 24) and 0xFF
        val r2 = (toArgb ushr 16) and 0xFF
        val g2 = (toArgb ushr 8) and 0xFF
        val b2 = toArgb and 0xFF

        val a = (a1 + (a2 - a1) * t).roundToInt().coerceIn(0, 255)
        val r = (r1 + (r2 - r1) * t).roundToInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * t).roundToInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * t).roundToInt().coerceIn(0, 255)

        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun withAlpha(argb: Int, alphaFraction: Float): Int {
        val alpha = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt()
        return (argb and 0x00FFFFFF) or (alpha shl 24)
    }

    @SuppressLint("RestrictedApi")
    fun fromSeed(seedHex: String): AppThemePalette {
        val normalizedSeed = normalizeSeedHex(seedHex).ifEmpty { DEFAULT_FALLBACK_SEED_HEX }
        val seedArgb = parseSeedHex(normalizedSeed) ?: DEFAULT_FALLBACK_SEED_COLOR
        val p = CorePalette.of(seedArgb)

        val accent = p.a1.tone(80)
        val accentFill = p.a1.tone(40)

        return AppThemePalette(
            isMaterialYou = true,
            seedHex = normalizedSeed,
            accent = accent,
            accentFill = accentFill,
            accentPressed = p.a1.tone(30),
            accentContainer = p.a1.tone(20),
            onAccent = contrastTextColor(accent),
            onAccentFill = contrastTextColor(accentFill),
            background = p.n1.tone(10),
            surface = p.n2.tone(12),
            surfaceQuickBar = p.n2.tone(10),
            surfaceCard = p.n2.tone(16),
            surfaceElevated = p.n2.tone(20),
            surfaceInput = p.n2.tone(24),
            divider = p.n2.tone(30),
            textPrimary = p.n1.tone(95),
            textSecondary = p.n2.tone(80),
            textMuted = p.n2.tone(70)
        )
    }

    fun fromWallpaperTones(
        accent200: Int,
        accent600: Int,
        accent700: Int,
        accent800: Int,
        neutral1_900: Int,
        neutral2_900: Int,
        neutral2_800: Int,
        neutral2_700: Int,
        neutral1_50: Int,
        neutral2_200: Int,
        neutral2_300: Int
    ): AppThemePalette {
        return AppThemePalette(
            isMaterialYou = true,
            seedHex = "",
            accent = accent200,
            accentFill = accent600,
            accentPressed = accent700,
            accentContainer = accent800,
            onAccent = contrastTextColor(accent200),
            onAccentFill = contrastTextColor(accent600),
            background = neutral1_900,
            surface = blendArgb(neutral2_900, neutral2_800, 0.25f),
            surfaceQuickBar = neutral2_900,
            surfaceCard = blendArgb(neutral2_900, neutral2_800, 0.65f),
            surfaceElevated = neutral2_800,
            surfaceInput = blendArgb(neutral2_800, neutral2_700, 0.45f),
            divider = neutral2_700,
            textPrimary = neutral1_50,
            textSecondary = neutral2_200,
            textMuted = neutral2_300
        )
    }

    fun isKickAccentRgb(argbOrRgb: Int): Boolean = when (argbOrRgb and 0x00FFFFFF) {
        0x53FC18,
        0x00E701,
        0x00FF00,
        0x7BFF4D,
        0x6BFA33,
        0x00FF8C,
        0x4CAF50 -> true
        else -> false
    }

    fun isKickDarkGreenContainerRgb(argbOrRgb: Int): Boolean = when (argbOrRgb and 0x00FFFFFF) {
        0x1A3D0A,
        0x1E2A1E,
        0x2E7D32 -> true
        else -> false
    }

    fun resolveChatterColor(
        rawHex: String?,
        palette: AppThemePalette,
        nullFallbackColor: Int = palette.accent
    ): Int {
        val parsed = parseColorHexOrNull(rawHex)
        if (parsed == null) {
            return if (palette.isMaterialYou && isKickAccentRgb(nullFallbackColor)) {
                palette.accent
            } else {
                nullFallbackColor
            }
        }
        return if (palette.isMaterialYou && (parsed and 0x00FFFFFF) == 0x53FC18) {
            palette.accent
        } else {
            parsed
        }
    }

    fun remapColor(argb: Int, palette: AppThemePalette, isThinDivider: Boolean = false): Int {
        if (!palette.isMaterialYou) return argb
        val alpha = (argb ushr 24) and 0xFF
        val rgb = argb and 0x00FFFFFF
        if (alpha == 0) {
            return when {
                rgb == 0x3BC710 -> palette.accentPressed and 0x00FFFFFF
                isKickAccentRgb(rgb) -> palette.accent and 0x00FFFFFF
                else -> argb
            }
        }
        if (rgb == 0x000000) return argb
        return when {
            rgb == 0x3BC710 -> (alpha shl 24) or (palette.accentPressed and 0x00FFFFFF)
            isKickAccentRgb(rgb) -> (alpha shl 24) or (palette.accent and 0x00FFFFFF)
            isKickDarkGreenContainerRgb(rgb) -> (alpha shl 24) or (palette.accentContainer and 0x00FFFFFF)
            else -> mapDarkSurfaceColor(argb, palette, isThinDivider)
        }
    }

    fun toCssHex(argb: Int): String = String.format(Locale.US, "#%06X", argb and 0xFFFFFF)

    internal fun parseColorHexOrNull(rawHex: String?): Int? {
        val trimmed = rawHex?.trim() ?: return null
        if (!trimmed.startsWith('#')) return null
        val hex = trimmed.substring(1)
        if (hex.length != 6 && hex.length != 8) return null
        var value = 0L
        for (i in hex.indices) {
            val digit = when (val c = hex[i]) {
                in '0'..'9' -> c - '0'
                in 'a'..'f' -> c - 'a' + 10
                in 'A'..'F' -> c - 'A' + 10
                else -> return null
            }
            value = (value shl 4) or digit.toLong()
        }
        return if (hex.length == 6) {
            0xFF000000.toInt() or value.toInt()
        } else {
            value.toInt()
        }
    }

    private fun mapDarkSurfaceColor(argb: Int, palette: AppThemePalette, isThinDivider: Boolean): Int {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha == 0) return argb
        val rgb = argb and 0x00FFFFFF
        if (rgb == 0x000000) return argb

        val r = (rgb ushr 16) and 0xFF
        val g = (rgb ushr 8) and 0xFF
        val b = rgb and 0xFF
        val maxC = maxOf(r, maxOf(g, b))
        val minC = minOf(r, minOf(g, b))

        val isSpecialSurface = rgb == 0x141A26 || rgb == 0x1F2125 || rgb == 0x191B1F
        val isNeutralDark = maxC in 0x08..0x44 && ((maxC - minC) <= 12 || isSpecialSurface)
        if (!isNeutralDark) return argb

        val targetOpaque = when {
            isThinDivider && maxC >= 0x20 -> palette.divider
            rgb == 0x141A26 || rgb == 0x191B1F -> palette.surfaceCard
            rgb == 0x1F2125 -> palette.surfaceElevated
            maxC <= 0x11 -> palette.background
            maxC <= 0x16 -> palette.surfaceQuickBar
            maxC <= 0x1E -> palette.surfaceCard
            maxC <= 0x27 -> palette.surfaceElevated
            maxC <= 0x30 -> palette.surfaceInput
            else -> palette.divider
        }
        return (alpha shl 24) or (targetOpaque and 0x00FFFFFF)
    }

    private fun linearizeChannel(channelByte: Int): Double {
        val srgb = channelByte / 255.0
        return if (srgb <= 0.04045) {
            srgb / 12.92
        } else {
            ((srgb + 0.055) / 1.055).pow(2.4)
        }
    }
}

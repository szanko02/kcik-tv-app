package dev.xacnio.kciktv.shared.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialYouPaletteTest {

    @Test
    fun parseSeedHex_handlesValidAndInvalidInputs() {
        assertEquals(0xFF3861A7.toInt(), MaterialYouPalette.parseSeedHex("#3861A7"))
        assertEquals(0xFF3861A7.toInt(), MaterialYouPalette.parseSeedHex("#3861a7"))
        assertEquals(0xFF00796B.toInt(), MaterialYouPalette.parseSeedHex("  #00796b  "))
        assertEquals(0xFF000000.toInt(), MaterialYouPalette.parseSeedHex("#000000"))
        assertEquals(0xFFFFFFFF.toInt(), MaterialYouPalette.parseSeedHex("#FfFfFf"))

        assertNull(MaterialYouPalette.parseSeedHex(null))
        assertNull(MaterialYouPalette.parseSeedHex(""))
        assertNull(MaterialYouPalette.parseSeedHex("   "))
        assertNull(MaterialYouPalette.parseSeedHex("3861A7"))
        assertNull(MaterialYouPalette.parseSeedHex("#3861A"))
        assertNull(MaterialYouPalette.parseSeedHex("#3861A7FF"))
        assertNull(MaterialYouPalette.parseSeedHex("#GGGGGG"))
    }

    @Test
    fun normalizeSeedHex_normalizesValidAndClearsInvalid() {
        assertEquals("#3861A7", MaterialYouPalette.normalizeSeedHex("#3861a7"))
        assertEquals("#AA5727", MaterialYouPalette.normalizeSeedHex("  #aa5727 "))
        assertEquals("", MaterialYouPalette.normalizeSeedHex(null))
        assertEquals("", MaterialYouPalette.normalizeSeedHex(""))
        assertEquals("", MaterialYouPalette.normalizeSeedHex("not-a-hex"))
        assertEquals("", MaterialYouPalette.normalizeSeedHex("#12345"))
    }

    @Test
    fun presets_matchExpectedCountAndExactHexes() {
        assertEquals(5, MaterialYouPalette.PRESETS.size)
        assertEquals(
            listOf(
                PalettePreset("blue", "#3861A7", 0xFF3861A7.toInt()),
                PalettePreset("teal", "#00796B", 0xFF00796B.toInt()),
                PalettePreset("amber", "#AA5727", 0xFFAA5727.toInt()),
                PalettePreset("rose", "#B14860", 0xFFB14860.toInt()),
                PalettePreset("lilac", "#76549A", 0xFF76549A.toInt())
            ),
            MaterialYouPalette.PRESETS
        )
    }

    @Test
    fun findPresetBySeed_matchesNormalizedSeed() {
        assertEquals("blue", MaterialYouPalette.findPresetBySeed("#3861a7")?.id)
        assertEquals("teal", MaterialYouPalette.findPresetBySeed(" #00796b ")?.id)
        assertEquals("amber", MaterialYouPalette.findPresetBySeed("#AA5727")?.id)
        assertEquals("rose", MaterialYouPalette.findPresetBySeed("#b14860")?.id)
        assertEquals("lilac", MaterialYouPalette.findPresetBySeed("#76549A")?.id)
        assertNull(MaterialYouPalette.findPresetBySeed("#123456"))
        assertNull(MaterialYouPalette.findPresetBySeed("invalid"))
    }

    @Test
    fun defaultKick_hasExpectedTokens() {
        val k = MaterialYouPalette.DEFAULT_KICK
        assertFalse(k.isMaterialYou)
        assertEquals("", k.seedHex)
        assertEquals(0xFF53FC18.toInt(), k.accent)
        assertEquals(0xFF53FC18.toInt(), k.accentFill)
        assertEquals(0xFF3BC710.toInt(), k.accentPressed)
        assertEquals(0x3353FC18, k.accentContainer)
        assertEquals(0xFF000000.toInt(), k.onAccent)
        assertEquals(0xFF000000.toInt(), k.onAccentFill)
        assertEquals(0xFF0F0F0F.toInt(), k.background)
        assertEquals(0xFF1A1A1A.toInt(), k.surface)
        assertEquals(0xFF151515.toInt(), k.surfaceQuickBar)
        assertEquals(0xFF1C1C1E.toInt(), k.surfaceCard)
        assertEquals(0xFF222222.toInt(), k.surfaceElevated)
        assertEquals(0xFF2A2A2A.toInt(), k.surfaceInput)
        assertEquals(0xFF2C2C2E.toInt(), k.divider)
        assertEquals(0xFFFFFFFF.toInt(), k.textPrimary)
        assertEquals(0xFFAAAAAA.toInt(), k.textSecondary)
        assertEquals(0xFF808080.toInt(), k.textMuted)
    }

    @Test
    fun fromSeed_generatesDistinctTintedDarkPalettesForAllPresets() {
        val palettes = MaterialYouPalette.PRESETS.map { preset ->
            val palette = MaterialYouPalette.fromSeed(preset.seedHex)
            assertTrue(palette.isMaterialYou)
            assertEquals(preset.seedHex, palette.seedHex)
            assertNotEquals(MaterialYouPalette.DEFAULT_KICK.background, palette.background)
            assertNotEquals(palette.background, palette.surfaceElevated)
            assertNotEquals(palette.surface, palette.surfaceCard)
            assertNotEquals(palette.accent, palette.accentFill)
            assertEquals(MaterialYouPalette.contrastTextColor(palette.accent), palette.onAccent)
            assertEquals(MaterialYouPalette.contrastTextColor(palette.accentFill), palette.onAccentFill)
            palette
        }

        // Distinct presets produce distinct accent and surface colors
        val uniqueAccents = palettes.map { it.accent }.toSet()
        val uniqueBackgrounds = palettes.map { it.background }.toSet()
        assertEquals(5, uniqueAccents.size)
        assertEquals(5, uniqueBackgrounds.size)

        // Invalid seed falls back to DEFAULT_FALLBACK_SEED_HEX
        val fallback = MaterialYouPalette.fromSeed("invalid")
        val blue = MaterialYouPalette.fromSeed(MaterialYouPalette.DEFAULT_FALLBACK_SEED_HEX)
        assertEquals(blue, fallback)
        assertNotNull(fallback.accent)
    }

    @Test
    fun fromWallpaperTones_mapsAndBlendsTonesCorrectly() {
        val palette = MaterialYouPalette.fromWallpaperTones(
            accent200 = 0xFFAEC6FF.toInt(),
            accent600 = 0xFF3861A7.toInt(),
            accent700 = 0xFF24498C.toInt(),
            accent800 = 0xFF10326F.toInt(),
            neutral1_900 = 0xFF1A1B1F.toInt(),
            neutral2_900 = 0xFF101014.toInt(),
            neutral2_800 = 0xFF303034.toInt(),
            neutral2_700 = 0xFF505054.toInt(),
            neutral1_50 = 0xFFF2F0F4.toInt(),
            neutral2_200 = 0xFFC5C6D0.toInt(),
            neutral2_300 = 0xFFA9AAB4.toInt()
        )

        assertTrue(palette.isMaterialYou)
        assertEquals("", palette.seedHex)
        assertEquals(0xFFAEC6FF.toInt(), palette.accent)
        assertEquals(0xFF3861A7.toInt(), palette.accentFill)
        assertEquals(0xFF24498C.toInt(), palette.accentPressed)
        assertEquals(0xFF10326F.toInt(), palette.accentContainer)
        assertEquals(0xFF000000.toInt(), palette.onAccent)
        assertEquals(0xFFFFFFFF.toInt(), palette.onAccentFill)
        assertEquals(0xFF1A1B1F.toInt(), palette.background)
        assertEquals(0xFF101014.toInt(), palette.surfaceQuickBar)
        assertEquals(MaterialYouPalette.blendArgb(0xFF101014.toInt(), 0xFF303034.toInt(), 0.25f), palette.surface)
        assertEquals(MaterialYouPalette.blendArgb(0xFF101014.toInt(), 0xFF303034.toInt(), 0.65f), palette.surfaceCard)
        assertEquals(0xFF303034.toInt(), palette.surfaceElevated)
        assertEquals(MaterialYouPalette.blendArgb(0xFF303034.toInt(), 0xFF505054.toInt(), 0.45f), palette.surfaceInput)
        assertEquals(0xFF505054.toInt(), palette.divider)
        assertEquals(0xFFF2F0F4.toInt(), palette.textPrimary)
        assertEquals(0xFFC5C6D0.toInt(), palette.textSecondary)
        assertEquals(0xFFA9AAB4.toInt(), palette.textMuted)
    }

    @Test
    fun contrastTextColor_respectsWcagThreshold() {
        assertEquals(0xFF000000.toInt(), MaterialYouPalette.contrastTextColor(0xFFFFFFFF.toInt()))
        assertEquals(0xFF000000.toInt(), MaterialYouPalette.contrastTextColor(0xFF53FC18.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), MaterialYouPalette.contrastTextColor(0xFF000000.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), MaterialYouPalette.contrastTextColor(0xFF3861A7.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), MaterialYouPalette.contrastTextColor(0xFF00796B.toInt()))
    }

    @Test
    fun blendArgb_interpolatesAndClampsRatio() {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        assertEquals(black, MaterialYouPalette.blendArgb(black, white, -0.5f))
        assertEquals(black, MaterialYouPalette.blendArgb(black, white, 0f))
        assertEquals(white, MaterialYouPalette.blendArgb(black, white, 1f))
        assertEquals(white, MaterialYouPalette.blendArgb(black, white, 2f))
        assertEquals(0xFF808080.toInt(), MaterialYouPalette.blendArgb(black, white, 0.5f))
        assertEquals(0xFF181818.toInt(), MaterialYouPalette.blendArgb(0xFF101010.toInt(), 0xFF303030.toInt(), 0.25f))
    }

    @Test
    fun withAlpha_replacesAlphaAndClamps() {
        assertEquals(0x0053FC18, MaterialYouPalette.withAlpha(0xFF53FC18.toInt(), -1f))
        assertEquals(0x0053FC18, MaterialYouPalette.withAlpha(0xFF53FC18.toInt(), 0f))
        assertEquals(0x8053FC18.toInt(), MaterialYouPalette.withAlpha(0xFF53FC18.toInt(), 0.5f))
        assertEquals(0xFF53FC18.toInt(), MaterialYouPalette.withAlpha(0x2053FC18, 1f))
        assertEquals(0xFF53FC18.toInt(), MaterialYouPalette.withAlpha(0x2053FC18, 1.5f))
    }

    @Test
    fun isKickAccentRgb_matchesOnlyKickUiGreensAndExcludesAll32ProfileColors() {
        val uiGreens = listOf(
            0x53FC18,
            0x00E701,
            0x00FF00,
            0x7BFF4D,
            0x6BFA33,
            0x00FF8C,
            0x4CAF50,
            0xFF53FC18.toInt(),
            0x4053FC18,
            0x0053FC18
        )
        for (green in uiGreens) {
            assertTrue("Expected Kick UI green for ${Integer.toHexString(green)}", MaterialYouPalette.isKickAccentRgb(green))
            assertTrue(ThemeEngine.isKickAccentRgb(green))
        }

        for (hex in PROFILE_COLORS) {
            val parsed = MaterialYouPalette.parseColorHexOrNull(hex)
            assertNotNull("Failed to parse profile color $hex", parsed)
            assertFalse("Profile color $hex must NOT match isKickAccentRgb", MaterialYouPalette.isKickAccentRgb(parsed!!))
        }

        assertTrue(MaterialYouPalette.isKickDarkGreenContainerRgb(0xFF1A3D0A.toInt()))
        assertTrue(MaterialYouPalette.isKickDarkGreenContainerRgb(0xFF1E2A1E.toInt()))
        assertTrue(MaterialYouPalette.isKickDarkGreenContainerRgb(0xFF2E7D32.toInt()))
        assertFalse(MaterialYouPalette.isKickDarkGreenContainerRgb(0xFF53FC18.toInt()))
        assertFalse(MaterialYouPalette.isKickDarkGreenContainerRgb(0xFF1A1A1A.toInt()))
    }

    @Test
    fun resolveChatterColor_remapsUnassignedKickGreenAndPreservesAll32ProfileColors() {
        val lilac = MaterialYouPalette.fromSeed("#76549A")
        val rose = MaterialYouPalette.fromSeed("#B14860")
        val kick = MaterialYouPalette.DEFAULT_KICK

        // Null / blank / invalid / unassigned Kick default (#53fc18 / #53FC18)
        for (input in listOf(null, "", "   ", "not-a-color", "#53fc18", "#53FC18", "  #53fc18  ")) {
            assertEquals("Failed for input=$input on lilac", lilac.accent, MaterialYouPalette.resolveChatterColor(input, lilac))
            assertEquals("Failed for input=$input on rose", rose.accent, ThemeEngine.resolveChatterColor(input, rose))
            assertEquals("Failed for input=$input on DEFAULT_KICK", 0xFF53FC18.toInt(), MaterialYouPalette.resolveChatterColor(input, kick))
        }

        // Custom nullFallbackColor behavior (celebration purple preserved, Kick green fallback remapped)
        val celebrationPurple = 0xFFDEB2FF.toInt()
        assertEquals(celebrationPurple, MaterialYouPalette.resolveChatterColor(null, lilac, celebrationPurple))
        assertEquals(lilac.accent, MaterialYouPalette.resolveChatterColor(null, lilac, 0xFF53FC18.toInt()))
        assertEquals(0xFF53FC18.toInt(), MaterialYouPalette.resolveChatterColor(null, kick, 0xFF53FC18.toInt()))

        // All 32 selectable ChatIdentityManager.PROFILE_COLORS preserved 100% unchanged
        assertEquals(32, PROFILE_COLORS.size)
        for (hex in PROFILE_COLORS) {
            val expected = MaterialYouPalette.parseColorHexOrNull(hex)!!
            assertEquals("Profile color $hex changed under Lilac!", expected, MaterialYouPalette.resolveChatterColor(hex, lilac))
            assertEquals("Profile color ${hex.lowercase()} changed under Rose!", expected, MaterialYouPalette.resolveChatterColor(hex.lowercase(), rose))
            assertEquals("Profile color $hex changed under DEFAULT_KICK!", expected, MaterialYouPalette.resolveChatterColor(hex, kick))
        }
    }

    @Test
    fun remapColor_mapsKickGreensAndDarkSurfacesPreservingExactAlpha() {
        val lilac = MaterialYouPalette.fromSeed("#76549A")
        val kick = MaterialYouPalette.DEFAULT_KICK

        // DEFAULT_KICK leaves everything untouched
        assertEquals(0xFF53FC18.toInt(), MaterialYouPalette.remapColor(0xFF53FC18.toInt(), kick))
        assertEquals(0xFF1A1A1A.toInt(), MaterialYouPalette.remapColor(0xFF1A1A1A.toInt(), kick))

        // Kick greens & containers with exact alpha preservation
        assertEquals(lilac.accent, MaterialYouPalette.remapColor(0xFF53FC18.toInt(), lilac))
        assertEquals(lilac.accentPressed, MaterialYouPalette.remapColor(0xFF3BC710.toInt(), lilac))
        assertEquals(lilac.accent, MaterialYouPalette.remapColor(0xFF7BFF4D.toInt(), lilac))
        assertEquals((0x40 shl 24) or (lilac.accent and 0x00FFFFFF), MaterialYouPalette.remapColor(0x4053FC18, lilac))
        assertEquals(lilac.accent and 0x00FFFFFF, MaterialYouPalette.remapColor(0x0053FC18, lilac))
        assertEquals(lilac.accentContainer, MaterialYouPalette.remapColor(0xFF1A3D0A.toInt(), lilac))
        assertEquals((0x80 shl 24) or (lilac.accentContainer and 0x00FFFFFF), MaterialYouPalette.remapColor(0x801A3D0A.toInt(), lilac))

        // Other transparent colors stay untouched
        assertEquals(0x00000000, MaterialYouPalette.remapColor(0x00000000, lilac))
        assertEquals(0x00FFFFFF, MaterialYouPalette.remapColor(0x00FFFFFF, lilac))

        // Dark surfaces -> tonal slots with exact alpha preserved
        assertEquals(lilac.background, MaterialYouPalette.remapColor(0xFF0F0F0F.toInt(), lilac))
        assertEquals(lilac.surfaceQuickBar, MaterialYouPalette.remapColor(0xFF141414.toInt(), lilac))
        assertEquals(lilac.surfaceCard, MaterialYouPalette.remapColor(0xFF1A1A1A.toInt(), lilac))
        assertEquals(lilac.surfaceElevated, MaterialYouPalette.remapColor(0xFF1F2125.toInt(), lilac))
        assertEquals(lilac.surfaceCard, MaterialYouPalette.remapColor(0xFF191B1F.toInt(), lilac))
        assertEquals(lilac.surfaceCard, MaterialYouPalette.remapColor(0xFF141A26.toInt(), lilac))
        assertEquals(lilac.surfaceInput, MaterialYouPalette.remapColor(0xFF2A2A2A.toInt(), lilac))
        assertEquals(lilac.divider, MaterialYouPalette.remapColor(0xFF333333.toInt(), lilac))
        assertEquals(
            (0xCC shl 24) or (lilac.surfaceCard and 0x00FFFFFF),
            MaterialYouPalette.remapColor(0xCC1A1A1A.toInt(), lilac)
        )
        assertEquals(lilac.divider, ThemeEngine.remapColor(0xFF222222.toInt(), lilac, isThinDivider = true))
    }

    @Test
    fun remapColor_strictlyPreservesVideoBlackWhiteAndSemanticColors() {
        val lilac = MaterialYouPalette.fromSeed("#76549A")
        val strictExclusions = listOf(
            0xFF000000.toInt(), // pure black
            0x80000000.toInt(), // translucent video scrim black
            0xCC000000.toInt(), // badge black scrim
            0xFFFFFFFF.toInt(), // pure white
            0x33FFFFFF,         // translucent white track
            0xFFFF0000.toInt(), // live_red
            0xFFCC0000.toInt(), // mature red
            0xFFE91916.toInt(), // semantic red
            0xFFFF4444.toInt(), // badge count red
            0xFFFF4D4D.toInt(), // circle red
            0xFFFF5252.toInt(), // error red
            0xFFB71C1C.toInt(), // prediction red
            0x1AB71C1C,         // translucent prediction red
            0xFFEF4444.toInt(), // destructive red
            0xFFFF9800.toInt(), // fps orange
            0xFF3B82F6.toInt(), // semantic blue
            0xFFA970FF.toInt()  // gift purple
        )
        for (color in strictExclusions) {
            assertEquals(
                "Color 0x${Integer.toHexString(color)} must be strictly preserved!",
                color,
                MaterialYouPalette.remapColor(color, lilac)
            )
        }
    }

    @Test
    fun toCssHex_formats6DigitRgbHexCleanly() {
        assertEquals("#53FC18", MaterialYouPalette.toCssHex(0xFF53FC18.toInt()))
        assertEquals("#000000", MaterialYouPalette.toCssHex(0x80000000.toInt()))
        assertEquals("#FFFFFF", ThemeEngine.toCssHex(0xFFFFFFFF.toInt()))
        assertEquals("#0A0B0C", MaterialYouPalette.toCssHex(0xFF0A0B0C.toInt()))
    }

    @Test
    fun appThemePalette_containsColorAndIdentityTokensOnly_noShapeTokens() {
        val forbiddenShapeKeywords = listOf("radius", "corner", "shape", "inset", "padding", "stroke")
        val fieldNames = AppThemePalette::class.java.declaredFields
            .map { it.name.lowercase() }
        for (field in fieldNames) {
            for (keyword in forbiddenShapeKeywords) {
                assertFalse(
                    "AppThemePalette field '$field' must not carry shape/geometry token '$keyword'",
                    field.contains(keyword)
                )
            }
        }
    }

    companion object {
        private val PROFILE_COLORS = listOf(
            "#FFD899", "#FFC466", "#FF9D00", "#FBCFD8", "#F2708A", "#E9113C", "#DEB2FF", "#BC66FF",
            "#B9D6F6", "#72ACED", "#1475E1", "#BAFEA3", "#75FD46", "#93EBE0", "#31D6C2", "#00CCB3",
            "#00F1FF", "#4CFF75", "#55FFC7", "#6F87FF", "#AAA9FF", "#BDFF28", "#E26EFF", "#E4D88F",
            "#E5FFAB", "#FEA0CF", "#FF2C56", "#FF4117", "#FF55B3", "#FFA600", "#FFAE76", "#FFFFFF"
        )
    }
}

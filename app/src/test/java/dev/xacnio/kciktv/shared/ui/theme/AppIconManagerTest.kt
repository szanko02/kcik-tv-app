package dev.xacnio.kciktv.shared.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class AppIconManagerTest {

    @Test
    fun explicitModeReturnsSelectedVariant() {
        assertEquals(
            AppIconVariant.ROSE,
            AppIconManager.resolveVariant("rose", systemPaletteEnabled = false, systemPaletteSeed = "", sdkInt = 34)
        )
        assertEquals(
            AppIconVariant.GREEN,
            AppIconManager.resolveVariant("green", systemPaletteEnabled = true, systemPaletteSeed = "#76549A", sdkInt = 34)
        )
    }

    @Test
    fun explicitDynamicFallsBackToBlueBelowApi31() {
        assertEquals(
            AppIconVariant.DYNAMIC,
            AppIconManager.resolveVariant("dynamic", systemPaletteEnabled = false, systemPaletteSeed = "", sdkInt = 31)
        )
        assertEquals(
            AppIconVariant.BLUE,
            AppIconManager.resolveVariant("dynamic", systemPaletteEnabled = false, systemPaletteSeed = "", sdkInt = 30)
        )
    }

    @Test
    fun followThemeUsesGreenWhenMaterialYouDisabled() {
        assertEquals(
            AppIconVariant.GREEN,
            AppIconManager.resolveVariant(AppIconManager.MODE_FOLLOW_THEME, systemPaletteEnabled = false, systemPaletteSeed = "#76549A", sdkInt = 34)
        )
    }

    @Test
    fun followThemeUsesDynamicOrBlueForWallpaperSeed() {
        assertEquals(
            AppIconVariant.DYNAMIC,
            AppIconManager.resolveVariant(AppIconManager.MODE_FOLLOW_THEME, systemPaletteEnabled = true, systemPaletteSeed = "", sdkInt = 34)
        )
        assertEquals(
            AppIconVariant.BLUE,
            AppIconManager.resolveVariant(AppIconManager.MODE_FOLLOW_THEME, systemPaletteEnabled = true, systemPaletteSeed = "", sdkInt = 29)
        )
    }

    @Test
    fun followThemeMatchesExactPresets() {
        assertEquals(AppIconVariant.BLUE, AppIconManager.resolveVariant("follow_theme", true, "#3861A7", 34))
        assertEquals(AppIconVariant.TEAL, AppIconManager.resolveVariant("follow_theme", true, "#00796B", 34))
        assertEquals(AppIconVariant.AMBER, AppIconManager.resolveVariant("follow_theme", true, "#AA5727", 34))
        assertEquals(AppIconVariant.ROSE, AppIconManager.resolveVariant("follow_theme", true, "#B14860", 34))
        assertEquals(AppIconVariant.LILAC, AppIconManager.resolveVariant("follow_theme", true, "#76549A", 34))
    }

    @Test
    fun followThemeMapsCustomHexToNearestPreset() {
        assertEquals(AppIconVariant.LILAC, AppIconManager.resolveVariant("follow_theme", true, "#8A56AC", 34))
        assertEquals(AppIconVariant.ROSE, AppIconManager.resolveVariant("follow_theme", true, "#C23B5A", 34))
        assertEquals(AppIconVariant.TEAL, AppIconManager.resolveVariant("follow_theme", true, "#0A8A78", 34))
    }
}

package dev.xacnio.kciktv.shared.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences

enum class AppIconVariant(
    val id: String,
    val aliasClassName: String,
    val seedHex: String?
) {
    GREEN("green", "dev.xacnio.kciktv.LauncherGreen", null),
    BLUE("blue", "dev.xacnio.kciktv.LauncherBlue", "#3861A7"),
    TEAL("teal", "dev.xacnio.kciktv.LauncherTeal", "#00796B"),
    AMBER("amber", "dev.xacnio.kciktv.LauncherAmber", "#AA5727"),
    ROSE("rose", "dev.xacnio.kciktv.LauncherRose", "#B14860"),
    LILAC("lilac", "dev.xacnio.kciktv.LauncherLilac", "#76549A"),
    DYNAMIC("dynamic", "dev.xacnio.kciktv.LauncherDynamic", "")
}

object AppIconManager {

    const val MODE_FOLLOW_THEME = "follow_theme"
    const val MODE_DEFAULT = "green"

    private val PRESET_VARIANTS = listOf(
        AppIconVariant.BLUE,
        AppIconVariant.TEAL,
        AppIconVariant.AMBER,
        AppIconVariant.ROSE,
        AppIconVariant.LILAC
    )

    fun normalizeMode(raw: String?): String {
        val value = raw?.trim()?.lowercase() ?: return MODE_DEFAULT
        if (value == MODE_FOLLOW_THEME) return MODE_FOLLOW_THEME
        return AppIconVariant.entries.firstOrNull { it.id == value }?.id ?: MODE_DEFAULT
    }

    fun resolveVariant(
        mode: String,
        systemPaletteEnabled: Boolean,
        systemPaletteSeed: String,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): AppIconVariant {
        val normalized = normalizeMode(mode)
        if (normalized != MODE_FOLLOW_THEME) {
            val explicit = AppIconVariant.entries.firstOrNull { it.id == normalized } ?: AppIconVariant.GREEN
            return if (explicit == AppIconVariant.DYNAMIC && sdkInt < Build.VERSION_CODES.S) {
                AppIconVariant.BLUE
            } else {
                explicit
            }
        }

        if (!systemPaletteEnabled) return AppIconVariant.GREEN

        val normalizedSeed = MaterialYouPalette.normalizeSeedHex(systemPaletteSeed)
        if (normalizedSeed.isEmpty()) {
            return if (sdkInt >= Build.VERSION_CODES.S) AppIconVariant.DYNAMIC else AppIconVariant.BLUE
        }

        PRESET_VARIANTS.firstOrNull { it.seedHex.equals(normalizedSeed, ignoreCase = true) }?.let {
            return it
        }

        return findNearestPresetVariant(normalizedSeed)
    }

    internal fun findNearestPresetVariant(seedHex: String): AppIconVariant {
        val targetArgb = MaterialYouPalette.parseSeedHex(seedHex) ?: return AppIconVariant.BLUE
        val tr = (targetArgb ushr 16) and 0xFF
        val tg = (targetArgb ushr 8) and 0xFF
        val tb = targetArgb and 0xFF

        var best = AppIconVariant.BLUE
        var bestDist = Long.MAX_VALUE
        for (variant in PRESET_VARIANTS) {
            val presetArgb = MaterialYouPalette.parseSeedHex(variant.seedHex) ?: continue
            val pr = (presetArgb ushr 16) and 0xFF
            val pg = (presetArgb ushr 8) and 0xFF
            val pb = presetArgb and 0xFF
            val dr = (tr - pr).toLong()
            val dg = (tg - pg).toLong()
            val db = (tb - pb).toLong()
            val dist = dr * dr + dg * dg + db * db
            if (dist < bestDist) {
                bestDist = dist
                best = variant
            }
        }
        return best
    }

    fun syncWithPreferences(context: Context, prefs: AppPreferences) {
        val target = resolveVariant(
            mode = prefs.appIconMode,
            systemPaletteEnabled = prefs.systemPaletteEnabled,
            systemPaletteSeed = prefs.systemPaletteSeed
        )
        applyIcon(context, target)
    }

    fun applyIcon(context: Context, target: AppIconVariant) {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val pkg = appContext.packageName

        val targetComponent = ComponentName(pkg, target.aliasClassName)
        val alreadyActive = isVariantEffectivelyEnabled(pm, pkg, target) &&
            AppIconVariant.entries.all { other ->
                other == target || !isVariantEffectivelyEnabled(pm, pkg, other)
            }
        if (alreadyActive) return

        // Enable target alias first so the app is never left with zero launcher entries.
        val enabled = runCatching {
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }.onFailure { Log.w("AppIconManager", "Could not enable $targetComponent", it) }
        if (enabled.isFailure) return

        for (other in AppIconVariant.entries) {
            if (other == target) continue
            val otherComponent = ComponentName(pkg, other.aliasClassName)
            if (isVariantEffectivelyEnabled(pm, pkg, other)) {
                runCatching {
                    pm.setComponentEnabledSetting(
                        otherComponent,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }.onFailure { Log.w("AppIconManager", "Could not disable $otherComponent", it) }
            }
        }
    }

    private fun isVariantEffectivelyEnabled(
        pm: PackageManager,
        pkg: String,
        variant: AppIconVariant
    ): Boolean {
        val component = ComponentName(pkg, variant.aliasClassName)
        val state = runCatching { pm.getComponentEnabledSetting(component) }
            .onFailure { Log.w("AppIconManager", "Could not read $component", it) }
            .getOrNull() ?: return false
        return isStateEffectivelyEnabled(state, variant)
    }

    internal fun isStateEffectivelyEnabled(state: Int, variant: AppIconVariant): Boolean =
        when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> variant == AppIconVariant.GREEN
            else -> false
        }
}

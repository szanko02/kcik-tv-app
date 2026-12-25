/**
 * File: NetworkQualityPolicy.kt
 *
 * Description: Pure-Kotlin policy for separate Wi-Fi and cellular startup video quality
 * preferences (`auto`, `max`, `1080`, `720`, `480`, `360`, `160`).
 */
package dev.xacnio.kciktv.mobile.ui.player

import java.util.Locale

object NetworkQualityPolicy {

    const val AUTO = "auto"
    const val MAX = "max"
    const val Q_1080 = "1080"
    const val Q_720 = "720"
    const val Q_480 = "480"
    const val Q_360 = "360"
    const val Q_160 = "160"

    val ALLOWED_VALUES: List<String> = listOf(AUTO, MAX, Q_1080, Q_720, Q_480, Q_360, Q_160)

    /**
     * Normalizes a persisted preference string into one of [ALLOWED_VALUES],
     * accepting optional `"p"` suffixes and case/whitespace variations.
     * Unknown or blank inputs fall back to [AUTO].
     */
    fun normalize(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT) ?: return AUTO
        if (cleaned.isEmpty() || cleaned == AUTO) return AUTO
        if (cleaned == MAX) return MAX
        val withoutSuffix = cleaned.removeSuffix("p").trim()
        return when (withoutSuffix) {
            Q_1080, Q_720, Q_480, Q_360, Q_160 -> withoutSuffix
            else -> AUTO
        }
    }

    /**
     * Resolves the target startup video short-edge height for the active network type:
     * - `null` for [AUTO] (let ABR choose freely)
     * - [Int.MAX_VALUE] for [MAX] (highest available video rendition)
     * - Exact height (`1080`, `720`, `480`, `360`, `160`) otherwise.
     */
    fun resolveTargetHeight(
        isCellular: Boolean,
        wifiPref: String,
        cellularPref: String
    ): Int? {
        val selected = normalize(if (isCellular) cellularPref else wifiPref)
        return when (selected) {
            AUTO -> null
            MAX -> Int.MAX_VALUE
            else -> selected.toIntOrNull()
        }
    }

    /**
     * Computes the effective short-side resolution used consistently across both initial
     * quality selection and runtime quality-limit enforcement:
     * - Returns `0` for audio-only / video-less renditions (`width <= 0 && height <= 0`).
     * - Returns `minOf(width, height)` when both dimensions are positive (so portrait
     *   720x1280 and landscape 1280x720 both evaluate to 720).
     * - Falls back to the single positive dimension when only one is reported.
     */
    fun effectiveResolution(width: Int, height: Int): Int = when {
        width > 0 && height > 0 -> minOf(width, height)
        height > 0 -> height
        width > 0 -> width
        else -> 0
    }

    /**
     * Returns `true` when a rendition exceeds [maxShortSideHeight] by short-side resolution.
     * Audio-only renditions (`0x0`) never exceed a video cap.
     */
    fun exceedsLimit(width: Int, height: Int, maxShortSideHeight: Int): Boolean {
        val resolution = effectiveResolution(width, height)
        return resolution > 0 && resolution > maxShortSideHeight
    }
}

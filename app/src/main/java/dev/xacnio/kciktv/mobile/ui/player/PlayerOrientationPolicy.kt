package dev.xacnio.kciktv.mobile.ui.player

import java.util.Locale

/**
 * Pure-Kotlin orientation policy and hysteresis state machine for the mobile video player.
 *
 * Uses integer constants matching [android.content.pm.ActivityInfo] `SCREEN_ORIENTATION_*`
 * values so all policy rules can be unit-tested on the JVM without Android framework stubs.
 */
object PlayerOrientationPolicy {
    // Matches ActivityInfo.SCREEN_ORIENTATION_* constants
    const val ORIENTATION_UNSPECIFIED = -1
    const val ORIENTATION_LANDSCAPE = 0
    const val ORIENTATION_PORTRAIT = 1
    const val ORIENTATION_USER = 2
    const val ORIENTATION_SENSOR = 4
    const val ORIENTATION_SENSOR_LANDSCAPE = 6

    const val MODE_OFF = "off"
    const val MODE_LANDSCAPE_FLIP = "landscape_flip"
    const val MODE_FULL_SENSOR = "full_sensor"

    enum class OrientationLockMode {
        FOLLOW_SYSTEM,
        MANUAL_LANDSCAPE_UNTIL_ALIGNED,
        MANUAL_PORTRAIT_UNTIL_ALIGNED
    }

    fun normalizeMode(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.ROOT)) {
            MODE_OFF -> MODE_OFF
            MODE_FULL_SENSOR -> MODE_FULL_SENSOR
            MODE_LANDSCAPE_FLIP -> MODE_LANDSCAPE_FLIP
            else -> MODE_LANDSCAPE_FLIP
        }
    }

    fun isAutoRotateEffective(
        mode: String,
        systemAutoRotate: Boolean,
        isPlayerVisible: Boolean
    ): Boolean {
        return systemAutoRotate || (normalizeMode(mode) == MODE_FULL_SENSOR && isPlayerVisible)
    }

    fun resolveRequestedOrientation(
        mode: String,
        systemAutoRotate: Boolean,
        isFullscreen: Boolean,
        isTheatreMode: Boolean,
        isPlayerVisible: Boolean,
        isTablet: Boolean,
        isTv: Boolean,
        lockMode: OrientationLockMode = OrientationLockMode.FOLLOW_SYSTEM
    ): Int {
        if (isTv) return ORIENTATION_UNSPECIFIED

        val normalizedMode = normalizeMode(mode)

        return when (lockMode) {
            OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED -> {
                if (systemAutoRotate || normalizedMode != MODE_OFF) {
                    ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ORIENTATION_LANDSCAPE
                }
            }
            OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED -> ORIENTATION_PORTRAIT
            OrientationLockMode.FOLLOW_SYSTEM -> {
                when {
                    normalizedMode == MODE_FULL_SENSOR && isPlayerVisible -> ORIENTATION_SENSOR
                    systemAutoRotate -> ORIENTATION_USER
                    isFullscreen && !isTheatreMode -> {
                        if (normalizedMode == MODE_LANDSCAPE_FLIP) {
                            ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ORIENTATION_LANDSCAPE
                        }
                    }
                    else -> if (isTablet) ORIENTATION_UNSPECIFIED else ORIENTATION_PORTRAIT
                }
            }
        }
    }

    fun isLandscapeAngle(orientationDegrees: Int): Boolean {
        if (orientationDegrees < 0) return false
        return orientationDegrees in 60..120 || orientationDegrees in 240..300
    }

    fun isPortraitAngle(orientationDegrees: Int): Boolean {
        if (orientationDegrees < 0) return false
        return orientationDegrees in 0..30 || orientationDegrees in 330..359
    }

    fun shouldUnlock(lockMode: OrientationLockMode, orientationDegrees: Int): Boolean {
        if (orientationDegrees < 0) return false
        return when (lockMode) {
            OrientationLockMode.MANUAL_LANDSCAPE_UNTIL_ALIGNED -> isLandscapeAngle(orientationDegrees)
            OrientationLockMode.MANUAL_PORTRAIT_UNTIL_ALIGNED -> isPortraitAngle(orientationDegrees)
            OrientationLockMode.FOLLOW_SYSTEM -> false
        }
    }
}

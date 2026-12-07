package dev.xacnio.kciktv.shared.util

import android.os.Build
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * API-23-safe ISO-8601 timestamp helpers.
 *
 * Uses [java.time.ZonedDateTime] on Android 8.0+ (API 26+) so newer devices keep
 * their exact existing behavior, and falls back to a deterministic UTC + explicit
 * offset parser on Android 6-7 (API 23-25) where `java.time.*` is absent.
 */
object IsoTimeUtils {

    private val ISO_OFFSET_REGEX = Regex(
        """^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2}:\d{2})(?:\.(\d+))?(Z|[+-]\d{2}:?\d{2})?$"""
    )

    fun parseIsoToEpochMillis(isoString: String?): Long? {
        val trimmed = isoString?.trim()
        if (trimmed.isNullOrEmpty() || trimmed.startsWith("0001")) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                java.time.ZonedDateTime.parse(trimmed).toInstant().toEpochMilli()
            } catch (_: Throwable) {
                parseIsoToEpochMillisLegacy(trimmed)
            }
        } else {
            parseIsoToEpochMillisLegacy(trimmed)
        }
    }

    fun minutesSinceIso(isoString: String?, nowMillis: Long = System.currentTimeMillis()): Long {
        val epochMs = parseIsoToEpochMillis(isoString) ?: return 0L
        return (nowMillis - epochMs) / 60_000L
    }

    internal fun parseIsoToEpochMillisLegacy(isoString: String?): Long? {
        val trimmed = isoString?.trim()
        if (trimmed.isNullOrEmpty() || trimmed.startsWith("0001")) return null
        val match = ISO_OFFSET_REGEX.matchEntire(trimmed) ?: return null

        val datePart = match.groupValues[1]
        val timePart = match.groupValues[2]
        val fracPart = match.groupValues[3]
        val offsetPart = match.groupValues[4]

        val millisPart = if (fracPart.isEmpty()) {
            "000"
        } else {
            fracPart.take(3).padEnd(3, '0')
        }

        val offsetMillis: Long = when {
            offsetPart.isEmpty() || offsetPart == "Z" -> 0L
            else -> {
                val sign = if (offsetPart[0] == '-') -1L else 1L
                val digits = offsetPart.substring(1).replace(":", "")
                if (digits.length != 4) return null
                val hours = digits.substring(0, 2).toIntOrNull() ?: return null
                val minutes = digits.substring(2, 4).toIntOrNull() ?: return null
                if (hours > 23 || minutes > 59) return null
                sign * ((hours * 60L + minutes) * 60_000L)
            }
        }

        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            val parsedUtc = sdf.parse("${datePart}T${timePart}.${millisPart}")?.time ?: return null
            parsedUtc - offsetMillis
        } catch (_: Exception) {
            null
        }
    }
}

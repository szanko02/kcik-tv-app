package dev.xacnio.kciktv.shared.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZonedDateTime

class IsoTimeUtilsTest {

    @Test
    fun legacyParserMatchesZonedDateTimeForUtcAndMicros() {
        val samples = listOf(
            "2026-12-07T10:15:30Z",
            "2026-12-07T10:15:30.123Z",
            "2026-12-07T10:15:30.123456Z",
            "2026-12-07T10:15:30.5Z",
            "2026-12-07T13:15:30+03:00",
            "2026-12-07T04:45:30-05:30",
            "2026-12-07T13:15:30.987654+03:00"
        )
        for (sample in samples) {
            val expected = ZonedDateTime.parse(sample).toInstant().toEpochMilli()
            val actual = IsoTimeUtils.parseIsoToEpochMillisLegacy(sample)
            assertEquals("Mismatch for $sample", expected, actual)
        }
    }

    @Test
    fun legacyParserHandlesCompactOffsetAndSpaceSeparator() {
        val expected = ZonedDateTime.parse("2026-12-07T10:15:30Z").toInstant().toEpochMilli()
        assertEquals(expected, IsoTimeUtils.parseIsoToEpochMillisLegacy("2026-12-07T13:15:30+0300"))
        assertEquals(expected, IsoTimeUtils.parseIsoToEpochMillisLegacy("2026-12-07 10:15:30Z"))
    }

    @Test
    fun legacyParserRejectsInvalidOrZeroDates() {
        assertNull(IsoTimeUtils.parseIsoToEpochMillisLegacy(null))
        assertNull(IsoTimeUtils.parseIsoToEpochMillisLegacy(""))
        assertNull(IsoTimeUtils.parseIsoToEpochMillisLegacy("0001-01-01T00:00:00Z"))
        assertNull(IsoTimeUtils.parseIsoToEpochMillisLegacy("not-a-date"))
        assertNull(IsoTimeUtils.parseIsoToEpochMillisLegacy("2026-13-45T99:99:99Z"))
    }

    @Test
    fun minutesSinceIsoComputesElapsedMinutes() {
        val base = IsoTimeUtils.parseIsoToEpochMillisLegacy("2026-12-07T10:00:00Z")!!
        val now = base + 12 * 60_000L + 30_000L
        assertEquals(12L, IsoTimeUtils.minutesSinceIso("2026-12-07T10:00:00Z", now))
        assertEquals(0L, IsoTimeUtils.minutesSinceIso(null, now))
        assertEquals(0L, IsoTimeUtils.minutesSinceIso("invalid", now))
    }
}

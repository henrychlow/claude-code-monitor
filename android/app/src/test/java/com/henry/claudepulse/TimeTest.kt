package com.henry.claudepulse

import com.henry.claudepulse.ui.compact
import com.henry.claudepulse.ui.formatArchiveDate
import com.henry.claudepulse.ui.formatClock
import com.henry.claudepulse.ui.formatElapsed
import com.henry.claudepulse.ui.parseIso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

class TimeTest {
    @Test
    fun compactUsesStableDecimalAndHandlesBoundaries() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("0", compact(0))
            assertEquals("999", compact(999))
            assertEquals("1.0k", compact(1000))
            assertEquals("1.2k", compact(1234))
            assertEquals("999.5k", compact(999_499))
            assertEquals("1.0M", compact(999_950))
            assertEquals("3.4M", compact(3_400_000))
            assertEquals("1.0B", compact(1_000_000_000))
            assertEquals("-1.5k", compact(-1500))
            assertEquals("-9.2e18", compact(Long.MIN_VALUE))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun elapsedFormatsSecondsMinutesHoursAndDays() {
        assertEquals("0s", formatElapsed(-5))
        assertEquals("0s", formatElapsed(0))
        assertEquals("12s", formatElapsed(12_400))
        assertEquals("2m 5s", formatElapsed(125_000))
        assertEquals("1h 0m", formatElapsed(3_600_000))
        assertEquals("2h 5m", formatElapsed(7_500_000))
        assertEquals("4d 3h", formatElapsed(4 * 86_400_000L + 3 * 3_600_000L))
        assertEquals("4d 0h", formatElapsed(4 * 86_400_000L))
    }

    @Test
    fun isoParsingAndClockAreTolerant() {
        assertNull(parseIso(null))
        assertNull(parseIso("nope"))
        assertEquals(0L, parseIso("1970-01-01T00:00:00Z"))
        assertEquals("", formatClock(null))
        assertEquals("", formatClock("bad"))
    }

    @Test
    fun archiveDateRelativeAndAbsolute() {
        val zone = ZoneOffset.UTC
        val now = parseIso("2026-12-29T12:00:00Z")!!
        assertEquals("Today, 10:05", formatArchiveDate("2026-12-29T10:05:00Z", now, zone))
        assertEquals("Yesterday, 22:10", formatArchiveDate("2026-12-28T22:10:00Z", now, zone))
        assertEquals("Dec 25", formatArchiveDate("2026-12-25T10:05:00Z", now, zone))
        assertEquals("Dec 25, 2025", formatArchiveDate("2025-12-25T10:05:00Z", now, zone))
        assertEquals("", formatArchiveDate(null, now, zone))
    }
}

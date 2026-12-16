package com.ledger.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TimeUtilsTest {
    @Test
    fun dateBelongsToYearMonth() {
        assertTrue(TimeUtils.isDateInYearMonth("2026-04-01", 2026, 4))
        assertTrue(TimeUtils.isDateInYearMonth("2026-04-30", 2026, 4))
        assertFalse(TimeUtils.isDateInYearMonth("2026-05-01", 2026, 4))
        assertFalse(TimeUtils.isDateInYearMonth("2026-02-29", 2026, 2))
        assertFalse(TimeUtils.isDateInYearMonth("not-a-date", 2026, 4))
    }

    @Test
    fun previousCalendarMonthWrapsYear() {
        assertEquals(2025 to 12, TimeUtils.previousYearMonth(2026, 1))
        assertEquals(2026 to 3, TimeUtils.previousYearMonth(2026, 4))
    }

    @Test
    fun defaultDateForMonthUsesTodayWhenInSameMonth() {
        val today = LocalDate.of(2026, 12, 16)
        assertEquals("2026-12-16", TimeUtils.defaultDateForMonth(2026, 12, today))
        assertEquals("2026-11-01", TimeUtils.defaultDateForMonth(2026, 11, today))
        assertEquals("2027-01-01", TimeUtils.defaultDateForMonth(2027, 1, today))
    }
}

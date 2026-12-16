package com.ledger.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

object TimeUtils {
    private val utcMillisFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun nowUtcIso(): String = utcMillisFormatter.format(Instant.now().truncatedTo(ChronoUnit.MILLIS))

    fun todayLocal(): LocalDate = LocalDate.now()

    fun newUuid(): String = UUID.randomUUID().toString()

    fun formatYearMonth(year: Int, month: Int): String = "%04d-%02d".format(year, month)

    fun isDateInYearMonth(dateStr: String, year: Int, month: Int): Boolean {
        val parsed = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return false
        return parsed.year == year && parsed.monthValue == month
    }

    fun previousYearMonth(year: Int, month: Int): Pair<Int, Int> {
        return if (month == 1) {
            (year - 1) to 12
        } else {
            year to (month - 1)
        }
    }

    fun defaultDateForMonth(
        year: Int,
        month: Int,
        today: LocalDate = todayLocal()
    ): String {
        return if (today.year == year && today.monthValue == month) {
            today.toString()
        } else {
            LocalDate.of(year, month, 1).toString()
        }
    }
}

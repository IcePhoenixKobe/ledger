package com.ledger.app.util

import java.text.NumberFormat
import java.util.Locale

object FormatUtils {
    private val integerFormatter: NumberFormat = NumberFormat.getIntegerInstance(Locale.TAIWAN)

    fun formatMoney(amount: Long): String = integerFormatter.format(amount)

    fun formatMoney(amount: Int): String = integerFormatter.format(amount)

    fun formatRatioBp(ratioBp: Int): String {
        return if (ratioBp % 100 == 0) {
            "${ratioBp / 100}%"
        } else {
            val pct = ratioBp / 100.0
            String.format(Locale.US, "%.2f%%", pct)
        }
    }
}

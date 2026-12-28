package com.privacy.whatsappdecryptor.core.inventory

import java.time.LocalDate

/**
 * Rolling day-count scan window (1..90 days). [ONE_MONTH] (30 days) is the
 * default for manual scans; [FIFTEEN_DAYS] (15 days) is used by daily auto-run.
 */
object InventoryWindow {
    const val FIFTEEN_DAYS = 15L
    const val ONE_MONTH = 30L
    const val MIN_DAYS = 1L
    const val MAX_DAYS = 90L

    fun cutoff(latestMessageDate: LocalDate, days: Long): LocalDate {
        require(days in MIN_DAYS..MAX_DAYS) {
            "Window must be between $MIN_DAYS and $MAX_DAYS days, got $days"
        }
        return latestMessageDate.minusDays(days)
    }

    fun suffix(days: Long): String = "${days}d"

    fun databaseName(days: Long): String = "listings_${suffix(days)}.db"
}

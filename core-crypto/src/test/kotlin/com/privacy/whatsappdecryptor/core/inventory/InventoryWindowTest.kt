package com.privacy.whatsappdecryptor.core.inventory

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.LocalDate

class InventoryWindowTest {

    @Test
    fun `cutoff subtracts rolling day counts including bounds`() {
        val latest = LocalDate.of(2026, 10, 5)
        assertEquals(LocalDate.of(2026, 9, 20), InventoryWindow.cutoff(latest, InventoryWindow.FIFTEEN_DAYS))
        assertEquals(LocalDate.of(2026, 9, 5), InventoryWindow.cutoff(latest, InventoryWindow.ONE_MONTH))
        assertEquals(LocalDate.of(2026, 10, 4), InventoryWindow.cutoff(latest, InventoryWindow.MIN_DAYS))
        assertEquals(LocalDate.of(2026, 7, 7), InventoryWindow.cutoff(latest, InventoryWindow.MAX_DAYS))
    }

    @Test
    fun `cutoff crosses year boundary`() {
        val latest = LocalDate.of(2026, 1, 10)
        assertEquals(LocalDate.of(2025, 12, 11), InventoryWindow.cutoff(latest, 30L))
    }

    @Test
    fun `cutoff rejects day counts outside 1 to 90`() {
        val latest = LocalDate.of(2026, 10, 5)
        assertThrows(IllegalArgumentException::class.java) {
            InventoryWindow.cutoff(latest, 0L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            InventoryWindow.cutoff(latest, 91L)
        }
    }

    @Test
    fun `suffix databaseName and subExcelFileName use Nd format`() {
        assertEquals("15d", InventoryWindow.suffix(15L))
        assertEquals("listings_30d.db", InventoryWindow.databaseName(30L))
        assertEquals("Inventory_Godrej_Air_15d.csv", InventoryCsvWriter.subExcelFileName("Godrej Air", 15L))
    }
}

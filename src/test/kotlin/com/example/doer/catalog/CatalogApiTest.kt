package com.example.doer.catalog

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class CatalogApiTest {

    @Test
    fun `минимальный резолв - точное совпадение league, date, home, away`() {
        val catalog = ExactMatchCatalog()
        val date = LocalDate.of(2024, 8, 10)

        assertNull(catalog.resolve("E0", date, "Alpha", "Beta"))
        val fixture = catalog.register("E0", date, "Alpha", "Beta")
        assertEquals(fixture, catalog.resolve("E0", date, " Alpha ", "Beta "))
        assertEquals(fixture, catalog.register("E0", date, "Alpha", "Beta"))
        assertNull(catalog.resolve("E1", date, "Alpha", "Beta"))
        assertNull(catalog.resolve("E0", date.plusDays(1), "Alpha", "Beta"))
        assertNotEquals(fixture, catalog.register("E0", date, "Gamma", "Delta"))
    }
}

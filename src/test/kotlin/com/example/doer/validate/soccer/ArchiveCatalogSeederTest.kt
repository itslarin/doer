package com.example.doer.validate.soccer

import com.example.doer.feed.soccer.internal.application.ArchiveCatalogSeeder
import com.example.doer.feed.soccer.ArchiveCsvFile
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.internal.application.CatalogService
import com.example.doer.catalog.EventQuery
import com.example.doer.catalog.EventResolution
import com.example.doer.feed.soccer.FeedTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.time.LocalDate

class ArchiveCatalogSeederTest {
    @Test
    fun `сидер регистрирует команды и события из CSV, идемпотентен и отдаёт снимок`() {
        val bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv")
        val file = ArchiveCsvFile(
            name = "E0-2425.csv",
            bytes = bytes,
            season = "2425",
            retrievedAt = FeedTestSupport.T0,
        )
        val registry = CatalogRegistry()
        val seeder = ArchiveCatalogSeeder()
        val first = seeder.seed(registry, listOf(file))
        assertEquals(3, first.seededFixtures)
        assertEquals(6, first.seededTeams)
        assertEquals(0, first.rejectedRows)
        assertEquals(3, first.snapshot.events.size)
        assertEquals(6, first.snapshot.teams.size)
        val service = CatalogService(registry)
        val resolved = service.resolveEvent(
            EventQuery("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham"),
        )
        assertTrue(resolved is EventResolution.Resolved)

        val second = seeder.seed(registry, listOf(file))
        assertEquals(0, second.seededFixtures)
        assertEquals(0, second.seededTeams)
        assertEquals(first.snapshot, second.snapshot)
    }

    @Test
    fun `неизвестная схема не роняет сидер а учитывается как отклонённая`() {
        val registry = CatalogRegistry()
        val bad = ArchiveCsvFile(
            name = "bad.csv",
            bytes = "not,a,valid,csv".toByteArray(StandardCharsets.UTF_8),
        )
        val result = ArchiveCatalogSeeder().seed(registry, listOf(bad))
        assertEquals(0, result.seededFixtures)
        assertTrue(result.rejectedRows >= 1)
    }
}

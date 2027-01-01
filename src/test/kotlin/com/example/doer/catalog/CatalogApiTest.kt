package com.example.doer.catalog

import com.example.doer.catalog.internal.application.CatalogService

import com.example.doer.shared.FixtureId
import com.example.doer.shared.TeamId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class CatalogApiTest {
    private val date = LocalDate.of(2024, 8, 10)

    private fun registryWith(
        home: String = "Alpha",
        away: String = "Beta",
        league: String = "E0",
        fixtureId: String = "0190f5e0-0000-7000-8000-000000000001",
        homeId: String = "team-alpha",
        awayId: String = "team-beta",
    ): CatalogRegistry {
        val registry = CatalogRegistry()
        assertTrue(registry.registerTeam(Team(TeamId(homeId), home)) is CatalogResult.Ok)
        assertTrue(registry.registerTeam(Team(TeamId(awayId), away)) is CatalogResult.Ok)
        assertTrue(
            registry.registerEvent(
                CatalogEvent(FixtureId(fixtureId), "soccer", league, date, TeamId(homeId), TeamId(awayId)),
            ) is CatalogResult.Ok,
        )
        return registry
    }

    @Test
    fun `минимальный резолв - точное совпадение league, date, home, away после нормализации`() {
        val registry = registryWith()
        val service = CatalogService(registry)

        val resolved = service.resolveEvent(EventQuery("soccer", "E0", date, " Alpha ", "Beta "))
        assertEquals(
            EventResolution.Resolved(FixtureId("0190f5e0-0000-7000-8000-000000000001"), MatchMethod.EXACT),
            resolved,
        )
        // повторная регистрация того же события идемпотентна
        val again = registry.registerEvent(
            CatalogEvent(
                FixtureId("0190f5e0-0000-7000-8000-000000000001"),
                "soccer", "E0", date, TeamId("team-alpha"), TeamId("team-beta"),
            ),
        )
        assertTrue(again is CatalogResult.Ok)
    }

    @Test
    fun `другая лига или дата не даёт точного совпадения`() {
        val service = CatalogService(registryWith())
        assertEquals(EventResolution.NotFound, service.resolveEvent(EventQuery("soccer", "E1", date, "Alpha", "Beta")))
        assertEquals(EventResolution.NotFound, service.resolveEvent(EventQuery("soccer", "E0", date.plusDays(1), "Alpha", "Beta")))
        assertEquals(EventResolution.NotFound, service.resolveEvent(EventQuery("basketball", "E0", date, "Alpha", "Beta")))
        assertTrue(service.resolve("soccer", "E0", date, "Alpha", "Beta") != null)
        assertEquals(null, service.resolve("soccer", "E1", date, "Alpha", "Beta"))
    }
}

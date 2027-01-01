package com.example.doer.catalog

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class CatalogRegistryTest {
    private val date = LocalDate.of(2024, 8, 10)
    private val teamA = Team(TeamId("team-a"), "Manchester United")
    private val teamB = Team(TeamId("team-b"), "Fulham")
    private val fixture = CatalogEvent(FixtureId("fixture-1"), "soccer", "E0", date, teamA.teamId, teamB.teamId)

    private fun populated(): CatalogRegistry {
        val registry = CatalogRegistry()
        assertTrue(registry.registerTeam(teamA) is CatalogResult.Ok)
        assertTrue(registry.registerTeam(teamB) is CatalogResult.Ok)
        assertTrue(registry.registerEvent(fixture) is CatalogResult.Ok)
        return registry
    }

    @Test
    fun `регистрация команды и события идемпотентна и отклоняет конфликты`() {
        val registry = populated()
        assertTrue(registry.registerTeam(teamA) is CatalogResult.Ok)
        val sameIdOtherName = registry.registerTeam(teamA.copy(canonicalName = "Man City"))
        assertEquals(CatalogReject.TEAM_CONFLICT, (sameIdOtherName as CatalogResult.Rejected).code)
        val sameNameOtherId = registry.registerTeam(Team(TeamId("team-other"), "manchester united"))
        assertEquals(CatalogReject.TEAM_CONFLICT, (sameNameOtherId as CatalogResult.Rejected).code)

        assertTrue(registry.registerEvent(fixture) is CatalogResult.Ok)
        val sameIdOtherEvent = registry.registerEvent(
            fixture.copy(leagueCode = "E1"),
        )
        assertEquals(CatalogReject.EVENT_CONFLICT, (sameIdOtherEvent as CatalogResult.Rejected).code)
        val sameIdentityOtherId = registry.registerEvent(fixture.copy(fixtureId = FixtureId("fixture-2")))
        assertEquals(CatalogReject.EVENT_CONFLICT, (sameIdentityOtherId as CatalogResult.Rejected).code)
        val unknownTeam = registry.registerEvent(
            CatalogEvent(FixtureId("fixture-3"), "soccer", "E0", date, teamA.teamId, TeamId("missing")),
        )
        assertEquals(CatalogReject.UNKNOWN_TEAM, (unknownTeam as CatalogResult.Rejected).code)
    }

    @Test
    fun `вид спорта входит в идентичность события, лига может отсутствовать`() {
        val registry = populated()
        val otherSport = fixture.copy(sport = "basketball", fixtureId = FixtureId("fixture-bb"))
        assertTrue(registry.registerEvent(otherSport) is CatalogResult.Ok)
        val noLeague = CatalogEvent(FixtureId("fixture-nl"), "soccer", null, date, teamA.teamId, teamB.teamId)
        assertTrue(registry.registerEvent(noLeague) is CatalogResult.Ok)
        assertEquals(noLeague, registry.findEvent("soccer", null, date, teamA.teamId, teamB.teamId))
        assertEquals(fixture, registry.findEvent("soccer", "E0", date, teamA.teamId, teamB.teamId))
        assertEquals(otherSport, registry.findEvent("basketball", "E0", date, teamA.teamId, teamB.teamId))
    }

    @Test
    fun `алиасы нормализуются, поддерживают несколько меток и не перезаписывают конфликт`() {
        val registry = populated()
        val alias1 = CatalogAlias(AliasKind.TEAM, "  Man   Utd ", teamA.teamId.value)
        val alias2 = CatalogAlias(AliasKind.TEAM, "Manch. United", teamA.teamId.value)
        val alias3 = CatalogAlias(AliasKind.LEAGUE, "Premier League", "E0")
        listOf(alias1, alias2, alias3).forEach {
            assertTrue(registry.registerAlias(it) is CatalogResult.Ok)
        }
        assertEquals(teamA.teamId.value, registry.findAlias(AliasKind.TEAM, "man utd")?.targetId)
        assertEquals("E0", registry.findAlias(AliasKind.LEAGUE, " premier  league ")?.targetId)
        assertTrue(registry.registerAlias(alias1) is CatalogResult.Ok)

        val conflict = registry.registerAlias(CatalogAlias(AliasKind.TEAM, "MAN UTD", teamB.teamId.value))
        assertEquals(CatalogReject.ALIAS_CONFLICT, (conflict as CatalogResult.Rejected).code)
        assertEquals(teamA.teamId.value, registry.findAlias(AliasKind.TEAM, "man utd")?.targetId)

        val canonicalCollision = registry.registerAlias(
            CatalogAlias(AliasKind.TEAM, "Fulham", teamA.teamId.value),
        )
        assertEquals(CatalogReject.ALIAS_CONFLICT, (canonicalCollision as CatalogResult.Rejected).code)

        val unknownTarget = registry.registerAlias(CatalogAlias(AliasKind.TEAM, "Unknown", "missing"))
        assertEquals(CatalogReject.UNKNOWN_TEAM, (unknownTarget as CatalogResult.Rejected).code)
        assertNull(registry.findAlias(AliasKind.TEAM, "unknown"))
    }

    @Test
    fun `venue-отображения рынков идемпотентны и отклоняют конфликт и неполноту`() {
        val registry = CatalogRegistry()
        val venue = VenueId("PAPER")
        val valid = VenueMarketMapping(
            venueId = venue,
            venueMarketType = " 1X2 ",
            market = Market.X1X2,
            selectionMap = mapOf("home" to Selection.HOME, "draw" to Selection.DRAW, "away" to Selection.AWAY),
        )
        assertTrue(registry.registerVenueMarketType(venue, "1X2", Market.X1X2, valid.selectionMap) is CatalogResult.Ok)
        assertTrue(registry.registerVenueMarketType(valid) is CatalogResult.Ok)
        assertEquals(Market.X1X2, registry.marketMapping(venue, " 1X2 ")?.market)

        val conflict = registry.registerVenueMarketType(
            VenueId("PAPER"), "1X2", Market.OU_2_5,
            mapOf("over" to Selection.OVER, "under" to Selection.UNDER),
        )
        assertEquals(CatalogReject.MARKET_TYPE_CONFLICT, (conflict as CatalogResult.Rejected).code)

        val incomplete = registry.registerVenueMarketType(
            VenueId("PAPER"), "1X2", Market.X1X2,
            mapOf("home" to Selection.HOME, "draw" to Selection.DRAW),
        )
        assertEquals(CatalogReject.INVALID_MARKET_MAPPING, (incomplete as CatalogResult.Rejected).code)
        assertNull(registry.marketMapping(VenueId("PAPER"), "unknown"))
    }

    @Test
    fun `снимок реестра упорядочен канонически`() {
        val registry = populated()
        registry.registerAlias(CatalogAlias(AliasKind.LEAGUE, "Prem", "E0"))
        registry.registerAlias(CatalogAlias(AliasKind.TEAM, "Man Utd", teamA.teamId.value))
        val snapshot = registry.snapshot()
        assertEquals(CatalogSnapshot.SCHEMA_VERSION, snapshot.schemaVersion)
        assertEquals(listOf(teamA.teamId, teamB.teamId), snapshot.teams.map { it.teamId })
        assertEquals(listOf(fixture.fixtureId), snapshot.events.map { it.fixtureId })
        assertEquals(listOf(AliasKind.TEAM, AliasKind.LEAGUE), snapshot.aliases.map { it.kind })
        assertEquals(emptyList<VenueMarketMapping>(), snapshot.venueMarketMappings)
    }
}

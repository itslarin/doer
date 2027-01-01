package com.example.doer.catalog

import com.example.doer.catalog.internal.application.CatalogService

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate

class CatalogServiceTest {
    private val date = LocalDate.of(2024, 8, 10)
    private val nextWeek = LocalDate.of(2024, 8, 17)

    private fun registry(): CatalogRegistry {
        val registry = CatalogRegistry()
        val mu = Team(TeamId("team-mu"), "Manchester United")
        val fulham = Team(TeamId("team-ful"), "Fulham")
        val arsenal = Team(TeamId("team-ars"), "Arsenal")
        val wolves = Team(TeamId("team-wol"), "Wolves")
        listOf(mu, fulham, arsenal, wolves).forEach {
            assertTrue(registry.registerTeam(it) is CatalogResult.Ok)
        }
        listOf(
            CatalogEvent(FixtureId("fixture-1"), "soccer", "E0", date, mu.teamId, fulham.teamId),
            CatalogEvent(FixtureId("fixture-2"), "soccer", "E0", date, arsenal.teamId, wolves.teamId),
            CatalogEvent(FixtureId("fixture-3"), "soccer", "E0", nextWeek, arsenal.teamId, mu.teamId),
        ).forEach { assertTrue(registry.registerEvent(it) is CatalogResult.Ok) }
        assertTrue(registry.registerAlias(CatalogAlias(AliasKind.TEAM, "Man Utd", mu.teamId.value)) is CatalogResult.Ok)
        assertTrue(registry.registerAlias(CatalogAlias(AliasKind.LEAGUE, "Premier League", "E0")) is CatalogResult.Ok)
        return registry
    }

    @Test
    fun `точный шаг нормализует лигу и канонические имена команд`() {
        val service = CatalogService(registry())
        assertEquals(
            EventResolution.Resolved(FixtureId("fixture-1"), MatchMethod.EXACT),
            service.resolveEvent(EventQuery("soccer", " e0 ", date, " manchester  united ", "FULHAM")),
        )
        assertEquals(
            EventResolution.Resolved(FixtureId("fixture-3"), MatchMethod.EXACT),
            service.resolveEvent(EventQuery("soccer", "E0", nextWeek, "Arsenal", "Manchester United")),
        )
    }

    @Test
    fun `шаг алиасов разрешает метку команды и лиги`() {
        val service = CatalogService(registry())
        assertEquals(
            EventResolution.Resolved(FixtureId("fixture-1"), MatchMethod.ALIAS),
            service.resolveEvent(EventQuery("soccer", "E0", date, " man   utd ", "Fulham")),
        )
        assertEquals(
            EventResolution.Resolved(FixtureId("fixture-1"), MatchMethod.ALIAS),
            service.resolveEvent(EventQuery("soccer", "Premier League", date, "Manchester United", "Fulham")),
        )
    }

    @Test
    fun `событие без лиги находится по спорту и не смешивается с другим видом спорта`() {
        val registry = CatalogRegistry()
        val home = Team(TeamId("team-h"), "Home")
        val away = Team(TeamId("team-a"), "Away")
        assertTrue(registry.registerTeam(home) is CatalogResult.Ok)
        assertTrue(registry.registerTeam(away) is CatalogResult.Ok)
        val event = CatalogEvent(FixtureId("fixture-nl"), "soccer", null, date, home.teamId, away.teamId)
        assertTrue(registry.registerEvent(event) is CatalogResult.Ok)
        val service = CatalogService(registry)
        assertEquals(
            EventResolution.Resolved(event.fixtureId, MatchMethod.EXACT),
            service.resolveEvent(EventQuery("soccer", null, date, "home", "away")),
        )
        assertEquals(
            EventResolution.NotFound,
            service.resolveEvent(EventQuery("basketball", null, date, "home", "away")),
        )
        assertEquals(
            EventResolution.NotFound,
            service.resolveEvent(EventQuery("soccer", "E0", date, "home", "away")),
        )
    }

    @Test
    fun `неизвестное событие возвращает NotFound и не создаёт сущность`() {
        val registry = registry()
        val before = registry.snapshot()
        val service = CatalogService(registry)
        assertEquals(
            EventResolution.NotFound,
            service.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Fulham")),
        )
        assertEquals(before, registry.snapshot())
    }

    @Test
    fun `fuzzy с единственным кандидатом выше порога и запасом разрешает`() {
        val fuzzy = EventSimilarityScorer { _, candidate ->
            when (candidate.fixtureId.value) {
                "fixture-1" -> BigDecimal("0.95")
                else -> BigDecimal("0.20")
            }
        }
        val service = CatalogService(
            registry(),
            MatchingConfig(fuzzyThreshold = BigDecimal("0.80"), ambiguityMargin = BigDecimal("0.10")),
            fuzzyScorer = fuzzy,
        )
        assertEquals(
            EventResolution.Resolved(FixtureId("fixture-1"), MatchMethod.FUZZY),
            service.resolveEvent(EventQuery("soccer", "E0", date, "Manchester Untied", "Fulham")),
        )
    }

    @Test
    fun `fuzzy при близких кандидатах возвращает Ambiguous в детерминированном порядке`() {
        val fuzzy = EventSimilarityScorer { _, _ -> BigDecimal("0.90") }
        val service = CatalogService(
            registry(),
            MatchingConfig(fuzzyThreshold = BigDecimal("0.80"), ambiguityMargin = BigDecimal("0.05")),
            fuzzyScorer = fuzzy,
        )
        val resolution = service.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Other"))
        assertTrue(resolution is EventResolution.Ambiguous)
        resolution as EventResolution.Ambiguous
        assertEquals(
            listOf(FixtureId("fixture-1"), FixtureId("fixture-2")),
            resolution.candidates.map { it.fixtureId },
        )
        assertEquals(MatchMethod.FUZZY, resolution.candidates.first().method)
        assertEquals(0, BigDecimal("0.90").compareTo(resolution.candidates.first().score))
    }

    @Test
    fun `ambiguityMargin недостаточен или отсутствует - Ambiguous а не произвольный выбор`() {
        val scores = EventSimilarityScorer { _, candidate ->
            when (candidate.fixtureId.value) {
                "fixture-1" -> BigDecimal("0.95")
                "fixture-2" -> BigDecimal("0.90")
                else -> BigDecimal("0.10")
            }
        }
        val smallMargin = CatalogService(
            registry(),
            MatchingConfig(fuzzyThreshold = BigDecimal("0.80"), ambiguityMargin = BigDecimal("0.10")),
            fuzzyScorer = scores,
        )
        assertTrue(smallMargin.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Other")) is EventResolution.Ambiguous)

        val noMargin = CatalogService(
            registry(),
            MatchingConfig(fuzzyThreshold = BigDecimal("0.80")),
            fuzzyScorer = scores,
        )
        assertTrue(noMargin.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Other")) is EventResolution.Ambiguous)
    }

    @Test
    fun `без порога или скорера fuzzy и вероятностный шаг не выполняются`() {
        val scorer = EventSimilarityScorer { _, _ -> BigDecimal("0.99") }
        val noThreshold = CatalogService(registry(), fuzzyScorer = scorer)
        assertEquals(
            EventResolution.NotFound,
            noThreshold.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Other")),
        )
        val noScorer = CatalogService(
            registry(),
            MatchingConfig(fuzzyThreshold = BigDecimal("0.80")),
            fuzzyScorer = null,
        )
        assertEquals(
            EventResolution.NotFound,
            noScorer.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Other")),
        )
    }

    @Test
    fun `вероятностный шаг применяется после fuzzy и валидирует оценку скорера`() {
        val probabilistic = EventSimilarityScorer { _, candidate ->
            when (candidate.fixtureId.value) {
                "fixture-2" -> BigDecimal("0.90")
                else -> BigDecimal("0.10")
            }
        }
        val service = CatalogService(
            registry(),
            MatchingConfig(
                fuzzyThreshold = null,
                probabilisticThreshold = BigDecimal("0.80"),
                ambiguityMargin = BigDecimal("0.10"),
            ),
            fuzzyScorer = EventSimilarityScorer { _, _ -> BigDecimal("0.99") },
            probabilisticScorer = probabilistic,
        )
        assertEquals(
            EventResolution.Resolved(FixtureId("fixture-2"), MatchMethod.PROBABILISTIC),
            service.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Other")),
        )

        val invalidScore = CatalogService(
            registry(),
            MatchingConfig(probabilisticThreshold = BigDecimal("0.80")),
            probabilisticScorer = EventSimilarityScorer { _, _ -> BigDecimal("1.10") },
        )
        assertThrows(IllegalArgumentException::class.java) {
            invalidScore.resolveEvent(EventQuery("soccer", "E0", date, "Unknown", "Other"))
        }
    }

    @Test
    fun `рынок площадки разрешается по точному отображению`() {
        val registry = registry()
        val mapping = VenueMarketMapping(
            venueId = VenueId("PAPER"),
            venueMarketType = "1X2",
            market = Market.X1X2,
            selectionMap = mapOf("home" to Selection.HOME, "draw" to Selection.DRAW, "away" to Selection.AWAY),
        )
        assertTrue(registry.registerVenueMarketType(mapping) is CatalogResult.Ok)
        val service = CatalogService(registry)
        assertEquals(
            MarketTypeResolution.Resolved(Market.X1X2, mapping.selectionMap, MatchMethod.EXACT),
            service.resolveMarketType(VenueId("PAPER"), " 1X2 "),
        )
        assertEquals(MarketTypeResolution.NotFound, service.resolveMarketType(VenueId("PAPER"), "OU"))
        assertEquals(MarketTypeResolution.NotFound, service.resolveMarketType(VenueId("OTHER"), "1X2"))
    }
}

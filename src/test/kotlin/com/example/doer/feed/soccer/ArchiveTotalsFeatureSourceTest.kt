package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.application.ArchiveTotalsFeatureSource
import com.example.doer.feed.soccer.internal.application.InPlayHistory
import com.example.doer.feed.soccer.internal.application.HistoryPort

import com.example.doer.catalog.CatalogEvent
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.CatalogResult
import com.example.doer.catalog.Team
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.MatchResult
import com.example.doer.shared.soccer.Quote
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.TeamId
import com.example.doer.strategy.soccer.TeamTotalsFeatures
import com.example.doer.strategy.soccer.TotalsPoissonStrategyParams
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

class ArchiveTotalsFeatureSourceTest {
    private val f1 = FixtureId("f1")
    private val f2 = FixtureId("f2")
    private val f3 = FixtureId("f3")
    private val f4 = FixtureId("f4")
    private val f5 = FixtureId("f5")
    private val f6 = FixtureId("f6")
    private val f7 = FixtureId("f7")
    private val unknown = FixtureId("unknown")
    private val a = TeamId("team-a")
    private val b = TeamId("team-b")
    private val c = TeamId("team-c")
    private val d = TeamId("team-d")
    private val e = TeamId("team-e")
    private val f = TeamId("team-f")
    private val jan1 = Instant.parse("2024-01-01T15:00:00Z")
    private val jan2 = Instant.parse("2024-01-02T15:00:00Z")
    private val jan3 = Instant.parse("2024-01-03T15:00:00Z")
    private val jan4 = Instant.parse("2024-01-04T15:00:00Z")
    private val jan10 = Instant.parse("2024-01-10T15:00:00Z")
    private val jan11 = Instant.parse("2024-01-11T15:00:00Z")
    private val jan12 = Instant.parse("2024-01-12T15:00:00Z")

    private val params = TotalsPoissonStrategyParams(
        windowMatches = 2,
        smoothingMatches = BigDecimal("5"),
        homeFactor = BigDecimal("1.10"),
        minEdge = BigDecimal("0.05"),
        quoteBookmaker = BookmakerId("MARKET_AVG"),
    )

    private class FakeHistory(
        private val seasonFixtures: Map<String, List<FixtureId>>,
        private val kickoffs: Map<FixtureId, Instant>,
        private val results: Map<FixtureId, MatchResult>,
    ) : HistoryPort {
        override fun seasons(): List<String> = seasonFixtures.keys.sorted()
        override fun fixtures(season: String, leagueCode: String?): List<FixtureId> =
            seasonFixtures[season].orEmpty()

        override fun kickoff(fixtureId: FixtureId): Instant? = kickoffs[fixtureId]
        override fun leagueCode(fixtureId: FixtureId): String? = null
        override fun quotes(fixtureId: FixtureId, asOf: Instant): List<Quote> = emptyList()
        override fun inPlayHistory(fixtureId: FixtureId, asOf: Instant): InPlayHistory =
            InPlayHistory.Unavailable("тест")

        override fun result(
            fixtureId: FixtureId,
            asOf: Instant,
            settlementOffsetHours: Int?,
        ): MatchResult? {
            val kickoff = kickoffs[fixtureId] ?: return null
            val offset = settlementOffsetHours ?: 48
            if (asOf.isBefore(kickoff.plusSeconds(offset.toLong() * 3600L))) return null
            return results[fixtureId]
        }
    }

    private fun registry(): CatalogRegistry {
        val registry = CatalogRegistry()
        listOf(
            Team(a, "Alpha"),
            Team(b, "Beta"),
            Team(c, "Gamma"),
            Team(d, "Delta"),
            Team(e, "Echo"),
            Team(f, "Foxtrot"),
        ).forEach { assertEquals(true, registry.registerTeam(it) is CatalogResult.Ok) }
        listOf(
            CatalogEvent(f1, "soccer", "E0", LocalDate.of(2024, 1, 1), a, b),
            CatalogEvent(f2, "soccer", "E0", LocalDate.of(2024, 1, 2), c, d),
            CatalogEvent(f3, "soccer", "E1", LocalDate.of(2024, 1, 3), a, c),
            CatalogEvent(f4, "soccer", "E0", LocalDate.of(2024, 1, 4), b, d),
            CatalogEvent(f5, "soccer", "E0", LocalDate.of(2024, 1, 10), a, c),
            CatalogEvent(f6, "soccer", "E2", LocalDate.of(2024, 1, 11), a, c),
            CatalogEvent(f7, "soccer", "E0", LocalDate.of(2024, 1, 12), e, f),
        ).forEach { assertEquals(true, registry.registerEvent(it) is CatalogResult.Ok) }
        return registry
    }

    private fun history(): FakeHistory = FakeHistory(
        seasonFixtures = mapOf("2024" to listOf(f1, f2, f3, f4, f5, f6, f7)),
        kickoffs = mapOf(
            f1 to jan1,
            f2 to jan2,
            f3 to jan3,
            f4 to jan4,
            f5 to jan10,
            f6 to jan11,
            f7 to jan12,
        ),
        results = mapOf(
            f1 to MatchResult(f1, ResultStatus.FINISHED, 1, 0),
            f2 to MatchResult(f2, ResultStatus.FINISHED, 1, 1),
            f3 to MatchResult(f3, ResultStatus.FINISHED, 2, 0),
            f4 to MatchResult(f4, ResultStatus.FINISHED, 3, 1),
            f5 to MatchResult(f5, ResultStatus.FINISHED, 1, 2),
            f6 to MatchResult(f6, ResultStatus.FINISHED, 0, 0),
            f7 to MatchResult(f7, ResultStatus.FINISHED, 0, 0),
        ),
    )

    private fun assertDecimal(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual), "ожидалось $expected, получено $actual")
    }

    @Test
    fun `фичи считают окно последних матчей команды и средний тотал только своей лиги по PIT`() {
        val source = ArchiveTotalsFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val features = source.features(f5, Instant.parse("2024-01-09T12:00:00Z"))
        assertNotNull(features)
        features!!
        assertEquals(a, features.homeTeamId)
        assertEquals(c, features.awayTeamId)
        assertEquals(TeamTotalsFeatures(matches = 2, goalsFor = 3, goalsAgainst = 0), features.home)
        assertEquals(TeamTotalsFeatures(matches = 2, goalsFor = 1, goalsAgainst = 3), features.away)
        // E0: f1 (1 гол), f2 (2), f4 (4) = 7/3; матч E1 f3 не входит.
        assertDecimal("2.333333333333", features.leagueAverageGoals)
        assertEquals(2, features.home.matches)
        assertEquals(2, features.away.matches)
    }

    @Test
    fun `окно ограничивает число последних матчей команды`() {
        val narrow = ArchiveTotalsFeatureSource(
            history(),
            registry(),
            params.copy(windowMatches = 1),
            settlementOffsetHours = 48,
        )
        val features = narrow.features(f5, Instant.parse("2024-01-09T12:00:00Z"))!!
        assertEquals(TeamTotalsFeatures(matches = 1, goalsFor = 2, goalsAgainst = 0), features.home)
        assertEquals(TeamTotalsFeatures(matches = 1, goalsFor = 0, goalsAgainst = 2), features.away)
        assertDecimal("2.333333333333", features.leagueAverageGoals)
    }

    @Test
    fun `результат текущего и будущих матчей не попадает в фичи даже при позднем asOf`() {
        val source = ArchiveTotalsFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val early = source.features(f5, Instant.parse("2024-01-09T12:00:00Z"))!!
        val late = source.features(f5, Instant.parse("2024-01-20T12:00:00Z"))!!
        assertEquals(early.home, late.home)
        assertEquals(early.away, late.away)
        assertEquals(0, early.leagueAverageGoals.compareTo(late.leagueAverageGoals))
    }

    @Test
    fun `нет истории лиги или идентичности - null а новая команда получает нейтральное окно`() {
        val source = ArchiveTotalsFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        // E2 ещё не играла: истории лиги нет.
        assertNull(source.features(f6, Instant.parse("2024-01-11T12:00:00Z")))
        assertNull(source.features(unknown, Instant.parse("2024-01-09T12:00:00Z")))
        assertNull(source.features(f1, Instant.parse("2024-01-01T12:00:00Z")))

        val newTeams = source.features(f7, Instant.parse("2024-01-13T12:00:00Z"))
        assertNotNull(newTeams)
        newTeams!!
        assertEquals(TeamTotalsFeatures(0, 0, 0), newTeams.home)
        assertEquals(TeamTotalsFeatures(0, 0, 0), newTeams.away)
        // E0: f1 (1), f2 (2), f4 (4), f5 (3) = 10/4 = 2.5.
        assertDecimal("2.5", newTeams.leagueAverageGoals)
    }

    @Test
    fun `фичи детерминированы и fallback без offset совпадает с индексированным путём`() {
        val indexed = ArchiveTotalsFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val unindexed = ArchiveTotalsFeatureSource(history(), registry(), params, settlementOffsetHours = null)
        val asOf = Instant.parse("2024-01-09T12:00:00Z")
        assertEquals(indexed.features(f5, asOf), unindexed.features(f5, asOf))
        assertEquals(indexed.features(f5, asOf), indexed.features(f5, asOf))
    }

    @Test
    fun `скользящее состояние совпадает со свежим пересчётом при прямом и обратном порядке запросов`() {
        val shared = ArchiveTotalsFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val queries = listOf(
            f1 to Instant.parse("2024-01-01T12:00:00Z"),
            f2 to Instant.parse("2024-01-02T12:00:00Z"),
            f5 to Instant.parse("2024-01-09T12:00:00Z"),
            f7 to Instant.parse("2024-01-13T12:00:00Z"),
            f6 to Instant.parse("2024-01-11T12:00:00Z"),
            f5 to Instant.parse("2024-01-09T12:00:00Z"),
            f1 to Instant.parse("2024-01-01T12:00:00Z"),
        )
        queries.forEach { (fixtureId, asOf) ->
            val expected = ArchiveTotalsFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
                .features(fixtureId, asOf)
            assertEquals(expected, shared.features(fixtureId, asOf), "fixture=$fixtureId asOf=$asOf")
        }
    }
}

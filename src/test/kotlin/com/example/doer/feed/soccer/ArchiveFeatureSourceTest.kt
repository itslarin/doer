package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.application.ArchiveFeatureSource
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
import com.example.doer.strategy.soccer.BaselineStrategyParams
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate

class ArchiveFeatureSourceTest {
    private val f1 = FixtureId("f1")
    private val f2 = FixtureId("f2")
    private val f3 = FixtureId("f3")
    private val f4 = FixtureId("f4")
    private val unknown = FixtureId("unknown")
    private val a = TeamId("team-a")
    private val b = TeamId("team-b")
    private val c = TeamId("team-c")
    private val d = TeamId("team-d")
    private val jan1 = Instant.parse("2024-01-01T15:00:00Z")
    private val jan2 = Instant.parse("2024-01-02T15:00:00Z")
    private val jan10 = Instant.parse("2024-01-10T15:00:00Z")
    private val jan11 = Instant.parse("2024-01-11T15:00:00Z")

    private val params = BaselineStrategyParams(
        eloInitialRating = BigDecimal("1500"),
        eloKFactor = BigDecimal("20"),
        eloHomeAdvantage = BigDecimal("60"),
        formWindow = 2,
        formWeight = BigDecimal("50"),
        restDaysCap = 10,
        restWeight = BigDecimal("10"),
        drawProbability = BigDecimal("0.25"),
        minEdge = BigDecimal("0.02"),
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
        override fun leagueCode(fixtureId: FixtureId): String? = "E0"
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
        listOf(Team(a, "Alpha"), Team(b, "Beta"), Team(c, "Gamma"), Team(d, "Delta")).forEach {
            assertTrue(registry.registerTeam(it) is CatalogResult.Ok)
        }
        listOf(
            CatalogEvent(f1, "soccer", "E0", LocalDate.of(2024, 1, 1), a, b),
            CatalogEvent(f2, "soccer", "E0", LocalDate.of(2024, 1, 2), c, d),
            CatalogEvent(f3, "soccer", "E0", LocalDate.of(2024, 1, 10), a, c),
            CatalogEvent(f4, "soccer", "E0", LocalDate.of(2024, 1, 11), b, d),
        ).forEach { assertTrue(registry.registerEvent(it) is CatalogResult.Ok) }
        return registry
    }

    private fun history(currentResult: MatchResult? = null): FakeHistory = FakeHistory(
        seasonFixtures = mapOf("2024" to listOf(f1, f2, f3, f4)),
        kickoffs = mapOf(f1 to jan1, f2 to jan2, f3 to jan10, f4 to jan11),
        results = mapOf(
            f1 to MatchResult(f1, ResultStatus.FINISHED, 1, 0),
            f2 to MatchResult(f2, ResultStatus.FINISHED, 1, 1),
            f3 to (currentResult ?: MatchResult(f3, ResultStatus.FINISHED, 1, 0)),
            f4 to MatchResult(f4, ResultStatus.FINISHED, 1, 0),
        ),
    )

    private fun expectedHome(home: BigDecimal, away: BigDecimal): BigDecimal {
        val exponent = home.add(params.eloHomeAdvantage).subtract(away).toDouble() / 400.0
        val value = 1.0 / (1.0 + Math.pow(10.0, -exponent))
        return BigDecimal.valueOf(value).setScale(12, RoundingMode.HALF_UP)
    }

    private fun assertDecimal(expected: BigDecimal, actual: BigDecimal) {
        assertEquals(0, expected.compareTo(actual), "ожидалось $expected, получено $actual")
    }

    @Test
    fun `фичи считают Elo форму и отдых только по известным прошлым матчам`() {
        val source = ArchiveFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val asOf = Instant.parse("2024-01-09T12:00:00Z")
        val features = source.features(f3, asOf)
        assertNotNull(features)
        features!!

        var eloA = BigDecimal("1500")
        var eloB = BigDecimal("1500")
        var eloC = BigDecimal("1500")
        var eloD = BigDecimal("1500")
        val exp1 = expectedHome(eloA, eloB)
        eloA = eloA.add(BigDecimal("20").multiply(BigDecimal.ONE.subtract(exp1)))
        eloB = eloB.add(BigDecimal("20").multiply(BigDecimal.ZERO.subtract(BigDecimal.ONE.subtract(exp1))))
        val exp2 = expectedHome(eloC, eloD)
        val half = BigDecimal("0.5")
        eloC = eloC.add(BigDecimal("20").multiply(half.subtract(exp2)))
        eloD = eloD.add(BigDecimal("20").multiply(half.subtract(BigDecimal.ONE.subtract(exp2))))

        assertDecimal(eloA, features.home.elo)
        assertDecimal(eloC, features.away.elo)
        assertDecimal(BigDecimal("1"), features.home.form!!)
        assertDecimal(BigDecimal("0.333333333333"), features.away.form!!)
        assertEquals(9, features.home.restDays)
        assertEquals(8, features.away.restDays)
        assertEquals(a, features.homeTeamId)
        assertEquals(c, features.awayTeamId)
        assertEquals(asOf, features.asOf)
    }

    @Test
    fun `результат текущего и будущего матча не попадает в фичи даже при позднем asOf`() {
        val source = ArchiveFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val early = source.features(f3, Instant.parse("2024-01-09T12:00:00Z"))!!
        val late = source.features(f3, Instant.parse("2024-01-20T12:00:00Z"))!!
        assertEquals(early.home, late.home)
        assertEquals(early.away, late.away)
        assertEquals(early.homeTeamId, late.homeTeamId)
        assertEquals(early.awayTeamId, late.awayTeamId)
    }

    @Test
    fun `фичи детерминированы и fail closed без истории или идентичности`() {
        val source = ArchiveFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val asOf = Instant.parse("2024-01-09T12:00:00Z")
        assertEquals(source.features(f3, asOf), source.features(f3, asOf))
        assertNull(source.features(unknown, asOf))
        assertNull(source.features(f1, Instant.parse("2024-01-01T00:00:00Z")))
        // событие f1 в каталоге есть, но на момент до него истории нет -> null
        assertNull(source.features(f1, Instant.parse("2024-01-01T14:00:00Z")))
        // неизвестный FixtureId
        assertNull(source.features(FixtureId("missing"), asOf))
    }

    @Test
    fun `скользящее состояние совпадает со свежим пересчётом при прямом и обратном порядке запросов`() {
        val shared = ArchiveFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
        val queries = listOf(
            f1 to Instant.parse("2024-01-01T12:00:00Z"),
            f2 to Instant.parse("2024-01-02T12:00:00Z"),
            f3 to Instant.parse("2024-01-10T12:00:00Z"),
            f4 to Instant.parse("2024-01-11T12:00:00Z"),
            f3 to Instant.parse("2024-01-09T12:00:00Z"),
            f1 to Instant.parse("2024-01-01T12:00:00Z"),
        )
        queries.forEach { (fixtureId, asOf) ->
            val expected = ArchiveFeatureSource(history(), registry(), params, settlementOffsetHours = 48)
                .features(fixtureId, asOf)
            assertEquals(expected, shared.features(fixtureId, asOf), "fixture=$fixtureId asOf=$asOf")
        }
    }
}

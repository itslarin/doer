package com.example.doer.strategy.soccer

import com.example.doer.shared.Assessment

import com.example.doer.strategy.soccer.internal.application.TotalsPoissonStrategy
import com.example.doer.strategy.soccer.internal.application.StubStrategy

import com.example.doer.strategy.StrategyDescriptor

import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.Quote
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import com.example.doer.shared.TeamId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import kotlin.math.exp

class TotalsPoissonStrategyTest {
    private val fixture = FixtureId("f1")
    private val asOf = Instant.parse("2024-08-01T12:00:00Z")
    private val kickoff = Instant.parse("2024-08-04T12:00:00Z")
    private val account = AccountId("acc-1")
    private val bookmaker = BookmakerId("MARKET_AVG")

    private fun config(
        minEdge: String = "0.05",
        quoteBookmaker: BookmakerId = bookmaker,
    ) = TotalsPoissonStrategyConfig(
        accountId = account,
        descriptor = StrategyDescriptor(
            TotalsPoissonStrategyConfig.TOTALS_NAME,
            "v1",
            producesEvidence = true,
        ),
        params = TotalsPoissonStrategyParams(
            windowMatches = 10,
            smoothingMatches = BigDecimal("1"),
            homeFactor = BigDecimal("1.10"),
            minEdge = BigDecimal(minEdge),
            quoteBookmaker = quoteBookmaker,
        ),
    )

    private fun featuresSource(available: Boolean = true) = TotalsFeatureSource { fid, instant ->
        if (!available) return@TotalsFeatureSource null
        TotalsFeatures(
            fixtureId = fid,
            asOf = instant,
            homeTeamId = TeamId("home"),
            awayTeamId = TeamId("away"),
            home = TeamTotalsFeatures(matches = 2, goalsFor = 3, goalsAgainst = 1),
            away = TeamTotalsFeatures(matches = 2, goalsFor = 2, goalsAgainst = 2),
            leagueAverageGoals = BigDecimal("2.5"),
        )
    }

    private fun quote(
        selection: Selection,
        odds: String,
        bookmakerId: BookmakerId = bookmaker,
        market: Market = Market.OU_2_5,
        snapshot: Snapshot = Snapshot.PREMATCH,
        at: Instant = asOf,
    ) = Quote(
        bookmakerId = bookmakerId,
        fixtureId = fixture,
        market = market,
        selection = selection,
        snapshot = snapshot,
        odds = BigDecimal(odds),
        kickoff = kickoff,
        asOf = at,
        asOfKnown = true,
    )

    private fun fullOu25(over: String = "3.50", under: String = "1.50") = listOf(
        quote(Selection.OVER, over),
        quote(Selection.UNDER, under),
    )

    private fun expectedProbabilities(config: TotalsPoissonStrategyConfig): Pair<BigDecimal, BigDecimal> {
        val f = featuresSource().features(fixture, asOf)!!
        val base = f.leagueAverageGoals.toDouble() / 2.0
        val k = config.params.smoothingMatches.toDouble()
        fun rate(goals: Int, matches: Int): Double = ((goals + k * base) / (matches + k)) / base
        val lambdaTotal =
            base * rate(f.home.goalsFor, f.home.matches) * rate(f.away.goalsAgainst, f.away.matches) *
                config.params.homeFactor.toDouble() +
                base * rate(f.away.goalsFor, f.away.matches) * rate(f.home.goalsAgainst, f.home.matches)
        val under = BigDecimal.valueOf(
            exp(-lambdaTotal) * (1.0 + lambdaTotal + lambdaTotal * lambdaTotal / 2.0),
        ).setScale(12, RoundingMode.HALF_UP)
        val over = BigDecimal.ONE.subtract(under).setScale(12, RoundingMode.HALF_UP)
        return over to under
    }

    @Test
    fun `полный рынок OU 2 5 и край выше порога дают Assessment с ожидаемой формулой`() {
        val cfg = config()
        val strategy = TotalsPoissonStrategy(featuresSource(), cfg)
        val assessment = strategy.assess(fixture, fullOu25(), asOf)
        assertNotNull(assessment)
        assessment!!
        val (pOver, pUnder) = expectedProbabilities(cfg)
        assertEquals(0, BigDecimal.ONE.compareTo(pOver.add(pUnder)))
        assertTrue(assessment.fairProb > BigDecimal.ZERO && assessment.fairProb < BigDecimal.ONE)
        assertEquals(Selection.OVER, assessment.selection)
        assertEquals(0, pOver.compareTo(assessment.fairProb))
        val expectedEdge = assessment.fairProb.multiply(BigDecimal("3.50"))
            .subtract(BigDecimal.ONE).setScale(12, RoundingMode.HALF_UP)
        assertEquals(0, expectedEdge.compareTo(assessment.edge))
        assertTrue(assessment.edge >= cfg.params.minEdge)
        assertTrue(strategy.descriptor.producesEvidence)
        assertEquals(TotalsPoissonStrategyConfig.TOTALS_NAME, strategy.descriptor.name)
        assertEquals("v1", strategy.descriptor.version)
    }

    @Test
    fun `выбирается исход с максимальным edge а не первый по списку`() {
        val strategy = TotalsPoissonStrategy(featuresSource(), config())
        val assessment = strategy.assess(
            fixture,
            fullOu25(over = "1.50", under = "2.00"),
            asOf,
        )!!
        assertEquals(Selection.UNDER, assessment.selection)
        val expectedEdge = assessment.fairProb.multiply(BigDecimal("2.00"))
            .subtract(BigDecimal.ONE).setScale(12, RoundingMode.HALF_UP)
        assertEquals(0, expectedEdge.compareTo(assessment.edge))
    }

    @Test
    fun `нет полного рынка фич других букмекеров или края - null`() {
        val strategy = TotalsPoissonStrategy(featuresSource(), config())
        assertNull(strategy.assess(fixture, emptyList(), asOf))
        assertNull(strategy.assess(fixture, listOf(quote(Selection.OVER, "3.50")), asOf))
        assertNull(strategy.assess(fixture, fullOu25(over = "1.10", under = "1.10"), asOf))
        assertNull(
            TotalsPoissonStrategy(featuresSource(available = false), config())
                .assess(fixture, fullOu25(), asOf),
        )
        assertNull(TotalsPoissonStrategy(featuresSource(), config(minEdge = "0.95")).assess(fixture, fullOu25(), asOf))
        assertNull(
            strategy.assess(
                fixture,
                listOf(
                    quote(Selection.OVER, "9.00", bookmakerId = BookmakerId("OTHER")),
                    quote(Selection.UNDER, "9.00", bookmakerId = BookmakerId("OTHER")),
                ),
                asOf,
            ),
        )
        assertNull(
            strategy.assess(
                fixture,
                listOf(
                    quote(Selection.HOME, "3.00", market = Market.X1X2),
                    quote(Selection.DRAW, "3.00", market = Market.X1X2),
                    quote(Selection.AWAY, "3.00", market = Market.X1X2),
                ),
                asOf,
            ),
        )
        assertNull(
            strategy.assess(
                fixture,
                listOf(
                    quote(Selection.OVER, "3.50", at = asOf.plusSeconds(1)),
                    quote(Selection.UNDER, "1.50", at = asOf.plusSeconds(1)),
                ),
                asOf,
            ),
        )
    }

    @Test
    fun `берётся последняя котировка выбранного букмекера по asOf и snapshot`() {
        val strategy = TotalsPoissonStrategy(featuresSource(), config(minEdge = "0"))
        val quotes = listOf(
            // Старая высокая котировка OVER не должна выбираться вместо новой.
            quote(Selection.OVER, "9.00", at = asOf.minusSeconds(3600)),
            quote(Selection.OVER, "1.50", at = asOf),
            quote(Selection.UNDER, "2.00", at = asOf),
            quote(
                Selection.OVER,
                "8.00",
                snapshot = Snapshot.CLOSING,
                at = asOf.minusSeconds(10),
            ),
        )
        val assessment = strategy.assess(fixture, quotes, asOf)!!
        assertEquals(Selection.UNDER, assessment.selection)
        assertEquals(0, assessment.fairProb.multiply(BigDecimal("2.00")).subtract(BigDecimal.ONE)
            .setScale(12, RoundingMode.HALF_UP).compareTo(assessment.edge))
    }

    @Test
    fun `заглушка остаётся недоказательной`() {
        assertTrue(TotalsPoissonStrategy(featuresSource(), config()).descriptor.producesEvidence)
        assertFalse(StubStrategy().descriptor.producesEvidence)
    }
}

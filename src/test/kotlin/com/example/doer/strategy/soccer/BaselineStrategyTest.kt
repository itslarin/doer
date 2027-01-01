package com.example.doer.strategy.soccer

import com.example.doer.shared.Assessment

import com.example.doer.strategy.soccer.internal.application.BaselineStrategy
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
import java.time.Instant

class BaselineStrategyTest {
    private val fixture = FixtureId("f1")
    private val asOf = Instant.parse("2024-08-01T12:00:00Z")
    private val kickoff = Instant.parse("2024-08-04T12:00:00Z")
    private val account = AccountId("acc-1")
    private val bookmaker = BookmakerId("MARKET_AVG")

    private fun config(
        minEdge: String = "0.05",
        quoteBookmaker: BookmakerId = bookmaker,
    ) = BaselineStrategyConfig(
        accountId = account,
        descriptor = StrategyDescriptor("baseline-elo-form", "v1", producesEvidence = true),
        params = BaselineStrategyParams(
            eloInitialRating = BigDecimal("1500"),
            eloKFactor = BigDecimal("20"),
            eloHomeAdvantage = BigDecimal("60"),
            formWindow = 5,
            formWeight = BigDecimal("0"),
            restDaysCap = 7,
            restWeight = BigDecimal("0"),
            drawProbability = BigDecimal("0.25"),
            minEdge = BigDecimal(minEdge),
            quoteBookmaker = quoteBookmaker,
        ),
    )

    private fun featuresSource(available: Boolean = true) = FeatureSource { fid, instant ->
        if (!available) return@FeatureSource null
        FixtureFeatures(
            fixtureId = fid,
            asOf = instant,
            homeTeamId = TeamId("home"),
            awayTeamId = TeamId("away"),
            home = TeamFeatures(BigDecimal("1500"), BigDecimal("0.5"), null),
            away = TeamFeatures(BigDecimal("1500"), BigDecimal("0.5"), null),
        )
    }

    private fun quote(
        selection: Selection,
        odds: String,
        bookmakerId: BookmakerId = bookmaker,
        market: Market = Market.X1X2,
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

    private fun fullX1x2(home: String = "3.00", draw: String = "4.00", away: String = "3.50") =
        listOf(
            quote(Selection.HOME, home),
            quote(Selection.DRAW, draw),
            quote(Selection.AWAY, away),
        )

    @Test
    fun `полный рынок и край выше порога дает Assessment выбранного исхода`() {
        val strategy = BaselineStrategy(featuresSource(), config())
        val assessment = strategy.assess(fixture, fullX1x2(), asOf)
        assertNotNull(assessment)
        assessment!!
        assertEquals(fixture, assessment.fixtureId)
        assertEquals(Selection.HOME, assessment.selection)
        assertTrue(assessment.fairProb > BigDecimal.ZERO && assessment.fairProb < BigDecimal.ONE)
        assertEquals(0, assessment.edge.compareTo(assessment.fairProb.multiply(BigDecimal("3.00")).subtract(BigDecimal.ONE).setScale(12, java.math.RoundingMode.HALF_UP)))
        assertTrue(assessment.edge >= BigDecimal("0.05"))
        assertTrue(strategy.descriptor.producesEvidence)
        assertEquals("v1", strategy.descriptor.version)
    }

    @Test
    fun `выбирается исход с максимальным edge а не первый по списку`() {
        val strategy = BaselineStrategy(featuresSource(), config())
        val assessment = strategy.assess(
            fixture,
            fullX1x2(home = "2.00", draw = "5.00", away = "2.00"),
            asOf,
        )!!
        assertEquals(Selection.DRAW, assessment.selection)
        val expectedEdge = assessment.fairProb.multiply(BigDecimal("5.00")).subtract(BigDecimal.ONE)
            .setScale(12, java.math.RoundingMode.HALF_UP)
        assertEquals(0, assessment.edge.compareTo(expectedEdge))
    }

    @Test
    fun `без полного рынка фич или при крае ниже порога - null`() {
        val strategy = BaselineStrategy(featuresSource(), config())
        assertNull(strategy.assess(fixture, emptyList(), asOf))
        assertEquals(
            null,
            strategy.assess(fixture, listOf(quote(Selection.HOME, "3.00"), quote(Selection.DRAW, "4.00")), asOf),
        )
        assertNull(strategy.assess(fixture, fullX1x2(home = "1.10", draw = "1.10", away = "1.10"), asOf))
        assertNull(BaselineStrategy(featuresSource(available = false), config()).assess(fixture, fullX1x2(), asOf))
        assertNull(BaselineStrategy(featuresSource(), config(minEdge = "0.95")).assess(fixture, fullX1x2(), asOf))
    }

    @Test
    fun `учитываются только котировки выбранного букмекера и только 1X2`() {
        val strategy = BaselineStrategy(featuresSource(), config())
        assertNull(
            strategy.assess(
                fixture,
                listOf(
                    quote(Selection.HOME, "9.00", bookmakerId = BookmakerId("OTHER")),
                    quote(Selection.DRAW, "9.00", bookmakerId = BookmakerId("OTHER")),
                    quote(Selection.AWAY, "9.00", bookmakerId = BookmakerId("OTHER")),
                ),
                asOf,
            ),
        )
        val ouOnly = listOf(
            quote(Selection.OVER, "3.00", market = Market.OU_2_5),
            quote(Selection.UNDER, "3.00", market = Market.OU_2_5),
        )
        assertNull(strategy.assess(fixture, ouOnly, asOf))
    }

    @Test
    fun `оборотная совместимость producesEvidence - заглушка false, baseline true`() {
        assertTrue(BaselineStrategy(featuresSource(), config()).descriptor.producesEvidence)
        assertFalse(StubStrategy().descriptor.producesEvidence)
        assertFalse(StubStrategy().descriptor.producesEvidence)
    }
}

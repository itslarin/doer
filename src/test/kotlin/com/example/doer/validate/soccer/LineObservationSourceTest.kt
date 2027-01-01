package com.example.doer.validate.soccer

import com.example.doer.validate.internal.hypothesis.domain.Observation

import com.example.doer.validate.soccer.internal.application.LineObservationSource

import com.example.doer.feed.LineHistoryQuery
import com.example.doer.feed.LineMarket
import com.example.doer.feed.LineQuery
import com.example.doer.feed.MarketLine
import com.example.doer.feed.MarketLineBatchSource
import com.example.doer.feed.MarketLinePort
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.validate.hypothesis.HypothesisTestSupport
import com.example.doer.validate.soccer.internal.domain.LineDropObservationRule
import com.example.doer.validate.internal.hypothesis.application.LineMatch
import com.example.doer.validate.internal.hypothesis.application.LineMatchSource
import com.example.doer.validate.internal.hypothesis.domain.EvaluateHypothesis
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class LineObservationSourceTest {

    private val fixture = FixtureId("1549671")
    private val kickoff = Instant.parse("2026-01-01T12:00:00Z")
    private val openAt = Instant.parse("2026-01-01T10:00:00Z")
    private val h1At = Instant.parse("2026-01-01T11:00:00Z")
    private val closeAt = Instant.parse("2026-01-01T11:45:00Z")
    private val parameters = mapOf(
        "market" to "X1X2",
        "side" to "away",
        "h1_min" to "1.30",
        "h1_max" to "1.40",
        "drop_min" to "0.03",
        "snapshot_h1_minutes_before_kickoff" to "60",
        "odds_min_exclusive" to "1",
        "overround_min_exclusive" to "0.95",
        "overround_max_exclusive" to "1.15",
        "epsilon" to "1e-9",
        "stake" to "1",
    )
    private val protocol = HypothesisTestSupport.protocol().copy(
        rule = HypothesisRule("line drop away", parameters),
    )

    private fun line(
        at: Instant,
        away: String,
        bookmaker: String = "BET365",
    ) = MarketLine(
        fixtureId = fixture,
        bookmakerId = BookmakerId(bookmaker),
        market = LineMarket.X1X2,
        at = at,
        odds = mapOf(
            Selection.HOME to BigDecimal("5.50"),
            Selection.DRAW to BigDecimal("8.00"),
            Selection.AWAY to BigDecimal(away),
        ),
    )

    private val lines = mapOf(
        fixture to listOf(
            line(openAt, "1.40"),
            line(h1At, "1.35"),
            line(closeAt, "1.36"),
            line(openAt, "1.40", "PINNACLE"),
            line(h1At, "1.38", "PINNACLE"),
            line(closeAt, "1.38", "PINNACLE"),
        ),
    )

    private class FakeLinePort(
        private val lines: Map<FixtureId, List<MarketLine>>,
    ) : MarketLinePort {
        val historyQueries = mutableListOf<LineHistoryQuery>()

        override fun latest(query: LineQuery): List<MarketLine> = error("latest не должен вызываться")

        override fun history(query: LineHistoryQuery): List<MarketLine> {
            historyQueries += query
            return lines[query.fixtureId].orEmpty()
                .filter { it.market == query.market && !it.at.isBefore(query.from) && !it.at.isAfter(query.to) }
                .sortedBy { it.at }
        }
    }

    private class BatchLinePort(
        private val lines: Map<FixtureId, List<MarketLine>>,
    ) : MarketLinePort, MarketLineBatchSource {
        val historyQueries = mutableListOf<LineHistoryQuery>()
        val batchCalls = mutableListOf<Collection<FixtureId>>()

        override fun latest(query: LineQuery): List<MarketLine> = error("latest не должен вызываться")

        override fun history(query: LineHistoryQuery): List<MarketLine> {
            historyQueries += query
            return emptyList()
        }

        override fun historyBatch(
            fixtureIds: Collection<FixtureId>,
            market: LineMarket,
            from: Instant,
            to: Instant,
            line: BigDecimal?,
        ): Map<FixtureId, List<MarketLine>> {
            batchCalls += fixtureIds
            return fixtureIds.associateWith { id ->
                lines[id].orEmpty().filter {
                    it.market == market && !it.at.isBefore(from) && !it.at.isAfter(to) &&
                        (line == null || it.line?.compareTo(line) == 0)
                }
            }
        }
    }

    private fun match(homeGoals: Int? = 1, awayGoals: Int? = 2) = LineMatch(
        fixtureId = fixture,
        kickoff = kickoff,
        season = "2526",
        tournament = "E0",
        league = "E0",
        homeGoals = homeGoals,
        awayGoals = awayGoals,
    )

    private fun source(
        port: FakeLinePort = FakeLinePort(lines),
        matchList: List<LineMatch> = listOf(match()),
    ) = LineObservationSource(
        linePort = port,
        matchSource = LineMatchSource { matchList },
        rule = LineDropObservationRule(),
    )

    @Test
    fun `MarketLine превращается в Observation с исходом PnL и закрывающими котировками`() {
        val port = FakeLinePort(lines)
        val batch = source(port).observations(protocol)

        val query = port.historyQueries.single()
        assertEquals(fixture, query.fixtureId)
        assertEquals(LineMarket.X1X2, query.market)
        assertEquals(Instant.EPOCH, query.from)
        assertEquals(kickoff, query.to)

        val observation = batch.observations.single()
        assertEquals(fixture.value, observation.eventId)
        assertEquals("2526", observation.season)
        assertEquals("E0", observation.tournament)
        assertEquals("E0", observation.league)
        assertEquals(Market.X1X2, observation.market)
        assertEquals(Selection.AWAY, observation.selection)
        assertEquals(0, BigDecimal("1.35").compareTo(observation.odds))
        assertEquals(0, BigDecimal.ONE.compareTo(observation.stake))
        assertEquals(0, BigDecimal("0.35").compareTo(observation.pnl))
        assertTrue(observation.accepted)
        assertTrue(observation.settled)
        assertEquals(true, observation.won)
        assertEquals(Selection.AWAY, observation.marketOutcome)
        assertNotNull(observation.closingOdds)
        assertEquals(0, BigDecimal("1.36").compareTo(observation.closingOdds!!.getValue(Selection.AWAY)))
        assertNull(observation.strategyProbability)

        assertEquals(2, batch.comparator!!.size)
        val (inSample, outOfSample) = EvaluateHypothesis.partition(protocol.split, batch.observations)
        assertTrue(inSample.isEmpty())
        assertEquals(1, outOfSample.size)
        assertTrue(batch.sourceVersion.startsWith("line-observation-v1:rule=line-drop-v1:market=X1X2"))
        assertEquals(batch.sourceVersion, source(port).observations(protocol).sourceVersion)
    }

    @Test
    fun `батч-порт используется одним запросом вместо history на каждый матч`() {
        val port = BatchLinePort(lines)
        val source = LineObservationSource(
            linePort = port,
            matchSource = LineMatchSource { listOf(match()) },
            rule = LineDropObservationRule(),
        )
        val batch = source.observations(protocol)
        assertEquals(1, port.batchCalls.size)
        assertTrue(port.historyQueries.isEmpty())
        assertEquals(1, batch.observations.size)
        assertEquals(2, batch.comparator!!.size)
        assertEquals(0, BigDecimal("0.35").compareTo(batch.observations.single().pnl))
    }

    @Test
    fun `без результата матча наблюдение не рассчитано, а ошибки вычислений не подменяются`() {
        val observation = source(matchList = listOf(match(homeGoals = null, awayGoals = null)))
            .observations(protocol)
            .observations
            .single()
        assertFalse(observation.settled)
        assertNull(observation.won)
        assertNull(observation.marketOutcome)
        assertEquals(0, BigDecimal.ZERO.compareTo(observation.pnl))
        assertEquals(0, BigDecimal("1.35").compareTo(observation.odds))
    }
}

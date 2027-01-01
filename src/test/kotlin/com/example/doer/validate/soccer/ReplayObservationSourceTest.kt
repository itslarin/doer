package com.example.doer.validate.soccer

import com.example.doer.validate.soccer.internal.application.ReplayObservationSource
import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.shared.Selection
import com.example.doer.validate.ValidateFixtures
import com.example.doer.validate.internal.application.ReplayRunRequest
import com.example.doer.validate.internal.application.ReplayRunSource
import com.example.doer.validate.hypothesis.HypothesisTestSupport
import com.example.doer.validate.internal.hypothesis.domain.EvaluateHypothesis
import com.example.doer.validate.internal.hypothesis.domain.SplitDimension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class ReplayObservationSourceTest {

    private val report2425 = ValidateFixtures.report(
        season = "2425",
        league = "E0",
        producesEvidence = true,
        ValidateFixtures.bet(
            fixtureId = "f1",
            season = "2425",
            outcome = BetOutcome.WON,
            profit = "10.00",
            strategyProbability = "0.6000000000",
            marketOutcome = Selection.HOME,
        ),
        ValidateFixtures.bet(
            fixtureId = "f2",
            season = "2425",
            selection = Selection.DRAW,
            outcome = BetOutcome.LOST,
            profit = "-10.00",
            strategyProbability = "0.2500000000",
            marketOutcome = Selection.HOME,
        ),
    )

    private val report2526 = ValidateFixtures.report(
        season = "2526",
        league = "E0",
        producesEvidence = true,
        ValidateFixtures.bet(
            fixtureId = "f3",
            season = "2526",
            selection = Selection.AWAY,
            oddsTaken = "4.20",
            outcome = BetOutcome.WON,
            profit = "15.00",
            strategyProbability = "0.3000000000",
            marketOutcome = Selection.AWAY,
        ),
        ValidateFixtures.bet(
            fixtureId = "f4",
            season = "2526",
            outcome = BetOutcome.PENDING,
            profit = "0.00",
            closingOdds = null,
            strategyProbability = null,
            marketOutcome = null,
        ),
        ValidateFixtures.bet(
            fixtureId = "f5",
            season = "2526",
            outcome = BetOutcome.VOID,
            profit = "0.00",
            strategyProbability = "0.5000000000",
            marketOutcome = null,
        ),
    )

    private fun source(
        requests: MutableList<ReplayRunRequest> = mutableListOf(),
        lookbackHours: Int = 72,
        settlementOffsetHours: Int = 48,
    ): ReplayObservationSource {
        val replay = ReplayRunSource { request ->
            requests += request
            when (request.season) {
                "2425" -> report2425
                "2526" -> report2526
                else -> error("неожиданный сезон ${request.season}")
            }
        }
        return ReplayObservationSource(replay, lookbackHours, settlementOffsetHours)
    }

    @Test
    fun `ставки replay превращаются в наблюдения, in и out не пересекаются, число ставок совпадает`() {
        val requests = mutableListOf<ReplayRunRequest>()
        val protocol = HypothesisTestSupport.protocol()
        val batch = source(requests).observations(protocol)

        assertNull(batch.comparator)
        assertEquals(5, batch.observations.size)
        assertEquals(report2425.bets.size + report2526.bets.size, batch.observations.size)
        assertEquals(setOf("f1", "f2", "f3", "f4", "f5"), batch.observations.map { it.eventId }.toSet())
        assertEquals(listOf("2425", "2526"), requests.map { it.season })
        requests.forEach { request ->
            assertEquals(72, request.lookbackHours)
            assertEquals(48, request.settlementOffsetHours)
            assertEquals(listOf(request.season), request.seasons)
        }

        val (inObs, outObs) = EvaluateHypothesis.partition(protocol.split, batch.observations)
        assertEquals(listOf("f1", "f2"), inObs.map { it.eventId }.sorted())
        assertEquals(listOf("f3", "f4", "f5"), outObs.map { it.eventId }.sorted())
        assertTrue(inObs.map { it.eventId }.toSet().intersect(outObs.map { it.eventId }.toSet()).isEmpty())

        val won = batch.observations.single { it.eventId == "f1" }
        assertEquals("2425", won.season)
        assertEquals("E0", won.league)
        assertEquals("E0", won.tournament)
        assertEquals(Selection.HOME, won.selection)
        assertTrue(won.accepted)
        assertTrue(won.settled)
        assertEquals(true, won.won)
        assertEquals(Selection.HOME, won.marketOutcome)
        assertEquals(0, BigDecimal("2.20").compareTo(won.odds))
        assertEquals(0, BigDecimal("100.00").compareTo(won.stake))
        assertEquals(0, BigDecimal("10.00").compareTo(won.pnl))
        assertEquals(ValidateFixtures.closingX1x2, won.closingOdds)
        assertEquals(0, BigDecimal("0.6000000000").compareTo(won.strategyProbability!!))

        val lost = batch.observations.single { it.eventId == "f2" }
        assertEquals(Selection.DRAW, lost.selection)
        assertTrue(lost.settled)
        assertEquals(false, lost.won)
        assertEquals(Selection.HOME, lost.marketOutcome)
        assertEquals(0, BigDecimal("-10.00").compareTo(lost.pnl))

        val pending = batch.observations.single { it.eventId == "f4" }
        assertTrue(pending.accepted)
        assertFalse(pending.settled)
        assertNull(pending.won)
        assertNull(pending.closingOdds)
        assertEquals(0, BigDecimal.ZERO.compareTo(pending.pnl))

        val void = batch.observations.single { it.eventId == "f5" }
        assertTrue(void.accepted)
        assertTrue(void.settled)
        assertNull(void.won)
        assertNull(void.marketOutcome)
        assertEquals(0, BigDecimal.ZERO.compareTo(void.pnl))
    }

    @Test
    fun `селектор лиги и турниров фильтрует наблюдения, версия источника детерминирована`() {
        val base = HypothesisTestSupport.protocol()
        val filtered = base.copy(dataset = base.dataset.copy(league = "E1"))
        assertTrue(source().observations(filtered).observations.isEmpty())

        val tournamentFiltered = base.copy(dataset = base.dataset.copy(tournaments = listOf("XX")))
        assertTrue(source().observations(tournamentFiltered).observations.isEmpty())

        val kept = base.copy(dataset = base.dataset.copy(tournaments = listOf("E0")))
        val first = source().observations(kept)
        val second = source().observations(kept)
        assertEquals(5, first.observations.size)
        assertEquals(5, second.observations.size)
        assertEquals(first.sourceVersion, second.sourceVersion)
        assertTrue(first.sourceVersion.contains("seasons=2425,2526"), first.sourceVersion)
        assertTrue(first.sourceVersion.contains("lookback=72"), first.sourceVersion)
        assertTrue(first.sourceVersion.contains("offset=48"), first.sourceVersion)
    }

    @Test
    fun `без сезонов в селекторе и tournament split источник отказывает`() {
        val protocol = HypothesisTestSupport.protocol(
            dimension = SplitDimension.TOURNAMENT,
            inSample = listOf("E0"),
            outOfSample = listOf("E1"),
            datasetSeasons = emptyList(),
        )
        val error = assertThrows(IllegalArgumentException::class.java) {
            source().observations(protocol)
        }
        assertTrue(error.message!!.contains("не задаёт сезоны"), error.message)
    }

    @Test
    fun `lookback и offset по умолчанию 72 и 48, отрицательные значения отвергаются`() {
        val requests = mutableListOf<ReplayRunRequest>()
        source(requests).observations(HypothesisTestSupport.protocol())
        assertEquals(setOf(72), requests.map { it.lookbackHours }.toSet())
        assertEquals(setOf(48), requests.map { it.settlementOffsetHours }.toSet())
        assertThrows(IllegalArgumentException::class.java) {
            ReplayObservationSource(ReplayRunSource { report2425 }, lookbackHours = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReplayObservationSource(ReplayRunSource { report2425 }, settlementOffsetHours = -1)
        }
    }
}

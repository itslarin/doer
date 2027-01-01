package com.example.doer.report.internal.domain

import com.example.doer.report.ReportPeriod
import com.example.doer.report.StrategyDecision
import com.example.doer.report.TrackRecordCounts
import com.example.doer.report.TrackRecordOutcome
import com.example.doer.report.TrackRecordRecord
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.SourceId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class TrackRecordAggregatorTest {
    private val accountA = AccountId("acc-a")
    private val accountB = AccountId("acc-b")
    private val source1 = SourceId("S1")
    private val source2 = SourceId("S2")
    private val period = ReportPeriod(
        Instant.parse("2025-12-01T00:00:00Z"),
        Instant.parse("2026-01-01T00:00:00Z"),
    )

    private fun record(
        id: String,
        accountId: AccountId = accountA,
        sourceId: SourceId = source1,
        version: String = "v1",
        outcome: TrackRecordOutcome,
        decision: StrategyDecision = StrategyDecision.COMPOSED,
        turnover: String = "0",
        pnl: String = "0",
        at: String = "2025-12-10T00:00:00Z",
    ) = TrackRecordRecord(
        recordId = id,
        accountId = accountId,
        sourceId = sourceId,
        strategyVersion = version,
        recommendationId = "rec-$id",
        recordedAt = Instant.parse(at),
        outcome = outcome,
        strategyDecision = decision,
        turnover = Money.of(turnover),
        realizedPnl = Money.of(pnl),
    )

    @Test
    fun `источник и стратегия считаются раздельно по счёту и версии`() {
        val records = listOf(
            record("r1", outcome = TrackRecordOutcome.WON, turnover = "100", pnl = "50"),
            record("r2", outcome = TrackRecordOutcome.LOST, decision = StrategyDecision.REFUSED),
            record("r3", sourceId = source2, outcome = TrackRecordOutcome.LOST, turnover = "50", pnl = "-50"),
            record("r4", sourceId = source2, outcome = TrackRecordOutcome.NOT_ACTIONABLE, decision = StrategyDecision.NOT_APPLICABLE),
            record("r5", version = "v2", outcome = TrackRecordOutcome.UNRESOLVED, turnover = "20", pnl = "0"),
            record("r6", accountId = accountB, outcome = TrackRecordOutcome.LOST, turnover = "999", pnl = "-999"),
            record("r7", outcome = TrackRecordOutcome.WON, at = "2026-01-01T00:00:00Z", turnover = "1", pnl = "1"),
        )
        val result = TrackRecordAggregator.aggregate(accountA, records, period)

        assertEquals(listOf(source1, source2), result.sources.map { it.sourceId })
        val s1 = result.sources.single { it.sourceId == source1 }
        assertEquals(TrackRecordCounts(won = 1, lost = 1, unresolved = 1), s1.counts)
        assertEquals(3, s1.total)
        val s2 = result.sources.single { it.sourceId == source2 }
        assertEquals(TrackRecordCounts(lost = 1, notActionable = 1), s2.counts)
        assertEquals(2, s2.total)

        assertEquals(listOf("v1", "v2"), result.strategies.map { it.strategyVersion })
        val v1 = result.strategies.single { it.strategyVersion == "v1" }
        assertEquals(4, v1.recommendations)
        assertEquals(2, v1.composed)
        assertEquals(1, v1.refused)
        assertEquals(TrackRecordCounts(won = 1, lost = 1), v1.counts)
        assertEquals(0, BigDecimal("150").compareTo(v1.turnover.units))
        assertEquals(0, BigDecimal("0").compareTo(v1.realizedPnl.units))
        assertEquals(0, BigDecimal.ZERO.compareTo(v1.roi))
        val v2 = result.strategies.single { it.strategyVersion == "v2" }
        assertEquals(1, v2.recommendations)
        assertEquals(1, v2.composed)
        assertEquals(0, v2.refused)
        assertEquals(TrackRecordCounts(unresolved = 1), v2.counts)
        assertEquals(0, BigDecimal("20").compareTo(v2.turnover.units))
        assertEquals(0, BigDecimal.ZERO.compareTo(v2.roi))
    }

    @Test
    fun `отказ композиции не портит источник и не считается убытком стратегии`() {
        val records = listOf(
            record("r1", outcome = TrackRecordOutcome.WON, decision = StrategyDecision.REFUSED),
        )
        val result = TrackRecordAggregator.aggregate(accountA, records, period)
        assertEquals(TrackRecordCounts(won = 1), result.sources.single().counts)
        val strategy = result.strategies.single()
        assertEquals(0, strategy.composed)
        assertEquals(1, strategy.refused)
        assertEquals(0, strategy.counts.total)
        assertEquals(0, BigDecimal.ZERO.compareTo(strategy.turnover.units))
        assertNull(strategy.roi)
    }

    @Test
    fun `без записей окна сводка track record пуста`() {
        val result = TrackRecordAggregator.aggregate(accountA, emptyList(), period)
        assertEquals(emptyList<Any>(), result.sources)
        assertEquals(emptyList<Any>(), result.strategies)
    }
}

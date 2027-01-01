package com.example.doer.report.internal.domain

import com.example.doer.report.ReportPeriod
import com.example.doer.report.SourceTrackRecordRow
import com.example.doer.report.StrategyDecision
import com.example.doer.report.StrategyTrackRecordRow
import com.example.doer.report.TrackRecordCounts
import com.example.doer.report.TrackRecordOutcome
import com.example.doer.report.TrackRecordRecord
import com.example.doer.report.TrackRecordReport
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Агрегация track record `Source`/`Strategy` в разрезе счёта и окна
 * (`REQ-REPORT-002`, `ADR-0028`).
 *
 * Источник считается по `outcome` всех своих записей: отказ композиции
 * (`REFUSED`) не считается убытком источника. Стратегия считается по
 * `strategyVersion`: `counts`, `turnover`, `realizedPnl`, `roi` — только по
 * `COMPOSED`; `REFUSED` и `NOT_APPLICABLE` в них не входят.
 */
object TrackRecordAggregator {
    private const val SCALE = 6
    private val ZERO = BigDecimal.ZERO

    fun aggregate(
        accountId: AccountId,
        records: List<TrackRecordRecord>,
        period: ReportPeriod,
    ): TrackRecordReport {
        val scoped = records.filter {
            it.accountId == accountId &&
                !it.recordedAt.isBefore(period.from) &&
                it.recordedAt.isBefore(period.to)
        }
        val sources = scoped
            .groupBy { it.sourceId }
            .map { (sourceId, rows) ->
                val counts = countsOf(rows.map { it.outcome })
                SourceTrackRecordRow(sourceId = sourceId, counts = counts, total = counts.total)
            }
            .sortedBy { it.sourceId.value }

        val strategies = scoped
            .groupBy { it.strategyVersion }
            .map { (version, rows) ->
                val composed = rows.filter { it.strategyDecision == StrategyDecision.COMPOSED }
                val refused = rows.count { it.strategyDecision == StrategyDecision.REFUSED }
                val counts = countsOf(composed.map { it.outcome })
                val turnover = composed.fold(ZERO) { acc, row -> acc.add(row.turnover.units) }
                val pnl = composed.fold(ZERO) { acc, row -> acc.add(row.realizedPnl.units) }
                val roi = if (turnover.signum() > 0) {
                    pnl.divide(turnover, SCALE, RoundingMode.HALF_UP)
                } else {
                    null
                }
                StrategyTrackRecordRow(
                    strategyVersion = version,
                    recommendations = rows.size,
                    composed = composed.size,
                    refused = refused,
                    counts = counts,
                    turnover = Money(turnover),
                    realizedPnl = Money(pnl),
                    roi = roi,
                )
            }
            .sortedBy { it.strategyVersion }

        return TrackRecordReport(sources = sources, strategies = strategies)
    }

    private fun countsOf(outcomes: List<TrackRecordOutcome>): TrackRecordCounts = TrackRecordCounts(
        won = outcomes.count { it == TrackRecordOutcome.WON },
        lost = outcomes.count { it == TrackRecordOutcome.LOST },
        notActionable = outcomes.count { it == TrackRecordOutcome.NOT_ACTIONABLE },
        unresolved = outcomes.count { it == TrackRecordOutcome.UNRESOLVED },
    )
}

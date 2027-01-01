package com.example.doer.validate.internal.application

import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.feed.soccer.ReplayReport
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Money
import com.example.doer.validate.internal.domain.ClusteredObservation
import com.example.doer.validate.internal.domain.ClusterBootstrap
import com.example.doer.validate.internal.domain.ClvAggregate
import com.example.doer.validate.internal.domain.ClvBet
import com.example.doer.validate.internal.domain.ClvCalculator
import com.example.doer.validate.internal.domain.LookbackSensitivityEntry
import com.example.doer.validate.internal.domain.MetricSummary
import com.example.doer.validate.internal.domain.OffsetSensitivityEntry
import com.example.doer.validate.internal.domain.SensitivityReport
import java.math.BigDecimal
import java.math.RoundingMode

/** Запрос отдельного replay-прогона чувствительности из сохранённого сырья (ADR-0024). */
data class ReplayRunRequest(
    val season: String,
    val lookbackHours: Int,
    val settlementOffsetHours: Int,
    val excludeMissingTimeFixtures: Boolean = false,
    /** Набор сезонов валидации; для одиночного прогона совпадает с [season]. */
    val seasons: List<String> = listOf(season),
)

/**
 * Источник replay-прогонов для чувствительности. Реализация обязана читать
 * сохранённое сырьё и применять [ReplayRunRequest] как PIT-параметры прогона.
 */
fun interface ReplayRunSource {
    fun run(request: ReplayRunRequest): ReplayReport
}

/** Метрики одного прогона: CLV обоими методами, ROI, P&L, pending-ставки. */
data class RunMetrics(
    val clvShin: MetricSummary,
    val clvProportional: MetricSummary,
    val roiNet: BigDecimal,
    val pnl: BigDecimal,
    val turnover: BigDecimal,
    val pendingBets: Int,
)

data class SensitivityOutcome(
    val report: SensitivityReport,
    val missingTimeFixtures: Int,
    val lookbackLeakSuspected: Boolean,
    val offsetLeakSuspected: Boolean,
    val missingTimeLeakSuspected: Boolean,
    val baseline: RunMetrics,
) {
    val leakSuspected: Boolean
        get() = lookbackLeakSuspected || offsetLeakSuspected || missingTimeLeakSuspected
}

/**
 * Чувствительность валидации к lookback и settlement offset (REQ-VALIDATE-004/005,
 * ADR-0024): отдельные replay-прогоны по сеткам 24/48/72/120 ч, при базовом значении
 * другого параметра; базовые 72/48 ч, консервативные 120 ч; общая базовая точка
 * `(72, 48)` переиспользуется. Признак `LEAK_SUSPECTED`: положительный край только
 * на коротком параметре, разный знак базового и консервативного значений, либо
 * различие знака при исключении матчей с `kickoff_time_missing`.
 */
class RunSensitivity(
    private val source: ReplayRunSource,
    private val seed: Long = 0,
    private val replicates: Int = 10_000,
    private val lookbackGrid: List<Int> = listOf(24, 48, 72, 120),
    private val offsetGrid: List<Int> = listOf(24, 48, 72, 120),
    private val baselineLookback: Int = 72,
    private val baselineOffset: Int = 48,
    private val conservativeHours: Int = 120,
    private val clvCalculator: ClvCalculator = ClvCalculator(),
) {
    private val bootstrap = ClusterBootstrap(seed = seed, replicates = replicates)

    init {
        require(replicates >= 1) { "replicates должен быть ≥ 1" }
        require(lookbackGrid.isNotEmpty() && lookbackGrid.all { it > 0 }) {
            "сетка lookback должна содержать положительные значения"
        }
        require(offsetGrid.isNotEmpty() && offsetGrid.all { it > 0 }) {
            "сетка offset должна содержать положительные значения"
        }
        require(baselineLookback in lookbackGrid) { "сетка lookback должна содержать базовое значение" }
        require(conservativeHours in lookbackGrid) { "сетка lookback должна содержать консервативное значение" }
        require(baselineOffset in offsetGrid) { "сетка offset должна содержать базовое значение" }
        require(conservativeHours in offsetGrid) { "сетка offset должна содержать консервативное значение" }
    }

    fun run(
        season: String,
        missingTimeFixtures: Set<FixtureId> = emptySet(),
    ): SensitivityOutcome = run(listOf(season), missingTimeFixtures)

    fun run(
        seasons: List<String>,
        missingTimeFixtures: Set<FixtureId> = emptySet(),
    ): SensitivityOutcome {
        require(seasons.isNotEmpty()) { "seasons не может быть пустым" }
        require(seasons.all { it.isNotBlank() }) { "seasons не может содержать пустые значения" }
        val firstSeason = seasons.first()
        val cache = HashMap<Pair<Int, Int>, RunMetrics>()

        fun request(
            lookback: Int,
            offset: Int,
            excludeMissingTimeFixtures: Boolean = false,
        ): ReplayRunRequest = ReplayRunRequest(
            season = firstSeason,
            lookbackHours = lookback,
            settlementOffsetHours = offset,
            excludeMissingTimeFixtures = excludeMissingTimeFixtures,
            seasons = seasons,
        )

        fun metricsFor(lookback: Int, offset: Int): RunMetrics =
            cache.getOrPut(lookback to offset) {
                metrics(source.run(request(lookback, offset)))
            }

        val lookbackMetrics = lookbackGrid.sorted().associateWith { hours ->
            metricsFor(hours, baselineOffset)
        }
        val offsetMetrics = offsetGrid.sorted().associateWith { hours ->
            metricsFor(baselineLookback, hours)
        }
        val baseline = metricsFor(baselineLookback, baselineOffset)

        val lookbackLeak = detectLookbackLeak(lookbackMetrics)
        val offsetLeak = detectOffsetLeak(offsetMetrics)

        val missingTimeLeak = if (missingTimeFixtures.isEmpty()) {
            false
        } else {
            val withoutMissing = metrics(
                source.run(request(baselineLookback, baselineOffset, excludeMissingTimeFixtures = true)),
            )
            signChanged(baseline.clvShin.mean, withoutMissing.clvShin.mean) ||
                signChanged(baseline.roiNet, withoutMissing.roiNet)
        }

        val lookbackEntries = lookbackMetrics.map { (hours, metrics) ->
            LookbackSensitivityEntry(
                hours = hours,
                clvShin = metrics.clvShin,
                clvProportional = metrics.clvProportional,
                roiNet = metrics.roiNet,
                leakSuspected = lookbackLeak || missingTimeLeak,
                baseline = hours == baselineLookback,
                conservative = hours == conservativeHours,
            )
        }
        val offsetEntries = offsetMetrics.map { (hours, metrics) ->
            OffsetSensitivityEntry(
                hours = hours,
                roiNet = metrics.roiNet,
                pnl = metrics.pnl,
                pendingBets = metrics.pendingBets,
                leakSuspected = offsetLeak || missingTimeLeak,
                baseline = hours == baselineOffset,
                conservative = hours == conservativeHours,
            )
        }
        return SensitivityOutcome(
            report = SensitivityReport(lookbackEntries, offsetEntries),
            missingTimeFixtures = missingTimeFixtures.size,
            lookbackLeakSuspected = lookbackLeak,
            offsetLeakSuspected = offsetLeak,
            missingTimeLeakSuspected = missingTimeLeak,
            baseline = baseline,
        )
    }

    private fun detectLookbackLeak(metrics: Map<Int, RunMetrics>): Boolean {
        val baseline = metrics.getValue(baselineLookback).clvShin.mean
        val conservative = metrics.getValue(conservativeHours).clvShin.mean
        if (signChanged(baseline, conservative)) return true
        val shortPositive = metrics.entries.any { (hours, value) ->
            hours < baselineLookback && value.clvShin.mean.signum() > 0
        }
        return shortPositive && baseline.signum() <= 0 && conservative.signum() <= 0
    }

    private fun detectOffsetLeak(metrics: Map<Int, RunMetrics>): Boolean {
        val baseline = metrics.getValue(baselineOffset).roiNet
        val conservative = metrics.getValue(conservativeHours).roiNet
        if (signChanged(baseline, conservative)) return true
        val shortPositive = metrics.entries.any { (hours, value) ->
            hours < baselineOffset && value.roiNet.signum() > 0
        }
        return shortPositive && baseline.signum() <= 0 && conservative.signum() <= 0
    }

    private fun signChanged(first: BigDecimal, second: BigDecimal): Boolean =
        first.signum() != second.signum()

    private fun metrics(report: ReplayReport): RunMetrics {
        val clvBets = report.bets.mapNotNull { bet ->
            val closingMarketOdds = bet.closingMarketOdds ?: return@mapNotNull null
            ClvBet(
                fixtureId = bet.fixtureId,
                market = bet.market,
                selection = bet.selection,
                oddsTaken = bet.odds,
                closingOdds = closingMarketOdds,
            )
        }
        val clv = clvCalculator.calculate(clvBets)
        val shin = summary(clv.shin)
        val proportional = summary(clv.proportional)

        val settled = report.bets.filter { it.outcome != BetOutcome.PENDING }
        val turnover = settled.fold(Money.ZERO) { acc, bet -> acc + bet.stake }
        val pnl = settled.fold(Money.ZERO) { acc, bet -> acc + bet.profit }
        val roiNet = if (turnover.isPositive) {
            pnl.units.divide(turnover.units, SCALE, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        val pending = report.bets.count { it.outcome == BetOutcome.PENDING }
        return RunMetrics(
            clvShin = shin,
            clvProportional = proportional,
            roiNet = roiNet,
            pnl = pnl.units,
            turnover = turnover.units,
            pendingBets = pending,
        )
    }

    private fun summary(aggregate: ClvAggregate): MetricSummary {
        val observations = aggregate.entries.map { entry ->
            ClusteredObservation(entry.fixtureId, entry.clv)
        }
        val interval = bootstrap.mean(observations)
        val point = aggregate.mean ?: BigDecimal.ZERO
        return MetricSummary(
            mean = point,
            ciLow = interval?.ciLow ?: point,
            ciHigh = interval?.ciHigh ?: point,
            nBets = aggregate.nBets,
            nEvents = aggregate.nEvents,
        )
    }

    private companion object {
        const val SCALE = 10
    }
}

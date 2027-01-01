package com.example.doer.validate.internal.application

import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.feed.soccer.CoverageReport
import com.example.doer.feed.soccer.ReplayBet
import com.example.doer.feed.soccer.ReplayReport
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Selection
import com.example.doer.shared.soccer.selections
import com.example.doer.validate.internal.domain.Calibration
import com.example.doer.validate.internal.domain.CalibrationObservation
import com.example.doer.validate.internal.domain.ClusterBootstrap
import com.example.doer.validate.internal.domain.ClusteredObservation
import com.example.doer.validate.internal.domain.ClvBet
import com.example.doer.validate.internal.domain.ClvCalculator
import com.example.doer.validate.internal.domain.ClvEntry
import com.example.doer.validate.internal.domain.ConstitutionThresholds
import com.example.doer.validate.internal.domain.CoverageEntry
import com.example.doer.validate.internal.domain.GateM1
import com.example.doer.validate.internal.domain.MarginMethod
import com.example.doer.validate.internal.domain.MetricSummary
import com.example.doer.validate.internal.domain.RoiEntry
import com.example.doer.validate.internal.domain.RoiScope
import com.example.doer.validate.internal.domain.SizingMetrics
import com.example.doer.risk.Stratum
import com.example.doer.validate.internal.domain.StressEntry
import com.example.doer.validate.internal.domain.ValidationConfiguration
import com.example.doer.validate.internal.domain.ValidationInput
import com.example.doer.validate.internal.domain.ValidationReport
import com.example.doer.validate.internal.domain.ValidationReportDraft
import com.example.doer.validate.internal.domain.ValidationSample
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/** Вход сборки отчёта валидации: replay-прогоны, покрытие, чувствительность, сайзинг/стресс. */
data class ValidationReportBuildInput(
    val reportId: String,
    val generatedAt: Instant,
    val configuration: ValidationConfiguration,
    val input: ValidationInput,
    val reports: List<ReplayReport>,
    val coverage: CoverageReport,
    val sensitivity: SensitivityOutcome,
    val sizing: SizingMetrics,
    val stress: List<StressEntry>,
    val sample: ValidationSample = ValidationSample.OUT_OF_SAMPLE,
    val thresholds: ConstitutionThresholds? = null,
    val calibrationMethod: MarginMethod = MarginMethod.SHIN,
)

/**
 * Сборка контрактного отчёта валидации (REQ-VALIDATE-001..007, задачи 5.1):
 * калибровка → CLV (Shin и proportional) → ROI (полная выборка и CLV-покрытая,
 * пул только справочный) → покрытие по сезону×рынку → чувствительность →
 * сайзинг/стресс → решение gate M1.
 *
 * Ставки без полного эталона Pinnacle исключаются только из CLV и остаются в ROI
 * полной выборки; сезон с неполным покрытием помечается `limited_coverage` и не
 * может быть единственным основанием допуска (проверка в [GateM1]).
 */
class ValidationReportBuilder(
    private val clvCalculator: ClvCalculator = ClvCalculator(),
) {
    fun build(input: ValidationReportBuildInput): ValidationReport {
        require(input.reports.isNotEmpty()) { "нужен минимум один replay-отчёт" }
        val bootstrap = ClusterBootstrap(
            seed = input.configuration.bootstrapSeed,
            replicates = input.configuration.bootstrapReplicates,
        )
        val bets = flattenBets(input.reports)
        val calibration = buildCalibration(bets, input.calibrationMethod)
        val clv = buildClv(bets, input.coverage, bootstrap)
        val roi = buildRoi(bets)
        val coverage = buildCoverage(input.coverage)
        val producesEvidence = input.reports.all { it.producesEvidence }
        val notice = if (producesEvidence) {
            "прогон с доказательством (producesEvidence=true)"
        } else {
            "не доказательство: strategy producesEvidence=false"
        }

        val draft = ValidationReportDraft(
            reportId = input.reportId,
            generatedAt = input.generatedAt,
            configuration = input.configuration,
            input = input.input,
            producesEvidence = producesEvidence,
            notice = notice,
            calibration = calibration,
            clv = clv,
            roi = roi,
            coverage = coverage,
            sensitivity = input.sensitivity.report,
            sizing = input.sizing,
            stress = input.stress,
        )
        val decision = GateM1.decide(draft, thresholds = input.thresholds, sample = input.sample)
        return draft.withDecision(decision)
    }

    private data class SeasonBet(
        val season: String,
        val league: String,
        val bet: ReplayBet,
    )

    private fun flattenBets(reports: List<ReplayReport>): List<SeasonBet> =
        reports.flatMap { report ->
            report.bets.map { bet ->
                val season = bet.season ?: report.season
                val league = bet.leagueCode ?: report.leagueCode
                require(season.isNotBlank()) { "сезон ставки ${bet.fixtureId.value} не определён" }
                require(!league.isNullOrBlank()) {
                    "лига ставки ${bet.fixtureId.value} не определена: нужна для страты рынок×лига"
                }
                SeasonBet(season, league, bet)
            }
        }.sortedWith(
            compareBy(
                { it.season },
                { it.league },
                { it.bet.fixtureId.value },
                { it.bet.placedAt },
                { it.bet.market.ordinal },
                { it.bet.selection.ordinal },
            ),
        )

    private fun buildCalibration(
        bets: List<SeasonBet>,
        method: MarginMethod,
    ): List<com.example.doer.validate.internal.domain.CalibrationEntry> {
        val observations = bets.mapNotNull { item ->
            val probability = item.bet.strategyProbability ?: return@mapNotNull null
            if (probability <= BigDecimal.ZERO || probability >= BigDecimal.ONE) return@mapNotNull null
            CalibrationObservation(
                fixtureId = item.bet.fixtureId,
                market = item.bet.market,
                league = item.league,
                selection = item.bet.selection,
                strategyProbability = probability,
                closingOdds = item.bet.closingMarketOdds,
                actualOutcome = actualOutcome(item.bet),
            )
        }
        return Calibration(method).evaluate(observations).entries.map { it.toEntry() }
    }

    /**
     * Фактический исход рынка для калибровки. Для LOST без сохранённого исхода
     * достаточно любого другого исхода рынка: бинарный log-loss проверяет только
     * факт выигрыша выбранного исхода.
     */
    private fun actualOutcome(bet: ReplayBet): Selection? = bet.marketOutcome ?: when (bet.outcome) {
        BetOutcome.WON -> bet.selection
        BetOutcome.LOST -> bet.market.selections.firstOrNull { it != bet.selection }
        BetOutcome.PENDING, BetOutcome.VOID -> null
    }

    private fun buildClv(
        bets: List<SeasonBet>,
        coverage: CoverageReport,
        bootstrap: ClusterBootstrap,
    ): List<ClvEntry> {
        val entries = mutableListOf<ClvEntry>()
        val strata = bets.map { Stratum(it.bet.market.toMarketKey(), it.league) }.distinct().sortedWith(STRATUM_ORDER)
        for (stratum in strata) {
            val items = bets.filter { it.bet.market.toMarketKey() == stratum.market && it.league == stratum.league }
            val clvBets = items.map { item ->
                ClvBet(
                    fixtureId = item.bet.fixtureId,
                    market = item.bet.market,
                    selection = item.bet.selection,
                    oddsTaken = item.bet.odds,
                    closingOdds = item.bet.closingMarketOdds,
                )
            }
            val result = clvCalculator.calculate(clvBets)
            val coverageLimited = coverageLimited(stratum, items, coverage)
            for ((method, aggregate) in listOf(
                MarginMethod.SHIN to result.shin,
                MarginMethod.PROPORTIONAL to result.proportional,
            )) {
                if (aggregate.entries.isEmpty()) continue
                val observations = aggregate.entries.map { entry ->
                    ClusteredObservation(entry.fixtureId, entry.clv)
                }
                val interval = checkNotNull(bootstrap.mean(observations)) {
                    "CLV-агрегат ${stratum.market}/${stratum.league}/$method без bootstrap-интервала"
                }
                entries += ClvEntry(
                    market = items.first().bet.market,
                    league = stratum.league,
                    method = method,
                    summary = MetricSummary(
                        mean = aggregate.mean ?: BigDecimal.ZERO,
                        ciLow = interval.ciLow,
                        ciHigh = interval.ciHigh,
                        nBets = aggregate.nBets,
                        nEvents = aggregate.nEvents,
                    ),
                    coverageLimited = coverageLimited,
                )
            }
        }
        return entries
    }

    private fun coverageLimited(
        stratum: Stratum,
        items: List<SeasonBet>,
        coverage: CoverageReport,
    ): Boolean {
        val marketEntries = coverage.seasonMarketClv.filter { it.market.toMarketKey() == stratum.market }
        val seasonLimited = marketEntries.any { entry ->
            entry.matchesClvEligible < entry.matchesTotal
        }
        val uncoveredBets = items.any { it.bet.closingMarketOdds == null }
        return seasonLimited || uncoveredBets
    }

    private fun buildRoi(bets: List<SeasonBet>): List<RoiEntry> {
        val entries = mutableListOf<RoiEntry>()
        val strata = bets.map { Stratum(it.bet.market.toMarketKey(), it.league) }.distinct().sortedWith(STRATUM_ORDER)
        for (stratum in strata) {
            val items = bets.filter { it.bet.market.toMarketKey() == stratum.market && it.league == stratum.league }
            val settled = items.filter { it.bet.outcome != BetOutcome.PENDING }
            entries += roiEntry(
                market = items.first().bet.market,
                league = stratum.league,
                scope = RoiScope.ALL_MATCHES,
                settled = settled,
                referenceOnly = false,
            )
            val covered = settled.filter { it.bet.closingMarketOdds != null }
            entries += roiEntry(
                market = items.first().bet.market,
                league = stratum.league,
                scope = RoiScope.CLV_COVERED,
                settled = covered,
                referenceOnly = false,
            )
        }
        entries += roiEntry(
            market = null,
            league = null,
            scope = RoiScope.ALL_MATCHES,
            settled = bets.filter { it.bet.outcome != BetOutcome.PENDING },
            referenceOnly = true,
        )
        return entries.sortedWith(
            compareBy(
                { it.market?.ordinal ?: -1 },
                { it.league.orEmpty() },
                { it.scope.ordinal },
            ),
        )
    }

    private fun roiEntry(
        market: Market?,
        league: String?,
        scope: RoiScope,
        settled: List<SeasonBet>,
        referenceOnly: Boolean,
    ): RoiEntry {
        val turnover = settled.fold(BigDecimal.ZERO) { acc, item -> acc + item.bet.stake.units }
        val pnl = settled.fold(BigDecimal.ZERO) { acc, item -> acc + item.bet.profit.units }
        val roiNet = if (turnover.signum() > 0) {
            pnl.divide(turnover, SCALE, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        return RoiEntry(
            market = market,
            league = league,
            scope = scope,
            roiNet = roiNet,
            turnover = turnover,
            pnl = pnl,
            nBets = settled.size,
            referenceOnly = referenceOnly,
        )
    }

    private fun buildCoverage(coverage: CoverageReport): List<CoverageEntry> =
        coverage.seasonMarketClv.map { item ->
            CoverageEntry(
                season = item.season,
                market = item.market,
                matchesTotal = item.matchesTotal,
                matchesClvEligible = item.matchesClvEligible,
                clvEligibleShare = item.clvEligibleShare,
                excludedFromClvShare = item.excludedFromClvShare,
                limitedCoverage = item.matchesClvEligible < item.matchesTotal,
            )
        }

    private companion object {
        const val SCALE = 10
        val STRATUM_ORDER: Comparator<Stratum> =
            compareBy<Stratum>({ it.market.value }, { it.league })
    }
}
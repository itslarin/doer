package com.example.doer.validate.internal.application

import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.feed.soccer.ClvSkeleton
import com.example.doer.feed.soccer.CoverageReport
import com.example.doer.feed.soccer.ReplayReport
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.validate.internal.domain.ConstitutionThresholds
import com.example.doer.validate.internal.domain.MarginMethod
import com.example.doer.validate.internal.domain.SizingStress
import com.example.doer.validate.internal.domain.SizingStressBet
import com.example.doer.validate.internal.domain.ValidationConfiguration
import com.example.doer.validate.internal.domain.ValidationInput
import com.example.doer.validate.internal.domain.ValidationReport
import com.example.doer.validate.internal.domain.ValidationSample
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/** Запрос полного прогона валидации `add-validate` (задачи 5.1–5.2, 6.1–6.3, 7.1–7.2). */
data class ValidationRunRequest(
    val reportId: String,
    val generatedAt: Instant,
    val seasons: List<String>,
    val accountId: AccountId,
    val policyVersion: String,
    val constitutionVersion: String,
    val bankroll: BigDecimal,
    val configuration: ValidationConfiguration = ValidationConfiguration(
        lookbackHours = 72,
        settlementOffsetHours = 48,
        bootstrapSeed = 0,
        bootstrapReplicates = 10_000,
    ),
    val sample: ValidationSample = ValidationSample.OUT_OF_SAMPLE,
    val thresholds: ConstitutionThresholds? = null,
    val missingTimeFixtures: Set<FixtureId> = emptySet(),
    val calibrationMethod: MarginMethod = MarginMethod.SHIN,
) {
    init {
        require(seasons.isNotEmpty()) { "seasons не может быть пустым" }
        require(seasons.all { it.isNotBlank() }) { "seasons не может содержать пустые значения" }
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
    }
}

/**
 * Оркестрация валидации (задача 5.2): replay → метрики → чувствительность → отчёт.
 *
 * [source] — источник одиночного replay-прогона сезона из сохранённого сырья с
 * заданными PIT-параметрами; для чувствительности он вызывается на каждой точке сетки
 * lookback/offset (4+4 с общей базовой точкой). Для `producesEvidence=false` builder
 * ставит notice «не доказательство», а [GateM1] запрещает сертификат кодом `NOT_EVIDENCE`.
 * Сайзинг/стресс (задачи 7.1–7.2) считаются по ставкам базового replay тем же
 * `StakingPort`/`RiskPort`, что и прогон; порог просадки берётся из конституции счёта,
 * а в paper (`thresholds = null`) — отчётный [paperDrawdownThreshold], не лимит.
 */
class RunValidation(
    source: ReplayRunSource,
    private val coverage: () -> CoverageReport,
    private val lookbackGrid: List<Int> = listOf(24, 48, 72, 120),
    private val offsetGrid: List<Int> = listOf(24, 48, 72, 120),
    private val conservativeHours: Int = 120,
    private val builder: ValidationReportBuilder = ValidationReportBuilder(),
    private val stakingPolicies: StakingPolicyRegistry,
    private val risk: RiskPort,
    private val sizingSimulations: Int = 1_000,
    private val sizingVenue: VenueId = VenueId("SIM"),
    private val paperDrawdownThreshold: BigDecimal = BigDecimal.ONE,
) {
    private val pooledSource: ReplayRunSource = pooled(source)

    fun run(request: ValidationRunRequest): ValidationReport {
        val configuration = request.configuration
        val seasons = request.seasons
        val baselineRequest = ReplayRunRequest(
            season = seasons.first(),
            lookbackHours = configuration.lookbackHours,
            settlementOffsetHours = configuration.settlementOffsetHours,
            seasons = seasons,
        )
        val baseline = pooledSource.run(baselineRequest)
        val sensitivity = RunSensitivity(
            source = pooledSource,
            seed = configuration.bootstrapSeed,
            replicates = configuration.bootstrapReplicates,
            lookbackGrid = lookbackGrid,
            offsetGrid = offsetGrid,
            baselineLookback = configuration.lookbackHours,
            baselineOffset = configuration.settlementOffsetHours,
            conservativeHours = conservativeHours,
        ).run(seasons, request.missingTimeFixtures)

        val sizingResult = SizingStress(
            stakingPolicies = stakingPolicies,
            risk = risk,
            accountId = request.accountId,
            drawdownThreshold = request.thresholds?.drawdownThreshold ?: paperDrawdownThreshold,
            simulations = sizingSimulations,
            seed = configuration.bootstrapSeed,
            venueId = sizingVenue,
        ).run(sizingBets(baseline), request.bankroll)

        val input = ValidationInput(
            accountId = request.accountId,
            policyVersion = request.policyVersion,
            constitutionVersion = request.constitutionVersion,
            bankroll = request.bankroll,
            strategyVersion = baseline.strategy.version,
            seasons = seasons,
            missingTimeFixtures = sensitivity.missingTimeFixtures,
        )
        return builder.build(
            ValidationReportBuildInput(
                reportId = request.reportId,
                generatedAt = request.generatedAt,
                configuration = configuration,
                input = input,
                reports = listOf(baseline),
                coverage = coverage(),
                sensitivity = sensitivity,
                sizing = sizingResult.sizing,
                stress = sizingResult.stress,
                sample = request.sample,
                thresholds = request.thresholds,
                calibrationMethod = request.calibrationMethod,
            ),
        )
    }

    /**
     * Приводит per-season источник к источнику для набора сезонов: одиночный сезон
     * идёт как есть, несколько — объединением ставок с сохранением атрибуции сезона.
     */
    private fun pooled(source: ReplayRunSource): ReplayRunSource = ReplayRunSource { request ->
        val seasons = request.seasons.ifEmpty { listOf(request.season) }
        if (seasons.size <= 1) {
            val season = seasons.first()
            source.run(request.copy(season = season, seasons = listOf(season)))
        } else {
            val reports = seasons.map { season ->
                source.run(request.copy(season = season, seasons = listOf(season)))
            }
            mergeReports(reports)
        }
    }

    /** Расчётные ставки отчёта → вход сайзинга; VOID/PENDING не участвуют. */
    private fun sizingBets(report: ReplayReport): List<SizingStressBet> =
        report.bets
            .filter { it.outcome == BetOutcome.WON || it.outcome == BetOutcome.LOST }
            .map { bet ->
                SizingStressBet(
                    fixtureId = bet.fixtureId,
                    market = bet.market,
                    selection = bet.selection,
                    odds = bet.odds,
                    won = bet.outcome == BetOutcome.WON,
                    stake = bet.stake.units,
                    fairProb = bet.strategyProbability ?: BigDecimal.ONE.divide(
                        bet.odds,
                        FAIR_PROB_SCALE,
                        RoundingMode.HALF_UP,
                    ),
                )
            }

    private fun mergeReports(reports: List<ReplayReport>): ReplayReport {
        require(reports.isNotEmpty()) { "нет replay-отчётов для объединения" }
        val bets = reports.flatMap { report ->
            report.bets.map { bet ->
                if (bet.season == null || bet.leagueCode == null) {
                    bet.copy(
                        season = bet.season ?: report.season,
                        leagueCode = bet.leagueCode ?: report.leagueCode,
                    )
                } else {
                    bet
                }
            }
        }.sortedWith(compareBy({ it.season.orEmpty() }, { it.placedAt }, { it.fixtureId.value }))
        val settled = bets.filter { it.outcome != BetOutcome.PENDING }
        val turnover = settled.fold(Money.ZERO) { acc, bet -> acc + bet.stake }
        val pnl = settled.fold(Money.ZERO) { acc, bet -> acc + bet.profit }
        val roi = if (turnover.isPositive) {
            pnl.units.divide(turnover.units, 6, RoundingMode.HALF_UP)
        } else {
            null
        }
        val covered = bets.count { it.clvReferenceAvailable }
        val share = if (bets.isEmpty()) {
            BigDecimal.ZERO
        } else {
            BigDecimal.valueOf(covered.toLong())
                .divide(BigDecimal.valueOf(bets.size.toLong()), 6, RoundingMode.HALF_UP)
        }
        val first = reports.first()
        val last = reports.last()
        val producesEvidence = reports.all { it.producesEvidence }
        return first.copy(
            season = reports.joinToString("+") { it.season },
            leagueCode = reports.mapNotNull { it.leagueCode }.distinct().singleOrNull(),
            producesEvidence = producesEvidence,
            notice = if (producesEvidence) {
                "прогон с доказательством"
            } else {
                "не доказательство"
            },
            fixturesTotal = reports.sumOf { it.fixturesTotal },
            betsPlaced = bets.size,
            betsSettled = settled.size,
            openPositions = bets.count { it.outcome == BetOutcome.PENDING },
            turnover = turnover,
            pnl = pnl,
            roi = roi,
            openingBankroll = first.openingBankroll,
            closingBankroll = last.closingBankroll,
            bets = bets,
            clv = ClvSkeleton(bets.size, covered, share),
        )
    }

    private companion object {
        const val FAIR_PROB_SCALE = 10
    }
}

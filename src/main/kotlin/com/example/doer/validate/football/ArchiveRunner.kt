package com.example.doer.validate.football

import com.example.doer.feed.football.ArchiveCsvFile
import com.example.doer.feed.football.ArchiveFeedSession
import com.example.doer.feed.football.CoverageReport
import com.example.doer.feed.football.ReplayReport
import com.example.doer.risk.MinimalRiskGate
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.DefaultStakingPolicyFactory
import com.example.doer.staking.StakingPolicyBinding
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import com.example.doer.strategy.football.BaselineStrategy
import com.example.doer.strategy.football.BaselineStrategyConfig
import com.example.doer.strategy.football.StrategyConfig
import com.example.doer.strategy.StrategyPort
import com.example.doer.strategy.football.TotalsPoissonStrategy
import com.example.doer.strategy.football.TotalsPoissonStrategyConfig
import com.example.doer.validate.application.ReplayRunRequest
import com.example.doer.validate.application.ReplayRunSource
import com.example.doer.validate.application.RunValidation
import com.example.doer.validate.application.ValidationRunRequest
import com.example.doer.validate.domain.ValidationConfiguration
import com.example.doer.validate.domain.ValidationReport
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Instant

data class ArchiveRunRequest(
    val files: List<ArchiveCsvFile>,
    val seasons: List<String>,
    val leagueCode: String? = null,
    val accountId: AccountId,
    val genesisAt: Instant,
    val bankroll: Money,
    val strategyConfig: StrategyConfig,
    val stakingPolicy: AccountStakingPolicyConfig,
    val lookbackHours: Int,
    val settlementOffsetHours: Int,
    val reportId: String,
    val generatedAt: Instant,
    val policyVersion: String,
    val constitutionVersion: String,
    val sourceFilesDir: Path,
    val bootstrapSeed: Long = 0,
    val bootstrapReplicates: Int = 30,
    val runValidation: Boolean = true,
    val paperVenueId: VenueId = VenueId("PAPER"),
) {
    init {
        require(files.isNotEmpty()) { "архивный прогон требует хотя бы один CSV-файл" }
        require(seasons.isNotEmpty() && seasons.all { it.isNotBlank() }) {
            "seasons не может быть пустым"
        }
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
        require(policyVersion.isNotBlank() && constitutionVersion.isNotBlank()) {
            "policyVersion/constitutionVersion должны быть непустыми"
        }
        require(strategyConfig.accountId == accountId) {
            "strategyConfig относится к другому счёту"
        }
        require(stakingPolicy.accountId == accountId) {
            "stakingPolicy относится к другому счёту"
        }
        require(bankroll.isPositive) { "bankroll должен быть положительным" }
    }
}

data class ArchiveRunResult(
    val seed: com.example.doer.feed.football.CatalogSeedResult,
    val loadedFixtures: Int,
    val loadQuarantined: Int,
    val coverage: CoverageReport,
    val replay: ReplayReport,
    val validation: ValidationReport?,
)

/**
 * Воспроизводимый paper-прогон архива (`REQ-STRATEGY-006`, `ADR-0030`,
 * `ADR-0030`): CSV → `ArchiveFeedSession` (каталог/карантин/PIT-store/coverage)
 * → стратегия и PIT-источник фич по конфигурации (`baseline-elo-form` или
 * `totals-poisson-ou25`) → `ReplayRunner`/`RunValidation` →
 * `ReplayReport`/`ValidationReport`. Живёт в root-пакете `validate`, потому что
 * оркестрирует `RunValidation` и публичный root-API FEED.
 */
class ArchiveRunner {
    fun run(request: ArchiveRunRequest): ArchiveRunResult {
        // Политика создаётся до загрузки архива: неизвестное имя/неверные
        // параметры отклоняются сразу, без многосекундного парсинга CSV.
        val staking = fixedStaking(request.stakingPolicy)
        val session = ArchiveFeedSession.load(
            files = request.files,
            lookbackHours = request.lookbackHours,
            settlementOffsetHours = request.settlementOffsetHours,
            sourceFilesDir = request.sourceFilesDir,
        )
        val strategy: StrategyPort = when (val config = request.strategyConfig) {
            is BaselineStrategyConfig -> BaselineStrategy(
                session.featureSource(config.params, request.settlementOffsetHours),
                config,
            )

            is TotalsPoissonStrategyConfig -> TotalsPoissonStrategy(
                session.totalsFeatureSource(config.params, request.settlementOffsetHours),
                config,
            )
        }
        val risk = MinimalRiskGate()
        val quoteBookmaker = request.strategyConfig.quoteBookmaker

        fun replay(
            lookbackHours: Int,
            settlementOffsetHours: Int,
            season: String,
        ): ReplayReport = session.replay(
            accountId = request.accountId,
            genesisAt = request.genesisAt,
            bankroll = request.bankroll,
            strategy = strategy,
            stakingPolicies = staking,
            risk = risk,
            paperVenueId = request.paperVenueId,
            quoteBookmaker = quoteBookmaker,
            lookbackHours = lookbackHours,
            settlementOffsetHours = settlementOffsetHours,
            season = season,
            leagueCode = request.leagueCode,
        )

        val baselineReplays = request.seasons.distinct().map { season ->
            replay(
                request.lookbackHours,
                request.settlementOffsetHours,
                season,
            )
        }
        val baselineReplay = mergeReplays(baselineReplays)
        val validation = if (request.runValidation) {
            val source = ReplayRunSource { replayRequest: ReplayRunRequest ->
                replay(replayRequest.lookbackHours, replayRequest.settlementOffsetHours, replayRequest.season)
            }
            RunValidation(
                source = source,
                coverage = { session.coverage },
                stakingPolicies = staking,
                risk = risk,
            ).run(
                ValidationRunRequest(
                    reportId = request.reportId,
                    generatedAt = request.generatedAt,
                    seasons = request.seasons,
                    accountId = request.accountId,
                    policyVersion = request.policyVersion,
                    constitutionVersion = request.constitutionVersion,
                    bankroll = request.bankroll.units,
                    configuration = ValidationConfiguration(
                        lookbackHours = request.lookbackHours,
                        settlementOffsetHours = request.settlementOffsetHours,
                        bootstrapSeed = request.bootstrapSeed,
                        bootstrapReplicates = request.bootstrapReplicates,
                    ),
                ),
            )
        } else {
            null
        }

        return ArchiveRunResult(
            seed = session.seed,
            loadedFixtures = session.loadedFixtures,
            loadQuarantined = session.loadQuarantined,
            coverage = session.coverage,
            replay = baselineReplay,
            validation = validation,
        )
    }

    private fun fixedStaking(config: AccountStakingPolicyConfig): StakingPolicyRegistry {
        val policy = DefaultStakingPolicyFactory().create(config)
        return object : StakingPolicyRegistry {
            override fun resolve(accountId: AccountId): StakingPolicyResolution =
                if (accountId != config.accountId) {
                    StakingPolicyResolution.NotConfigured
                } else {
                    StakingPolicyResolution.Configured(
                        StakingPolicyBinding(
                            accountId = accountId,
                            descriptor = config.descriptor,
                            policy = policy,
                        ),
                    )
                }
        }
    }

    private fun mergeReplays(reports: List<ReplayReport>): ReplayReport {
        require(reports.isNotEmpty()) { "нет replay-отчётов для объединения" }
        if (reports.size == 1) return reports.single()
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
        val settled = bets.filter { it.outcome != com.example.doer.feed.football.BetOutcome.PENDING }
        val turnover = settled.fold(Money.ZERO) { acc, bet -> acc + bet.stake }
        val pnl = settled.fold(Money.ZERO) { acc, bet -> acc + bet.profit }
        val roi = if (turnover.isPositive) {
            pnl.units.divide(turnover.units, 6, java.math.RoundingMode.HALF_UP)
        } else {
            null
        }
        val covered = bets.count { it.clvReferenceAvailable }
        val share = if (bets.isEmpty()) {
            BigDecimal.ZERO
        } else {
            BigDecimal.valueOf(covered.toLong())
                .divide(BigDecimal.valueOf(bets.size.toLong()), 6, java.math.RoundingMode.HALF_UP)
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
            openPositions = bets.count { it.outcome == com.example.doer.feed.football.BetOutcome.PENDING },
            turnover = turnover,
            pnl = pnl,
            roi = roi,
            openingBankroll = first.openingBankroll,
            closingBankroll = last.closingBankroll,
            bets = bets,
            clv = com.example.doer.feed.football.ClvSkeleton(bets.size, covered, share),
        )
    }
}

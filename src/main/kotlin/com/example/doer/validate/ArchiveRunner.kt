package com.example.doer.validate

import com.example.doer.feed.ArchiveCsvFile
import com.example.doer.feed.ArchiveFeedSession
import com.example.doer.feed.CoverageReport
import com.example.doer.feed.ReplayReport
import com.example.doer.risk.MinimalRiskGate
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId
import com.example.doer.staking.FlatStakingPolicy
import com.example.doer.staking.StakingDescriptor
import com.example.doer.staking.StakingPolicyBinding
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import com.example.doer.strategy.BaselineStrategy
import com.example.doer.strategy.BaselineStrategyConfig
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
    val strategyConfig: BaselineStrategyConfig,
    val stakingFraction: BigDecimal,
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
        require(bankroll.isPositive) { "bankroll должен быть положительным" }
    }
}

data class ArchiveRunResult(
    val seed: com.example.doer.feed.CatalogSeedResult,
    val loadedFixtures: Int,
    val loadQuarantined: Int,
    val coverage: CoverageReport,
    val replay: ReplayReport,
    val validation: ValidationReport?,
)

/**
 * Воспроизводимый paper-прогон архива (`REQ-STRATEGY-006`, `ADR-0030`):
 * CSV → `ArchiveFeedSession` (каталог/карантин/PIT-store/coverage) →
 * `ArchiveFeatureSource` + `BaselineStrategy` → `ReplayRunner`/`RunValidation` →
 * `ReplayReport`/`ValidationReport`. Живёт в root-пакете `validate`, потому что
 * оркестрирует `RunValidation` и публичный root-API FEED.
 */
class ArchiveRunner {
    fun run(request: ArchiveRunRequest): ArchiveRunResult {
        val session = ArchiveFeedSession.load(
            files = request.files,
            lookbackHours = request.lookbackHours,
            settlementOffsetHours = request.settlementOffsetHours,
            sourceFilesDir = request.sourceFilesDir,
        )
        val strategy = BaselineStrategy(
            session.featureSource(request.strategyConfig.params, request.settlementOffsetHours),
            request.strategyConfig,
        )
        val staking = fixedStaking(request.stakingFraction)
        val risk = MinimalRiskGate()
        val params = request.strategyConfig.params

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
            quoteBookmaker = params.quoteBookmaker,
            lookbackHours = lookbackHours,
            settlementOffsetHours = settlementOffsetHours,
            season = season,
            leagueCode = request.leagueCode,
        )

        val baselineReplay = replay(
            request.lookbackHours,
            request.settlementOffsetHours,
            request.seasons.first(),
        )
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

    private fun fixedStaking(fraction: BigDecimal): StakingPolicyRegistry =
        object : StakingPolicyRegistry {
            override fun resolve(accountId: AccountId): StakingPolicyResolution =
                StakingPolicyResolution.Configured(
                    StakingPolicyBinding(
                        accountId = accountId,
                        descriptor = StakingDescriptor("flat-fraction", "archive"),
                        policy = FlatStakingPolicy(fraction, version = "archive"),
                    ),
                )
        }
}

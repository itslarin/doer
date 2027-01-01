package com.example.doer.validate.basketball

import com.example.doer.validate.basketball.internal.application.BasketballRiskConstitutionStore
import com.example.doer.validate.basketball.internal.domain.BasketballValidationConfiguration
import com.example.doer.validate.basketball.internal.application.BasketballReplayRunner
import com.example.doer.validate.basketball.internal.domain.BasketballReplayResult
import com.example.doer.validate.basketball.internal.application.BasketballValidationBuildInput
import com.example.doer.validate.basketball.internal.domain.BasketballValidationInput
import com.example.doer.validate.basketball.internal.application.BasketballValidationReportBuilder
import com.example.doer.validate.basketball.internal.domain.BasketballValidationReport
import com.example.doer.validate.basketball.internal.domain.BasketballStakingPolicyInfo
import com.example.doer.feed.basketball.BasketballArchiveLoader
import com.example.doer.feed.basketball.BasketballCoverageReport
import com.example.doer.feed.basketball.BasketballCoverageReportBuilder
import com.example.doer.feed.basketball.BasketballFeedLoadResult
import com.example.doer.feed.basketball.BasketballFeedStore
import com.example.doer.feed.basketball.BasketballFeedFeatureSource
import com.example.doer.strategy.basketball.BasketballStrategyConfig
import com.example.doer.strategy.basketball.BasketballStrategyConfigs
import com.example.doer.strategy.basketball.BasketballStrategyDescriptor
import com.example.doer.strategy.basketball.BasketballStrategyPort
import com.example.doer.strategy.basketball.BasketballStrategySpec
import com.example.doer.strategy.basketball.BasketballStrategies
import com.example.doer.strategy.basketball.BasketballTotalsPaceConfig
import com.example.doer.exec.PaperVenues
import com.example.doer.ledger.inMemoryLedger
import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.accountRiskGate
import com.example.doer.shared.AccountId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.VenueId
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingPolicyBinding
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import com.example.doer.staking.defaultStakingPolicyFactory
import java.time.Instant

data class BasketballArchiveRunRequest(
    val reportId: String,
    val generatedAt: Instant,
    val accountId: AccountId,
    val bankroll: Money,
    val genesisAt: Instant,
    val seasons: List<String>,
    val strategyConfig: BasketballStrategySpec,
    val stakingPolicy: AccountStakingPolicyConfig,
    val constitution: RiskConstitution,
    val settlementOffsetHours: Int,
    val bootstrapSeed: Long,
    val bootstrapReplicates: Int,
    val policyVersion: String,
    val constitutionVersion: String,
    val paperVenueId: VenueId = VenueId("PAPER"),
) {
    init {
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
        require(bankroll.isPositive) { "bankroll должен быть положительным" }
        require(seasons.isNotEmpty() && seasons.all { it.isNotBlank() }) { "seasons не может быть пустым" }
        require(stakingPolicy.accountId == accountId) { "stakingPolicy относится к другому счёту" }
        require(constitution.accountId == accountId) { "конституция относится к другому счёту" }
        require(policyVersion.isNotBlank() && constitutionVersion.isNotBlank()) {
            "policyVersion/constitutionVersion должны быть непустыми"
        }
    }
}

data class BasketballArchiveRunResult(
    val loaded: BasketballFeedLoadResult,
    val coverage: BasketballCoverageReport,
    val replay: BasketballReplayResult,
    val report: BasketballValidationReport,
)

/**
 * Воспроизводимый paper-прогон `MVP-0b` (`REQ-VALIDATE-016`):
 * CSV → каталог/карантин/PIT-store/покрытие → стратегия → единый денежный путь
 * (`StakingPolicy`/`AccountRiskGate`/`OrderReservationService`/`PaperVenue`/
 * `InMemoryLedger`) → исследовательский отчёт (не Gate M1, без сертификата).
 */
class BasketballArchiveRunner(
    private val loader: BasketballArchiveLoader = BasketballArchiveLoader(),
    private val coverageBuilder: BasketballCoverageReportBuilder = BasketballCoverageReportBuilder(),
    private val reportBuilder: BasketballValidationReportBuilder = BasketballValidationReportBuilder(),
) {
    fun run(
        eventsCsv: ByteArray,
        closingOddsCsv: ByteArray,
        request: BasketballArchiveRunRequest,
    ): BasketballArchiveRunResult {
        // Конфигурации проверяются до загрузки архива (fail closed, без дефолтов).
        validateStrategyConfig(request.strategyConfig)
        val staking = fixedStaking(request.stakingPolicy)
        val loaded = loader.load(eventsCsv, closingOddsCsv)
        val store = BasketballFeedStore(loaded)
        val coverage = coverageBuilder.build(loaded)
        val strategy = strategyFor(request.strategyConfig, store, request.settlementOffsetHours)

        val earliestKickoff = store.fixtures(request.seasons.toSet()).minOfOrNull { it.kickoff }
        if (earliestKickoff != null) {
            require(!request.genesisAt.isAfter(earliestKickoff)) {
                "genesisAt не может быть позже первого kickoff сезонов"
            }
        }
        val clock = ReplayClock(request.genesisAt)
        val ledger = inMemoryLedger()
        ledger.append(LedgerEvent.EnvelopeOpened(request.genesisAt, request.accountId, request.bankroll))
        val risk = accountRiskGate(BasketballRiskConstitutionStore(request.constitution), clock)
        val venue = PaperVenues.create(request.paperVenueId, clock)
        val replayRunner = BasketballReplayRunner(
            store = store,
            strategy = strategy,
            stakingPolicies = staking,
            risk = risk,
            venue = venue,
            ledger = ledger,
            clock = clock,
            accountId = request.accountId,
            settlementOffsetHours = request.settlementOffsetHours,
        )
        val replay = replayRunner.replay(request.seasons)
        val descriptor = strategy.descriptor
        val report = reportBuilder.build(
            BasketballValidationBuildInput(
                reportId = request.reportId,
                generatedAt = request.generatedAt,
                input = BasketballValidationInput(
                    accountId = request.accountId,
                    policyVersion = request.policyVersion,
                    constitutionVersion = request.constitutionVersion,
                    bankroll = request.bankroll.units,
                    seasons = request.seasons,
                    strategy = BasketballStrategyDescriptor(
                        name = descriptor.name,
                        version = descriptor.version,
                        producesEvidence = descriptor.producesEvidence,
                    ),
                    stakingPolicy = BasketballStakingPolicyInfo(
                        name = request.stakingPolicy.descriptor.name,
                        version = request.stakingPolicy.descriptor.version,
                    ),
                    quoteBookmaker = strategy.priceSource,
                ),
                configuration = BasketballValidationConfiguration(
                    settlementOffsetHours = request.settlementOffsetHours,
                    bootstrapSeed = request.bootstrapSeed,
                    bootstrapReplicates = request.bootstrapReplicates,
                ),
                replay = replay,
                loaded = loaded,
            ),
        )
        return BasketballArchiveRunResult(loaded, coverage, replay, report)
    }

    private fun validateStrategyConfig(config: BasketballStrategySpec) {
        when (config) {
            is BasketballStrategyConfig -> require(config.name == BasketballStrategyConfig.STUB_NAME) {
                "неизвестная баскетбольная стратегия: ${config.name}"
            }
            is BasketballTotalsPaceConfig -> Unit
        }
    }

    private fun strategyFor(
        config: BasketballStrategySpec,
        store: BasketballFeedStore,
        settlementOffsetHours: Int,
    ): BasketballStrategyPort = BasketballStrategies.create(config) { paceConfig ->
        BasketballFeedFeatureSource(store, settlementOffsetHours, paceConfig.windowMatches)
    }

    private fun fixedStaking(config: AccountStakingPolicyConfig): StakingPolicyRegistry {
        val policy = defaultStakingPolicyFactory().create(config)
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

    companion object {
        fun parseStrategyConfig(json: String): BasketballStrategySpec = BasketballStrategyConfigs.decode(json)
    }
}

package com.example.doer.feed

import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.CatalogService
import com.example.doer.exec.PaperVenues
import com.example.doer.feed.adapter.inbound.replay.ReplayRunner
import com.example.doer.feed.adapter.outbound.csv.CsvFeedAdapter
import com.example.doer.feed.adapter.outbound.csv.InMemoryFeedStore
import com.example.doer.feed.adapter.outbound.csv.InMemoryQuarantineSink
import com.example.doer.feed.adapter.outbound.csv.SourceFileStore
import com.example.doer.feed.application.BuildCoverageReport
import com.example.doer.feed.application.LoadArchive
import com.example.doer.ledger.InMemoryLedger
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.VenueId
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.strategy.BaselineStrategyParams
import com.example.doer.strategy.FeatureSource
import com.example.doer.strategy.StrategyPort
import com.example.doer.strategy.TotalsFeatureSource
import com.example.doer.strategy.TotalsPoissonStrategyParams
import java.nio.file.Path

/**
 * Операционная сессия загрузки архива (`ADR-0030`): сидер каталога →
 * `LoadArchive`/карантин → PIT-store → покрытие и фабрика replay-прогонов.
 * Живёт в `feed` как публичный root-API, чтобы не раскрывать внутренние
 * адаптеры FEED другим модулям.
 */
class ArchiveFeedSession private constructor(
    private val registry: CatalogRegistry,
    private val store: InMemoryFeedStore,
    val seed: CatalogSeedResult,
    val loadedFixtures: Int,
    val loadQuarantined: Int,
    val coverage: CoverageReport,
) {
    fun featureSource(params: BaselineStrategyParams, settlementOffsetHours: Int): FeatureSource =
        ArchiveFeatureSource(store, registry, params, settlementOffsetHours)

    fun totalsFeatureSource(
        params: TotalsPoissonStrategyParams,
        settlementOffsetHours: Int,
    ): TotalsFeatureSource =
        ArchiveTotalsFeatureSource(store, registry, params, settlementOffsetHours)

    fun replay(
        accountId: AccountId,
        genesisAt: java.time.Instant,
        bankroll: Money,
        strategy: StrategyPort,
        stakingPolicies: StakingPolicyRegistry,
        risk: RiskPort,
        paperVenueId: VenueId,
        quoteBookmaker: BookmakerId,
        lookbackHours: Int,
        settlementOffsetHours: Int,
        season: String,
        leagueCode: String?,
    ): ReplayReport {
        val ledger = InMemoryLedger()
        ledger.append(LedgerEvent.EnvelopeOpened(genesisAt, accountId, bankroll))
        val clock = ReplayClock(genesisAt)
        val paper = PaperVenues.create(paperVenueId, clock)
        val runner = ReplayRunner(
            history = store,
            strategy = strategy,
            stakingPolicies = stakingPolicies,
            risk = risk,
            venue = paper,
            ledger = ledger,
            clock = clock,
            accountId = accountId,
            quoteBookmaker = quoteBookmaker,
            prematchLookbackHours = lookbackHours,
            settlementOffsetHours = settlementOffsetHours,
        )
        return runner.replay(season, leagueCode)
    }

    companion object {
        fun load(
            files: List<ArchiveCsvFile>,
            lookbackHours: Int,
            settlementOffsetHours: Int,
            sourceFilesDir: Path,
        ): ArchiveFeedSession {
            val properties = FeedProperties(
                prematchLookbackHours = lookbackHours,
                settlementOffsetHours = settlementOffsetHours,
            )
            val adapter = CsvFeedAdapter(properties)
            val registry = CatalogRegistry()
            val seed = ArchiveCatalogSeeder(adapter).seed(registry, files)
            val store = InMemoryFeedStore(properties)
            val quarantine = InMemoryQuarantineSink()
            val loader = LoadArchive(
                catalog = CatalogService(registry),
                sourceFiles = SourceFileStore(sourceFilesDir),
                adapter = adapter,
                store = store,
                quarantine = quarantine,
            )
            val results = files.map { file ->
                loader.load(
                    url = file.url ?: "archive://${file.name}",
                    bytes = file.bytes,
                    retrievedAt = file.retrievedAt,
                    leagueCode = file.leagueCode,
                    season = file.season,
                    parserVersion = adapter.parserVersion,
                )
            }
            return ArchiveFeedSession(
                registry = registry,
                store = store,
                seed = seed,
                loadedFixtures = results.sumOf { it.acceptedFixtures },
                loadQuarantined = quarantine.entries().size,
                coverage = BuildCoverageReport(store).build(),
            )
        }
    }
}

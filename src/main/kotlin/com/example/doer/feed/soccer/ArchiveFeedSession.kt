package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.application.ArchiveCatalogSeeder
import com.example.doer.feed.soccer.internal.configuration.FeedProperties
import com.example.doer.feed.soccer.internal.application.ArchiveTotalsFeatureSource
import com.example.doer.feed.soccer.internal.application.ArchiveFeatureSource

import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.catalogApi
import com.example.doer.exec.PaperVenues
import com.example.doer.feed.soccer.internal.application.ReplayRunner
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.CsvFeedAdapter
import com.example.doer.feed.soccer.internal.adapter.outbound.memory.InMemoryFeedStore
import com.example.doer.feed.soccer.internal.adapter.outbound.memory.InMemoryQuarantineSink
import com.example.doer.feed.soccer.internal.adapter.outbound.file.SourceFileStore
import com.example.doer.feed.soccer.internal.application.BuildCoverageReport
import com.example.doer.feed.soccer.internal.application.LoadArchive
import com.example.doer.ledger.inMemoryLedger
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.VenueId
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.strategy.soccer.BaselineStrategyParams
import com.example.doer.strategy.soccer.FeatureSource
import com.example.doer.strategy.StrategyPort
import com.example.doer.strategy.soccer.TotalsFeatureSource
import com.example.doer.strategy.soccer.TotalsPoissonStrategyParams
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
        val ledger = inMemoryLedger()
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
                catalog = catalogApi(registry),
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

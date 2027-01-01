package com.example.doer.feed.soccer.internal.adapter.outbound.memory

import com.example.doer.feed.soccer.internal.configuration.FeedProperties
import com.example.doer.feed.soccer.internal.application.FeedStore
import com.example.doer.feed.soccer.internal.application.HistoryPort
import com.example.doer.feed.soccer.internal.application.InPlayHistory
import com.example.doer.feed.PricePort
import com.example.doer.feed.soccer.internal.application.ResolvedFixture
import com.example.doer.feed.soccer.internal.application.SaveStatus
import com.example.doer.feed.soccer.internal.domain.SourceFile
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.MatchResult
import com.example.doer.shared.soccer.Quote
import com.example.doer.shared.Snapshot
import java.time.Duration
import java.time.Instant

/**
 * In-memory хранилище производных записей FEED и реализация PIT-портов
 * `PricePort`/`HistoryPort` для тонкого скелета.
 *
 * Активной для запросов считается последняя сохранённая версия разбора файла;
 * прежние версии остаются в `sources()` с указанием своей версии парсера.
 * Источник истины о сырье — `SourceFileStore` (байты и provenance).
 *
 * Активный набор индексируется по `FixtureId`/сезону и кэшируется до следующего
 * `save`: полный архив (27 997 матчей) не сканируется на каждый PIT-запрос.
 */
class InMemoryFeedStore(
    private val properties: FeedProperties = FeedProperties(),
) : FeedStore, PricePort, HistoryPort {

    private data class StoredVersion(
        val source: SourceFile,
        val fixtures: List<ResolvedFixture>,
    )

    private data class ActiveIndex(
        val active: List<ResolvedFixture>,
        val byFixture: Map<FixtureId, List<ResolvedFixture>>,
        val bySeason: Map<String, List<ResolvedFixture>>,
        val seasons: List<String>,
    )

    private val versions = LinkedHashMap<String, StoredVersion>()
    private val activeVersionByFile = LinkedHashMap<String, String>()
    private var activeIndex: ActiveIndex? = null

    @Synchronized
    override fun has(fileId: String, parserVersion: String): Boolean =
        versions.containsKey(versionKey(fileId, parserVersion))

    @Synchronized
    override fun save(source: SourceFile, fixtures: List<ResolvedFixture>): SaveStatus {
        val key = versionKey(source.fileId, source.parserVersion)
        if (versions.containsKey(key)) return SaveStatus.IDEMPOTENT
        versions[key] = StoredVersion(source, fixtures)
        activeVersionByFile[source.fileId] = key
        activeIndex = null
        return SaveStatus.STORED
    }

    @Synchronized
    override fun sources(): List<SourceFile> = versions.values.map { it.source }

    @Synchronized
    override fun seasons(): List<String> = index().seasons

    @Synchronized
    override fun fixtures(season: String, leagueCode: String?): List<FixtureId> =
        index().bySeason[season].orEmpty()
            .filter { leagueCode == null || it.leagueCode == leagueCode }
            .map { it.fixtureId }

    @Synchronized
    override fun kickoff(fixtureId: FixtureId): Instant? =
        index().byFixture[fixtureId]?.firstOrNull()?.kickoff

    @Synchronized
    override fun leagueCode(fixtureId: FixtureId): String? =
        index().byFixture[fixtureId]?.firstOrNull()?.leagueCode

    @Synchronized
    override fun quotes(fixtureId: FixtureId, asOf: Instant): List<Quote> =
        index().byFixture[fixtureId]
            .orEmpty()
            .asSequence()
            .flatMap { it.quotes.asSequence() }
            .filter { !it.asOf.isAfter(asOf) }
            .sortedWith(
                compareBy(
                    { it.asOf },
                    { it.bookmakerId.value },
                    { it.market.ordinal },
                    { it.snapshot.ordinal },
                    { it.selection.ordinal },
                ),
            )
            .toList()

    @Synchronized
    override fun result(fixtureId: FixtureId, asOf: Instant, settlementOffsetHours: Int?): MatchResult? {
        val fixture = index().byFixture[fixtureId]?.firstOrNull() ?: return null
        val offset = settlementOffsetHours ?: properties.settlementOffsetHours
        require(offset >= 0) { "settlementOffsetHours не может быть отрицательным" }
        val availableAt = fixture.kickoff.plusSeconds(offset.toLong() * 3600L)
        return if (asOf.isBefore(availableAt)) null else fixture.result
    }

    @Synchronized
    override fun latest(
        bookmakerId: BookmakerId,
        fixtureId: FixtureId,
        market: Market,
        asOf: Instant,
        maxAge: Duration?,
    ): List<Quote> {
        val candidates = quotes(fixtureId, asOf)
            .filter { it.bookmakerId == bookmakerId && it.market == market }
            .filter { quote ->
                val age = Duration.between(quote.asOf, asOf)
                maxAge == null || (!age.isNegative && age <= maxAge)
            }
        return candidates
            .groupBy { it.selection }
            .map { (_, list) ->
                list.sortedWith(
                    compareBy<Quote>({ it.asOf }, { if (it.snapshot == Snapshot.CLOSING) 1 else 0 }),
                ).last()
            }
            .sortedBy { it.selection.ordinal }
    }

    @Synchronized
    override fun inPlayHistory(fixtureId: FixtureId, asOf: Instant): InPlayHistory =
        InPlayHistory.Unavailable("гранулярность недоступна")

    @Synchronized
    override fun activeFixtures(): List<ResolvedFixture> = index().active

    private fun index(): ActiveIndex =
        activeIndex ?: buildIndex().also { activeIndex = it }

    private fun buildIndex(): ActiveIndex {
        val active = activeVersionByFile.values
            .mapNotNull { versions[it] }
            .flatMap { it.fixtures }
        val byFixture = LinkedHashMap<FixtureId, MutableList<ResolvedFixture>>()
        active.forEach { fixture ->
            byFixture.getOrPut(fixture.fixtureId) { mutableListOf() } += fixture
        }
        val bySeason = active
            .filter { it.season != null }
            .groupBy { it.season!! }
            .mapValues { (_, fixtures) ->
                fixtures.sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value }))
            }
        val seasons = active.mapNotNull { it.season }.distinct().sorted()
        return ActiveIndex(
            active = active,
            byFixture = byFixture.mapValues { (_, list) -> list.toList() },
            bySeason = bySeason,
            seasons = seasons,
        )
    }

    private fun versionKey(fileId: String, parserVersion: String): String = "$fileId::$parserVersion"
}

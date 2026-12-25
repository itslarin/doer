package com.example.doer.feed.adapter.out.csv

import com.example.doer.feed.FeedProperties
import com.example.doer.feed.FeedStore
import com.example.doer.feed.HistoryPort
import com.example.doer.feed.InPlayHistory
import com.example.doer.feed.PricePort
import com.example.doer.feed.ResolvedFixture
import com.example.doer.feed.SaveStatus
import com.example.doer.feed.domain.SourceFile
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Market
import com.example.doer.shared.MatchResult
import com.example.doer.shared.Quote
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
 */
class InMemoryFeedStore(
    private val properties: FeedProperties = FeedProperties(),
) : FeedStore, PricePort, HistoryPort {

    private data class StoredVersion(
        val source: SourceFile,
        val fixtures: List<ResolvedFixture>,
    )

    private val versions = LinkedHashMap<String, StoredVersion>()
    private val activeVersionByFile = LinkedHashMap<String, String>()

    @Synchronized
    override fun has(fileId: String, parserVersion: String): Boolean =
        versions.containsKey(versionKey(fileId, parserVersion))

    @Synchronized
    override fun save(source: SourceFile, fixtures: List<ResolvedFixture>): SaveStatus {
        val key = versionKey(source.fileId, source.parserVersion)
        if (versions.containsKey(key)) return SaveStatus.IDEMPOTENT
        versions[key] = StoredVersion(source, fixtures)
        activeVersionByFile[source.fileId] = key
        return SaveStatus.STORED
    }

    @Synchronized
    override fun sources(): List<SourceFile> = versions.values.map { it.source }

    @Synchronized
    override fun seasons(): List<String> =
        activeFixtures().mapNotNull { it.season }.distinct().sorted()

    @Synchronized
    override fun fixtures(season: String, leagueCode: String?): List<FixtureId> =
        activeFixtures()
            .filter { it.season == season && (leagueCode == null || it.leagueCode == leagueCode) }
            .sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value }))
            .map { it.fixtureId }

    @Synchronized
    override fun kickoff(fixtureId: FixtureId): Instant? =
        activeFixtures().firstOrNull { it.fixtureId == fixtureId }?.kickoff

    @Synchronized
    override fun leagueCode(fixtureId: FixtureId): String? =
        activeFixtures().firstOrNull { it.fixtureId == fixtureId }?.leagueCode

    @Synchronized
    override fun quotes(fixtureId: FixtureId, asOf: Instant): List<Quote> =
        activeFixtures()
            .asSequence()
            .filter { it.fixtureId == fixtureId }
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
        val fixture = activeFixtures().firstOrNull { it.fixtureId == fixtureId } ?: return null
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
    override fun activeFixtures(): List<ResolvedFixture> =
        activeVersionByFile.values.mapNotNull { versions[it] }.flatMap { it.fixtures }

    private fun versionKey(fileId: String, parserVersion: String): String = "$fileId::$parserVersion"
}

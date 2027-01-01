package com.example.doer.feed.soccer.internal.application

import com.example.doer.catalog.CatalogApi
import com.example.doer.catalog.EventQuery
import com.example.doer.catalog.EventResolution
import com.example.doer.feed.soccer.internal.application.FeedStore
import com.example.doer.feed.QuarantineEntry
import com.example.doer.feed.QuarantineReason
import com.example.doer.feed.QuarantineSink
import com.example.doer.feed.soccer.internal.application.ResolvedFixture
import com.example.doer.feed.soccer.internal.application.SaveStatus
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.CsvFeedAdapter
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.RowOutcome
import com.example.doer.feed.soccer.internal.adapter.outbound.file.SourceFileStore
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.UnknownSchemaException
import com.example.doer.feed.soccer.internal.domain.SourceFile
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.MatchResult
import com.example.doer.shared.soccer.Quote
import java.time.Instant

enum class LoadStatus {
    LOADED,
    IDEMPOTENT,
    SCHEMA_REJECTED,
}

data class LoadResult(
    val source: SourceFile?,
    val status: LoadStatus,
    val acceptedFixtures: Int,
    val acceptedQuotes: Int,
    val quarantined: Int,
    val unknownColumns: List<String> = emptyList(),
)

/**
 * Загрузка архива: сохранение сырья (REQ-FEED-001), разбор схемой (REQ-FEED-002),
 * резолв идентичности через CAP-CATALOG и карантин отказов (REQ-FEED-006).
 * Повторная загрузка того же сырья идемпотентна; переразбор новой версией парсера
 * читает сохранённые байты без обращения к сети.
 */
class LoadArchive(
    private val catalog: CatalogApi,
    private val sourceFiles: SourceFileStore,
    private val adapter: CsvFeedAdapter,
    private val store: FeedStore,
    private val quarantine: QuarantineSink,
) {
    fun load(
        url: String,
        bytes: ByteArray,
        retrievedAt: Instant,
        leagueCode: String? = null,
        season: String? = null,
        parserVersion: String = adapter.parserVersion,
    ): LoadResult {
        val variant = try {
            adapter.detectSchema(bytes)
        } catch (error: UnknownSchemaException) {
            val sha = sourceFiles.sha256(bytes)
            quarantine.record(
                QuarantineEntry(
                    fileId = sha,
                    rowRef = "*",
                    reason = QuarantineReason.SCHEMA_UNKNOWN,
                    detail = error.message,
                ),
            )
            return LoadResult(
                source = null,
                status = LoadStatus.SCHEMA_REJECTED,
                acceptedFixtures = 0,
                acceptedQuotes = 0,
                quarantined = 1,
                unknownColumns = error.columns,
            )
        }

        val saved = sourceFiles.save(
            url = url,
            bytes = bytes,
            retrievedAt = retrievedAt,
            schemaVariant = variant,
            parserVersion = parserVersion,
            leagueCode = leagueCode,
            season = season,
        )
        val source = saved.copy(parserVersion = parserVersion)
        if (store.has(source.fileId, parserVersion)) {
            return LoadResult(source, LoadStatus.IDEMPOTENT, 0, 0, 0)
        }
        return process(source, bytes, season ?: saved.season)
    }

    /** Повторный разбор из сохранённого сырья новой версией парсера или иным lookback. */
    fun reparse(
        fileId: String,
        parserVersion: String = adapter.parserVersion,
        lookbackHours: Int? = null,
    ): LoadResult {
        val saved = sourceFiles.get(fileId)
        val bytes = sourceFiles.load(fileId)
        val source = saved.copy(parserVersion = parserVersion)
        if (store.has(fileId, parserVersion)) {
            return LoadResult(source, LoadStatus.IDEMPOTENT, 0, 0, 0)
        }
        return process(source, bytes, saved.season, lookbackHours)
    }

    private fun process(
        source: SourceFile,
        bytes: ByteArray,
        season: String?,
        lookbackHours: Int? = null,
    ): LoadResult {
        val outcomes = if (lookbackHours == null) {
            adapter.parse(source, bytes)
        } else {
            adapter.parse(source, bytes, lookbackHours)
        }
        val resolved = mutableListOf<ResolvedFixture>()
        val seenFixtures = mutableSetOf<FixtureId>()
        var quarantined = 0

        for (outcome in outcomes) {
            when (outcome) {
                is RowOutcome.Rejected -> {
                    quarantined += 1
                    quarantine.record(
                        QuarantineEntry(source.fileId, outcome.rowRef, outcome.reason, outcome.detail),
                    )
                }

                is RowOutcome.Parsed -> {
                    val row = outcome.row
                    val resolution = catalog.resolveEvent(
                        EventQuery("soccer", row.leagueCode, row.date, row.home, row.away),
                    )
                    val fixtureId = (resolution as? EventResolution.Resolved)?.fixtureId
                    if (fixtureId == null) {
                        quarantined += 1
                        val reason = when (resolution) {
                            is EventResolution.Ambiguous ->
                                "неоднозначно: кандидатов ${resolution.candidates.size}"
                            else -> "не найдено"
                        }
                        quarantine.record(
                            QuarantineEntry(
                                source.fileId,
                                row.rowRef,
                                QuarantineReason.IDENTITY_UNRESOLVED,
                                "CATALOG не сопоставил ${row.leagueCode} ${row.date} ${row.home} — " +
                                    "${row.away} ($reason)",
                            ),
                        )
                        continue
                    }
                    if (!seenFixtures.add(fixtureId)) {
                        quarantined += 1
                        quarantine.record(
                            QuarantineEntry(
                                source.fileId,
                                row.rowRef,
                                QuarantineReason.DUPLICATE_FIXTURE,
                                "событие $fixtureId уже встречалось в файле",
                            ),
                        )
                        continue
                    }
                    val quotes = row.quoteSeeds.map { seed ->
                        Quote(
                            bookmakerId = seed.bookmakerId,
                            fixtureId = fixtureId,
                            market = seed.market,
                            selection = seed.selection,
                            snapshot = seed.snapshot,
                            odds = seed.odds,
                            kickoff = row.kickoff,
                            asOf = seed.asOf,
                            asOfKnown = seed.asOfKnown,
                            lookbackHoursApplied = seed.lookbackHoursApplied,
                            clvEligible = seed.clvEligible,
                        )
                    }
                    val result = MatchResult(
                        fixtureId = fixtureId,
                        status = row.result.status,
                        goalsHome = row.result.goalsHome,
                        goalsAway = row.result.goalsAway,
                    )
                    resolved += ResolvedFixture(
                        fixtureId = fixtureId,
                        leagueCode = row.leagueCode,
                        season = season ?: row.season,
                        kickoff = row.kickoff,
                        kickoffTimeMissing = row.kickoffTimeMissing,
                        quotes = quotes,
                        result = result,
                    )
                }
            }
        }

        val saveStatus = store.save(source, resolved)
        return LoadResult(
            source = source,
            status = if (saveStatus == SaveStatus.IDEMPOTENT) LoadStatus.IDEMPOTENT else LoadStatus.LOADED,
            acceptedFixtures = if (saveStatus == SaveStatus.STORED) resolved.size else 0,
            acceptedQuotes = if (saveStatus == SaveStatus.STORED) resolved.sumOf { it.quotes.size } else 0,
            quarantined = quarantined,
        )
    }
}

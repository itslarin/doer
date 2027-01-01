package com.example.doer.feed.soccer.internal.application

import com.example.doer.feed.soccer.internal.domain.SourceFile
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.MatchResult
import com.example.doer.shared.soccer.Quote
import java.time.Instant

/** Разрешённое через CAP-CATALOG событие и его производные записи. */
data class ResolvedFixture(
    val fixtureId: FixtureId,
    val leagueCode: String,
    val season: String?,
    val kickoff: Instant,
    /** `Time` отсутствовал в строке архива; kickoff = 23:59 `Europe/London` (Q-0040). */
    val kickoffTimeMissing: Boolean = false,
    val quotes: List<Quote>,
    val result: MatchResult,
)

enum class SaveStatus {
    STORED,
    IDEMPOTENT,
}

/**
 * Хранилище производных записей FEED. Идемпотентно по (file_id, parser_version);
 * прежние версии разбора сохраняются, активной для запросов считается последняя.
 */
interface FeedStore {
    fun has(fileId: String, parserVersion: String): Boolean

    fun save(source: SourceFile, fixtures: List<ResolvedFixture>): SaveStatus

    /** Все сохранённые версии provenance, включая прежние версии парсера. */
    fun sources(): List<SourceFile>

    /**
     * Активные (последние по каждому файлу) разрешённые события с котировками и
     * результатами. Нужны отчёту покрытия (REQ-FEED-007); PIT-чтение — через порты.
     */
    fun activeFixtures(): List<ResolvedFixture>
}

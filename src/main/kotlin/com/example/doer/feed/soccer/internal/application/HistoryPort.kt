// src/main/kotlin/com/example/doer/feed/HistoryPort.kt
package com.example.doer.feed.soccer.internal.application

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.MatchResult
import com.example.doer.shared.soccer.Quote
import java.time.Instant

/** Внутриигровая история в архиве отсутствует: гранулярность недоступна (REQ-FEED-003). */
sealed interface InPlayHistory {
    data class Unavailable(val reason: String) : InPlayHistory
    data class Available(val quotes: List<Quote>) : InPlayHistory
}

/**
 * История для replay. Тот же код решений, что и в live: меняются только часы
 * и адаптер площадки, не логика.
 *
 * Все запросы принимают [asOf] и возвращают лишь то, что было известно к этому моменту.
 * Это касается и результатов: replay не должен видеть исход раньше расчёта.
 */
interface HistoryPort {

    /** Завершённые сезоны, доступные в наборе. Текущий сезон вне среза (Q-0027). */
    fun seasons(): List<String>

    /** Матчи сезона, упорядоченные по времени начала. Порядок определяет ход replay. */
    fun fixtures(season: String, leagueCode: String? = null): List<FixtureId>

    fun kickoff(fixtureId: FixtureId): Instant?

    /** Лига события для страт валидации; null, если событие не разрешено. */
    fun leagueCode(fixtureId: FixtureId): String? = null

    /**
     * Котировки, известные на момент [asOf].
     * PREMATCH доступен с его консервативного as_of, CLOSING — с момента закрытия.
     */
    fun quotes(fixtureId: FixtureId, asOf: Instant): List<Quote>

    /**
     * Результат, известный на момент [asOf], иначе null.
     *
     * Время окончания матча в архиве отсутствует, поэтому момент расчёта
     * приближается как kickoff + settlement-offset (Q-0029, ADR-0024).
     * [settlementOffsetHours] переопределяет offset прогона (чувствительность
     * по сетке 24/48/72/120); null — значение по умолчанию из `FeedProperties`.
     */
    fun result(fixtureId: FixtureId, asOf: Instant, settlementOffsetHours: Int? = null): MatchResult?

    /**
     * Внутриигровая история цены: архив её не содержит, промежуточные значения
     * не интерполируются. Возвращается явный отказ с причиной.
     */
    fun inPlayHistory(fixtureId: FixtureId, asOf: Instant): InPlayHistory =
        InPlayHistory.Unavailable("гранулярность недоступна")
}
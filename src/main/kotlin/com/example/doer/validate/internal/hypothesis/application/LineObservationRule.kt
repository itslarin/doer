package com.example.doer.validate.internal.hypothesis.application

import com.example.doer.feed.LineMarket
import com.example.doer.feed.MarketLine
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import java.math.BigDecimal
import java.time.Instant

/**
 * Событие архива для построения наблюдений линии (ADR-0042): канонический
 * `FixtureId` архивного адаптера, время начала и результат 90 минут.
 */
data class LineMatch(
    val fixtureId: FixtureId,
    val kickoff: Instant,
    val season: String,
    val tournament: String,
    val league: String,
    val homeGoals: Int?,
    val awayGoals: Int?,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(season.isNotBlank()) { "season не может быть пустым" }
        require(tournament.isNotBlank()) { "tournament не может быть пустым" }
        require(league.isNotBlank()) { "league не может быть пустым" }
        require(homeGoals == null || homeGoals >= 0) { "homeGoals не может быть отрицательным" }
        require(awayGoals == null || awayGoals >= 0) { "awayGoals не может быть отрицательным" }
    }

    val settled: Boolean get() = homeGoals != null && awayGoals != null
}

/**
 * Ставка, выбранная правилом гипотезы на конкретном снимке линии.
 * [closingOdds] — полный набор исходов закрывающего снимка, если он доступен.
 */
data class PlannedLineBet(
    val line: MarketLine,
    val selection: Selection,
    val closingOdds: Map<Selection, BigDecimal>? = null,
    val stake: BigDecimal = BigDecimal.ONE,
) {
    init {
        require(selection in line.odds) { "выбор $selection отсутствует в линии ${line.fixtureId.value}" }
        require(stake > BigDecimal.ZERO) { "stake должен быть > 0" }
        require(closingOdds == null || closingOdds.keys == line.odds.keys) {
            "closingOdds должны содержать полный набор исходов рынка"
        }
        require(closingOdds == null || closingOdds.values.all { it > BigDecimal.ONE }) {
            "closingOdds должны быть > 1"
        }
    }
}

/** Результат правила: ставки гипотезы и (опционально) ставки компаратора. */
data class LineRuleResult(
    val observations: List<PlannedLineBet>,
    val comparator: List<PlannedLineBet> = emptyList(),
)

/**
 * Правило построения ставок из линий. Источник получает уже сгруппированные по
 * букмекеру тики в хронологическом порядке и не знает, как они получены.
 * `market` задаёт рынок, который запрашивается у `MarketLinePort`.
 */
interface LineObservationRule {
    val name: String

    val market: LineMarket

    /** Опциональный фильтр линии `AH`/`OU` (для `X1X2` — `null`). */
    val line: BigDecimal? get() = null

    fun evaluate(
        protocol: HypothesisProtocol,
        match: LineMatch,
        lines: Map<BookmakerId, List<MarketLine>>,
    ): LineRuleResult
}

/** Источник событий/результатов для [LineObservationSource]. */
fun interface LineMatchSource {
    fun matches(protocol: HypothesisProtocol): List<LineMatch>
}

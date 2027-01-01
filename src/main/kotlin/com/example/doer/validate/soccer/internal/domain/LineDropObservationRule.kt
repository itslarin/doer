package com.example.doer.validate.soccer.internal.domain

import com.example.doer.feed.LineMarket
import com.example.doer.feed.MarketLine
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.Selection
import com.example.doer.validate.internal.hypothesis.application.LineMatch
import com.example.doer.validate.internal.hypothesis.application.LineObservationRule
import com.example.doer.validate.internal.hypothesis.application.LineRuleResult
import com.example.doer.validate.internal.hypothesis.application.PlannedLineBet
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration

/**
 * Правило гипотезы «падение линии на стороне X» по параметрам протокола
 * `RES-02` (ADR-0042): группа `(match_id, bookmaker)`, валидность котировки,
 * `open` — первый валидный тик, `h1` — последний валидный тик не позже
 * `kickoff − snapshot_h1_minutes_before_kickoff`, `close` — последний валидный
 * тик. Кандидат требует `h1` в диапазоне `[h1_min, h1_max]` и падение
 * `open − h1 >= drop_min − epsilon`; компаратор — те же группы в диапазоне
 * без условия падения.
 *
 * Обязательные параметры `rule.parameters`: `market=X1X2`, `side`
 * (`home|draw|away`), `h1_min`, `h1_max`, `drop_min`,
 * `snapshot_h1_minutes_before_kickoff`, `odds_min_exclusive`,
 * `overround_min_exclusive`, `overround_max_exclusive`, `epsilon`, `stake`.
 * `market` запрашивается как `LineMarket.X1X2`; `AH`/произвольные тоталы в
 * `Observation`/`EvaluateHypothesis` пока не отображаются.
 */
class LineDropObservationRule : LineObservationRule {
    override val name: String = "line-drop-v1"
    override val market: LineMarket = LineMarket.X1X2

    override fun evaluate(
        protocol: HypothesisProtocol,
        match: LineMatch,
        lines: Map<BookmakerId, List<MarketLine>>,
    ): LineRuleResult {
        val params = parameters(protocol)
        val cutoff = match.kickoff.minus(Duration.ofMinutes(params.h1Minutes))
        val observations = mutableListOf<PlannedLineBet>()
        val comparator = mutableListOf<PlannedLineBet>()
        for ((_, bookmakerLines) in lines) {
            val valid = bookmakerLines.filter { isValidLine(it, params) }
            val open = valid.firstOrNull() ?: continue
            val h1 = valid.lastOrNull { !it.at.isAfter(cutoff) } ?: continue
            val close = valid.lastOrNull() ?: continue
            val sideOdds = h1.odds[params.side] ?: continue
            if (sideOdds < params.h1Min || sideOdds > params.h1Max) continue
            val drop = open.odds.getValue(params.side).subtract(sideOdds)
            val bet = PlannedLineBet(
                line = h1,
                selection = params.side,
                closingOdds = close.odds,
                stake = params.stake,
            )
            comparator += bet
            if (drop >= params.dropMin.subtract(params.epsilon)) observations += bet
        }
        return LineRuleResult(observations = observations, comparator = comparator)
    }

    private data class Params(
        val side: Selection,
        val h1Minutes: Long,
        val h1Min: BigDecimal,
        val h1Max: BigDecimal,
        val dropMin: BigDecimal,
        val oddsMinExclusive: BigDecimal,
        val overroundMinExclusive: BigDecimal,
        val overroundMaxExclusive: BigDecimal,
        val epsilon: BigDecimal,
        val stake: BigDecimal,
    )

    private fun parameters(protocol: HypothesisProtocol): Params {
        val values = protocol.rule.parameters
        fun required(key: String): String =
            values[key]?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException(
                    "протокол ${protocol.id} не задаёт обязательный параметр правила '$key'",
                )

        require(required("market").equals("X1X2", ignoreCase = true)) {
            "LineDropObservationRule поддерживает только market=X1X2"
        }
        val side = when (val raw = required("side").lowercase()) {
            "home" -> Selection.HOME
            "draw" -> Selection.DRAW
            "away" -> Selection.AWAY
            else -> throw IllegalArgumentException("неизвестная сторона side='$raw' (home|draw|away)")
        }
        val h1Minutes = required("snapshot_h1_minutes_before_kickoff").toLongOrNull()
            ?: throw IllegalArgumentException("snapshot_h1_minutes_before_kickoff должен быть целым")
        require(h1Minutes >= 0) { "snapshot_h1_minutes_before_kickoff не может быть отрицательным" }
        val stake = required("stake").toBigDecimal()
        require(stake > BigDecimal.ZERO) { "stake должен быть > 0" }
        val oddsMin = required("odds_min_exclusive").toBigDecimal()
        val overMin = required("overround_min_exclusive").toBigDecimal()
        val overMax = required("overround_max_exclusive").toBigDecimal()
        require(overMin < overMax) { "overround_min_exclusive должен быть меньше overround_max_exclusive" }
        return Params(
            side = side,
            h1Minutes = h1Minutes,
            h1Min = required("h1_min").toBigDecimal(),
            h1Max = required("h1_max").toBigDecimal(),
            dropMin = required("drop_min").toBigDecimal(),
            oddsMinExclusive = oddsMin,
            overroundMinExclusive = overMin,
            overroundMaxExclusive = overMax,
            epsilon = required("epsilon").toBigDecimal(),
            stake = stake,
        )
    }

    private fun isValidLine(line: MarketLine, params: Params): Boolean {
        if (line.market != LineMarket.X1X2) return false
        if (line.odds.keys != setOf(Selection.HOME, Selection.DRAW, Selection.AWAY)) return false
        if (line.odds.values.any { it <= params.oddsMinExclusive }) return false
        val overround = line.odds.values.fold(BigDecimal.ZERO) { acc, odds ->
            acc + BigDecimal.ONE.divide(odds, CALC_SCALE, RoundingMode.HALF_UP)
        }
        return overround > params.overroundMinExclusive && overround < params.overroundMaxExclusive
    }

    private fun String.toBigDecimal(): BigDecimal =
        try {
            BigDecimal(this)
        } catch (_: NumberFormatException) {
            throw IllegalArgumentException("параметр правила '$this' не является числом")
        }

    private companion object {
        const val CALC_SCALE = 12
    }
}

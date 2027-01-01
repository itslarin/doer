package com.example.doer.validate.internal.domain

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.math.RoundingMode

/** Ставка replay для расчёта CLV; [closingOdds] — полный набор Pinnacle closing по рынку. */
data class ClvBet(
    val fixtureId: FixtureId,
    val market: Market,
    val selection: Selection,
    val oddsTaken: BigDecimal,
    val closingOdds: Map<Selection, BigDecimal>? = null,
) {
    init {
        require(oddsTaken > BigDecimal.ONE) { "oddsTaken должен быть > 1" }
    }
}

/** CLV одной ставки под конкретным методом снятия маржи. */
data class BetClv(
    val fixtureId: FixtureId,
    val market: Market,
    val selection: Selection,
    val oddsTaken: BigDecimal,
    val method: MarginMethod,
    val fairProbability: BigDecimal,
    val clv: BigDecimal,
)

/**
 * Агрегат CLV: среднее равновесное по ставкам (не по обороту), число ставок и
 * событий. Без полного эталона ставки не входят в агрегат; [mean] = null, а не 0.
 */
data class ClvAggregate(
    val method: MarginMethod,
    val mean: BigDecimal?,
    val nBets: Int,
    val nEvents: Int,
    val entries: List<BetClv>,
)

/**
 * Результат по обоим методам (REQ-VALIDATE-001).
 * [signMismatch] — знак агрегата Shin и proportional различается; вывод о крае
 * отклоняется, «лучший» метод не выбирается.
 */
data class ClvResult(
    val shin: ClvAggregate,
    val proportional: ClvAggregate,
) {
    val signMismatch: Boolean
        get() {
            val shinMean = shin.mean ?: return false
            val proportionalMean = proportional.mean ?: return false
            return shinMean.signum() != proportionalMean.signum()
        }
}

/**
 * CLV ставки против честной вероятности закрывающей котировки Pinnacle:
 * `clv = odds_taken × p_fair − 1` (REQ-VALIDATE-001, ADR-0010, ADR-0012, ADR-0024).
 */
class ClvCalculator {

    fun clv(oddsTaken: BigDecimal, fairProbability: BigDecimal): BigDecimal =
        oddsTaken.multiply(fairProbability)
            .subtract(BigDecimal.ONE)
            .setScale(CLV_SCALE, RoundingMode.HALF_UP)

    fun calculate(bets: List<ClvBet>, method: MarginMethod): ClvAggregate {
        val entries = bets.mapNotNull { bet ->
            val closingOdds = bet.closingOdds ?: return@mapNotNull null
            val fair = MarginRemoval.fair(method, bet.market, closingOdds) ?: return@mapNotNull null
            val fairProbability = fair[bet.selection] ?: return@mapNotNull null
            BetClv(
                fixtureId = bet.fixtureId,
                market = bet.market,
                selection = bet.selection,
                oddsTaken = bet.oddsTaken,
                method = method,
                fairProbability = fairProbability,
                clv = clv(bet.oddsTaken, fairProbability),
            )
        }
        val mean = if (entries.isEmpty()) {
            null
        } else {
            val sum = entries.fold(BigDecimal.ZERO) { acc, entry -> acc + entry.clv }
            sum.divide(BigDecimal.valueOf(entries.size.toLong()), CLV_SCALE, RoundingMode.HALF_UP)
        }
        return ClvAggregate(
            method = method,
            mean = mean,
            nBets = entries.size,
            nEvents = entries.map { it.fixtureId }.distinct().size,
            entries = entries,
        )
    }

    fun calculate(bets: List<ClvBet>): ClvResult = ClvResult(
        shin = calculate(bets, MarginMethod.SHIN),
        proportional = calculate(bets, MarginMethod.PROPORTIONAL),
    )

    private companion object {
        const val CLV_SCALE = 10
    }
}

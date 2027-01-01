package com.example.doer.validate.basketball.internal.domain

import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballQuote
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.math.RoundingMode

data class BasketballConsensusGroupKey(
    val fixtureId: FixtureId,
    val market: BasketballMarketKey,
)

data class BasketballConsensusGroup(
    val bookmakers: List<BookmakerId>,
    val eligible: Boolean,
    val fairShin: Map<Selection, BigDecimal> = emptyMap(),
    val fairProportional: Map<Selection, BigDecimal> = emptyMap(),
)

/**
 * Группы эталона и исследовательский консенсусный CLV баскетбольного среза
 * (`REQ-VALIDATE-015`, `Q-0052`): событие + рынок + одна линия,
 * полная 2-way котировка, ≥3 различных букмекеров; fair-вероятность каждой книги
 * Shin (основной) и proportional (контроль), консенсус — равновесное среднее.
 */
class BasketballConsensusClv {
    fun groups(quotes: List<BasketballQuote>): Map<BasketballConsensusGroupKey, BasketballConsensusGroup> =
        quotes.groupBy { BasketballConsensusGroupKey(it.fixtureId, it.market) }
            .mapValues { (key, groupQuotes) -> evaluateGroup(key.market, groupQuotes) }

    private fun evaluateGroup(
        market: BasketballMarketKey,
        groupQuotes: List<BasketballQuote>,
    ): BasketballConsensusGroup {
        val byBookmaker = groupQuotes.groupBy { it.bookmakerId }
        val valid = mutableListOf<Triple<BookmakerId, Map<Selection, BigDecimal>, Map<Selection, BigDecimal>>>()
        for ((bookmaker, bookQuotes) in byBookmaker) {
            val oddsBySelection = bookQuotes.associate { it.selection to it.odds }
            if (oddsBySelection.keys != market.selections) continue
            val shin = BasketballMarginRemoval.fair(BasketballMarginMethod.SHIN, market.selections, oddsBySelection) ?: continue
            val proportional = BasketballMarginRemoval.fair(
                BasketballMarginMethod.PROPORTIONAL,
                market.selections,
                oddsBySelection,
            ) ?: continue
            valid += Triple(bookmaker, shin, proportional)
        }
        val bookmakers = valid.map { it.first }.sortedBy { it.value }
        if (valid.size < MIN_BOOKMAKERS) {
            return BasketballConsensusGroup(bookmakers = bookmakers, eligible = false)
        }
        val fairShin = meanFairs(market, valid.map { it.second })
        val fairProportional = meanFairs(market, valid.map { it.third })
        return BasketballConsensusGroup(
            bookmakers = bookmakers,
            eligible = true,
            fairShin = fairShin,
            fairProportional = fairProportional,
        )
    }

    private fun meanFairs(
        market: BasketballMarketKey,
        perBookmaker: List<Map<Selection, BigDecimal>>,
    ): Map<Selection, BigDecimal> = market.selections.associateWith { selection ->
        val sum = perBookmaker.fold(BigDecimal.ZERO) { acc, fair -> acc + fair.getValue(selection) }
        sum.divide(BigDecimal.valueOf(perBookmaker.size.toLong()), PROBABILITY_SCALE, RoundingMode.HALF_UP)
    }

    fun clv(oddsTaken: BigDecimal, fairProbability: BigDecimal): BigDecimal =
        oddsTaken.multiply(fairProbability)
            .subtract(BigDecimal.ONE)
            .setScale(CLV_SCALE, RoundingMode.HALF_UP)

    fun signConsistent(shinMean: BigDecimal?, proportionalMean: BigDecimal?): Boolean {
        if (shinMean == null && proportionalMean == null) return true
        if (shinMean == null || proportionalMean == null) return false
        return shinMean.signum() == proportionalMean.signum()
    }

    private companion object {
        const val MIN_BOOKMAKERS = 3
        const val PROBABILITY_SCALE = 12
        const val CLV_SCALE = 10
    }
}
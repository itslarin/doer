package com.example.doer.strategy.basketball.internal.domain

import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.shared.basketball.Period
import com.example.doer.shared.basketball.BasketballQuote
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import kotlin.math.abs

data class BasketballConsensusTotalsQuote(
    val market: BasketballMarketKey,
    val overOdds: BigDecimal,
    val underOdds: BigDecimal,
    val bookmakers: List<BookmakerId>,
)

private data class ConsensusCandidate(
    val market: BasketballMarketKey,
    val overOdds: BigDecimal,
    val underOdds: BigDecimal,
    val bookmakers: List<BookmakerId>,
)

/**
 * Консенсусная входная цена `Totals` (`REQ-STRATEGY-016`,
 * `ADR-0047`): полуцелая линия с максимумом различных букмекеров с полной
 * 2-way котировкой; равновесное среднее сырых decimal-кэфов (scale 6 HALF_UP);
 * тай-брейк — ближе к медиане линий, затем каноническая строка линии.
 */
class BasketballConsensusTotalsSelector(private val minBookmakers: Int) {
    init {
        require(minBookmakers >= 1) { "min_consensus_bookmakers должен быть >= 1" }
    }

    fun select(
        fixtureId: FixtureId,
        quotes: List<BasketballQuote>,
        asOf: Instant,
    ): BasketballConsensusTotalsQuote? {
        val totals = quotes.filter {
            it.fixtureId == fixtureId &&
                it.market.type == BasketballMarketType.TOTALS &&
                it.market.period == Period.FT &&
                it.market.line != null &&
                isHalfLine(it.market.line!!) &&
                !it.asOf.isAfter(asOf)
        }
        if (totals.isEmpty()) return null
        val byMarket = totals.groupBy { it.market }
        val candidates = byMarket.mapNotNull { (market, marketQuotes) ->
            val byBookmaker = marketQuotes.groupBy { it.bookmakerId }
            val complete = byBookmaker.entries.mapNotNull { (bookmaker, bookQuotes) ->
                val odds = bookQuotes.associate { it.selection to it.odds }
                if (odds.keys != market.selections) return@mapNotNull null
                val over = odds[Selection.OVER] ?: return@mapNotNull null
                val under = odds[Selection.UNDER] ?: return@mapNotNull null
                Triple(bookmaker, over, under)
            }
            if (complete.size < minBookmakers) return@mapNotNull null
            val overOdds = mean(complete.map { it.second })
            val underOdds = mean(complete.map { it.third })
            ConsensusCandidate(
                market = market,
                overOdds = overOdds,
                underOdds = underOdds,
                bookmakers = complete.map { it.first }.sortedBy { it.value },
            )
        }
        if (candidates.isEmpty()) return null
        val medianLine = median(byMarket.keys.map { it.line!! })
        val chosen = candidates.sortedWith(
            compareByDescending<ConsensusCandidate> { it.bookmakers.size }
                .thenBy { abs(it.market.line!!.subtract(medianLine).toDouble()) }
                .thenBy { it.market.line!!.toPlainString() },
        ).first()
        return BasketballConsensusTotalsQuote(
            market = chosen.market,
            overOdds = chosen.overOdds,
            underOdds = chosen.underOdds,
            bookmakers = chosen.bookmakers,
        )
    }

    private fun mean(values: List<BigDecimal>): BigDecimal {
        val sum = values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
        return sum.divide(BigDecimal.valueOf(values.size.toLong()), ODDS_SCALE, RoundingMode.HALF_UP)
    }

    private fun median(lines: List<BigDecimal>): BigDecimal {
        val sorted = lines.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            sorted[mid - 1].add(sorted[mid]).divide(BigDecimal.valueOf(2L), SCALE, RoundingMode.HALF_UP)
        }
    }

    private companion object {
        const val ODDS_SCALE = 6
        const val SCALE = 10

        fun isHalfLine(line: BigDecimal): Boolean =
            line.remainder(BigDecimal.ONE).abs().compareTo(BigDecimal("0.5")) == 0
    }
}

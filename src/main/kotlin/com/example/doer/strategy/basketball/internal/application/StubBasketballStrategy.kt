package com.example.doer.strategy.basketball.internal.application

import com.example.doer.strategy.basketball.BasketballStrategyPort
import com.example.doer.strategy.basketball.BasketballEntryPrice
import com.example.doer.strategy.basketball.BasketballStrategyDescriptor
import com.example.doer.strategy.basketball.BasketballAssessment
import com.example.doer.strategy.basketball.BasketballStrategyConfig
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

/**
 * Заглушка баскетбольного среза (`REQ-STRATEGY-013`): HOME на `ML` выбранного
 * `quote_bookmaker` при полной 2-way котировке. `producesEvidence = false` —
 * не доказательство и не модель.
 */
class StubBasketballStrategy(
    private val config: BasketballStrategyConfig,
) : BasketballStrategyPort {
    init {
        require(config.name == BasketballStrategyConfig.STUB_NAME) {
            "StubBasketballStrategy поддерживает только ${BasketballStrategyConfig.STUB_NAME}"
        }
        require(config.params.isEmpty()) { "заглушка не принимает params" }
    }

    override val descriptor: BasketballStrategyDescriptor = BasketballStrategyDescriptor(
        name = config.name,
        version = config.version,
        producesEvidence = false,
    )

    override val priceSource: BookmakerId get() = config.quoteBookmaker

    override fun assess(
        fixtureId: FixtureId,
        quotes: List<BasketballQuote>,
        asOf: Instant,
    ): BasketballAssessment? {
        val ml = BasketballMarketKey(BasketballMarketType.ML, Period.FT, null)
        val eligible = quotes.filter {
            it.fixtureId == fixtureId &&
                it.market == ml &&
                it.bookmakerId == config.quoteBookmaker &&
                !it.asOf.isAfter(asOf)
        }
        if (eligible.map { it.selection }.toSet() != ml.selections) return null
        val home = eligible.filter { it.selection == Selection.HOME }.maxByOrNull { it.asOf }
            ?: return null
        val odds = home.odds
        val fairProb = BigDecimal.ONE.divide(odds, PROBABILITY_SCALE, RoundingMode.HALF_UP)
        val edge = fairProb.multiply(odds).subtract(BigDecimal.ONE)
        return BasketballAssessment(
            fixtureId = fixtureId,
            market = ml,
            selection = Selection.HOME,
            fairProb = fairProb,
            edge = edge,
        )
    }

    override fun entryPrice(
        fixtureId: FixtureId,
        market: BasketballMarketKey,
        selection: Selection,
        quotes: List<BasketballQuote>,
        asOf: Instant,
    ): BasketballEntryPrice? {
        if (!market.allows(selection)) return null
        val eligible = quotes.filter {
            it.fixtureId == fixtureId &&
                it.market == market &&
                it.bookmakerId == config.quoteBookmaker &&
                !it.asOf.isAfter(asOf)
        }
        if (eligible.map { it.selection }.toSet() != market.selections) return null
        val quote = eligible.filter { it.selection == selection }.maxByOrNull { it.asOf } ?: return null
        return BasketballEntryPrice(quote.odds, config.quoteBookmaker)
    }

    private companion object {
        const val PROBABILITY_SCALE = 12
    }
}

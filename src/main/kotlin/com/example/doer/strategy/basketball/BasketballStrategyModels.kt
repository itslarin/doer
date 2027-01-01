package com.example.doer.strategy.basketball

import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballQuote
import com.example.doer.shared.Assessment
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.time.Instant

/** Общий тип конфигурации баскетбольной стратегии для выбора кодеком по name. */
sealed interface BasketballStrategySpec {
    val name: String
    val version: String
}

data class BasketballStrategyDescriptor(
    val name: String,
    val version: String,
    val producesEvidence: Boolean,
) {
    init {
        require(name.isNotBlank()) { "name стратегии не может быть пустым" }
        require(version.isNotBlank()) { "version стратегии не может быть пустой" }
    }
}

data class BasketballAssessment(
    val fixtureId: FixtureId,
    val market: BasketballMarketKey,
    val selection: Selection,
    val fairProb: BigDecimal,
    val edge: BigDecimal,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(market.allows(selection)) { "исход $selection не относится к рынку $market" }
        require(fairProb > BigDecimal.ZERO && fairProb < BigDecimal.ONE) { "fairProb должен быть в (0,1)" }
    }

    /** Общий `Assessment`-вью для единого `StakingPolicy.size` (без спортивной семантики). */
    fun toCommonAssessment(): Assessment = Assessment(
        fixtureId = fixtureId,
        selection = selection,
        fairProb = fairProb,
        edge = edge,
    )
}

/** Цена входа, выбранная стратегией (одиночная книга или консенсус `MARKET_AVG`). */
data class BasketballEntryPrice(
    val odds: BigDecimal,
    val bookmakerId: BookmakerId,
) {
    init {
        require(odds > BigDecimal.ONE) { "odds входа должен быть > 1.0" }
        require(bookmakerId.value.isNotBlank()) { "bookmakerId не может быть пустым" }
    }
}

interface BasketballStrategyPort {
    val descriptor: BasketballStrategyDescriptor

    /** Источник цены входа для отчёта: `quote_bookmaker` одиночной книги или `MARKET_AVG`. */
    val priceSource: BookmakerId

    fun assess(fixtureId: FixtureId, quotes: List<BasketballQuote>, asOf: Instant): BasketballAssessment?

    fun entryPrice(
        fixtureId: FixtureId,
        market: BasketballMarketKey,
        selection: Selection,
        quotes: List<BasketballQuote>,
        asOf: Instant,
    ): BasketballEntryPrice?
}

data class BasketballStrategyConfig(
    override val name: String,
    override val version: String,
    val quoteBookmaker: BookmakerId,
    val params: Map<String, String> = emptyMap(),
) : BasketballStrategySpec {
    init {
        require(name.isNotBlank()) { "descriptor.name не может быть пустым" }
        require(version.isNotBlank()) { "descriptor.version не может быть пустой" }
        require(quoteBookmaker.value.isNotBlank()) { "quote_bookmaker не может быть пустым" }
    }

    companion object {
        const val STUB_NAME = "stub-basketball-home-ml"
        const val SCHEMA_VERSION = "basketball-strategy-config-v1"
    }
}

package com.example.doer.shared.basketball

import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import java.math.BigDecimal
import java.time.Instant

/**
 * Нормализованная закрывающая котировка баскетбольного события
 * (`REQ-FEED-014`): `Snapshot.CLOSING`, `asOf = kickoff`,
 * `asOfKnown = true`; `clvEligible` — принадлежность группе эталона
 * (событие + рынок/линия + полная 2-way котировка ≥3 букмекеров).
 *
 * Value-тип в `shared.basketball`: котировка читается и `feed`, и `strategy`,
 * поэтому не должна создавать зависимость `strategy` → `feed` (`ADR-0050`).
 */
data class BasketballQuote(
    val bookmakerId: BookmakerId,
    val fixtureId: FixtureId,
    val market: BasketballMarketKey,
    val selection: Selection,
    val snapshot: Snapshot,
    val odds: BigDecimal,
    val kickoff: Instant,
    val asOf: Instant,
    val asOfKnown: Boolean,
    val clvEligible: Boolean = false,
) {
    init {
        require(bookmakerId.value.isNotBlank()) { "bookmakerId не может быть пустым" }
        require(market.allows(selection)) { "исход $selection не относится к рынку $market" }
        require(odds > BigDecimal.ONE) { "odds должен быть > 1.0" }
        require(snapshot == Snapshot.CLOSING) { "в первом срезе MVP-0b только CLOSING-котировки" }
        require(asOf == kickoff) { "asOf закрытия должен совпадать с kickoff" }
    }
}

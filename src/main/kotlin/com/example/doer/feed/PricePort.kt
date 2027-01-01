// src/main/kotlin/com/example/doer/feed/PricePort.kt
package com.example.doer.feed

import com.example.doer.shared.BookmakerId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Quote
import java.time.Duration
import java.time.Instant

/**
 * Последняя известная цена на момент [asOf].
 *
 * В текущем контуре читается из архива. Позже эта же сигнатура обслуживает polling площадок —
 * шов под line shopping (H3b) и арбитраж (H3a), ADR-0014.
 *
 * [asOf] обязателен: point-in-time нельзя обойти, не сломав компиляцию (REQ-FEED-005).
 * Снимок CLOSING не возвращается раньше закрытия рынка.
 *
 * [bookmakerId] — источник котировки (`BookmakerId`, ADR-0021), не площадка исполнения;
 * площадка задаётся отдельно в `VenuePort`.
 *
 * [maxAge] — граница устаревания. В пакетном режиме не используется; в live
 * котировка старше границы считается непригодной. Оставлен в контракте сейчас,
 * чтобы потом не менять сигнатуру у всех вызывающих.
 */
interface PricePort {
    fun latest(
        bookmakerId: BookmakerId,
        fixtureId: FixtureId,
        market: Market,
        asOf: Instant,
        maxAge: Duration? = null,
    ): List<Quote>
}
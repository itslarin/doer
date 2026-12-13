// src/main/kotlin/com/example/doer/ledger/LedgerPort.kt
package com.example.doer.ledger

import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId
import java.math.BigDecimal

/** Состояние портфеля для сайзинга. Только уже рассчитанные позиции. */
data class PortfolioSnapshot(
    val bankroll: Money,
    val peak: Money,
    val drawdown: BigDecimal,
    val losingStreak: Int,
)

/**
 * Append-only учёт. Методов изменения и удаления нет намеренно: неизменяемость
 * обеспечивается отсутствием операций, а не проверкой внутри реализации.
 *
 * Все проекции — свёртка событий.Bankroll не хранится как мутабельное поле.
 *
 * Закрытый конверт (ADR-0006): события пополнения не существует. Начальные средства
 * входят единственным genesis-событием EnvelopeOpened, повторное открытие запрещено.
 * Исчерпание конверта — останов, не докапитализация.
 *
 * available = bankroll площадки − резерв под несматченные заявки.
 * Сайзинг работает от available, экспозиция считается по сматченному.
 */
interface LedgerPort {
    fun append(event: LedgerEvent)

    /** Полный поток для пересборки проекций и аудита. */
    fun events(): Sequence<LedgerEvent>

    fun bankroll(): Money
    fun available(venue: VenueId): Money
    fun reserved(venue: VenueId): Money

    /** net и gross по событию: независимые ставки на один матч коррелированы. */
    fun exposure(fixture: FixtureId): Exposure

    fun portfolio(): PortfolioSnapshot
}
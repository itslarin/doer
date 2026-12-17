// src/main/kotlin/com/example/doer/ledger/LedgerPort.kt
package com.example.doer.ledger

import com.example.doer.shared.AccountId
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
 * Append-only учёт в разрезе счёта. Методов изменения и удаления нет намеренно:
 * неизменяемость обеспечивается отсутствием операций, а не проверкой внутри реализации.
 *
 * Все проекции — свёртка событий счёта (`event.accountId`); Bankroll не хранится как
 * мутабельное поле. Кросс-счётных проекций нет (`ADR-0017`).
 *
 * Закрытый конверт каждого счёта (ADR-0006 в редакции ADR-0017): события пополнения
 * не существует. Начальные средства входят единственным genesis-событием EnvelopeOpened
 * на счёт, повторное открытие запрещено. Исчерпание счёта — останов, не докапитализация.
 * Пополнение и переводы между счетами невыразимы.
 *
 * available = bankroll счёта − резерв под несматченные заявки.
 * Сайзинг работает от available, экспозиция считается по сматченному.
 */
interface LedgerPort {
    /** Событие несёт accountId; запись без счёта невыразима. */
    fun append(event: LedgerEvent)

    /** Полный поток событий счёта для пересборки проекций и аудита. */
    fun events(accountId: AccountId): Sequence<LedgerEvent>

    fun bankroll(accountId: AccountId): Money
    fun available(accountId: AccountId, venueId: VenueId): Money
    fun reserved(accountId: AccountId, venueId: VenueId): Money

    /** net и gross по событию счёта: независимые ставки на один матч коррелированы. */
    fun exposure(accountId: AccountId, fixtureId: FixtureId): Exposure

    fun portfolio(accountId: AccountId): PortfolioSnapshot
}
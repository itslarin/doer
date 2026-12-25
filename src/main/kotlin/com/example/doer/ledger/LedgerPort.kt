// src/main/kotlin/com/example/doer/ledger/LedgerPort.kt
package com.example.doer.ledger

import com.example.doer.shared.AccountId
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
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
 * Незавершённый ордер счёта (не терминальный и не расчитанный): используется
 * risk-гейтом (`CONCURRENT_ORDERS`) и стопом счёта (ADR-0027).
 */
data class OpenOrder(
    val orderId: OrderId,
    val venueId: VenueId,
    val remainingReserved: Money,
    val matched: Money,
)

/**
 * Снимок проекций счёта под локом его якоря в одной транзакции (ADR-0025, Q-0022).
 * [append] пишет событие в ту же транзакцию; снимок проекций обновляется только
 * повторным вызовом/новой транзакцией, а не после [append].
 * Внешние вызовы (площадка, сеть) внутри блока запрещены.
 */
interface LedgerTransaction {
    fun bankroll(): Money
    fun available(venueId: VenueId): Money
    fun reserved(venueId: VenueId): Money
    fun exposure(fixtureId: FixtureId): Exposure
    fun portfolio(): PortfolioSnapshot
    fun openOrders(): List<OpenOrder>
    fun append(event: LedgerEvent)
}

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

    /**
     * Одна транзакция БД под локом якоря счёта: `SELECT … FOR UPDATE` якоря →
     * fold событий счёта по `commit_seq` → [block]. Граница check-and-reserve:
     * проверка Available/лимитов и append резерва видят одно состояние счёта.
     */
    fun <T> inAccountTransaction(
        accountId: AccountId,
        block: (LedgerTransaction) -> T,
    ): T

    /** Полный поток событий счёта для пересборки проекций и аудита. */
    fun events(accountId: AccountId): Sequence<LedgerEvent>

    fun bankroll(accountId: AccountId): Money
    fun available(accountId: AccountId, venueId: VenueId): Money
    fun reserved(accountId: AccountId, venueId: VenueId): Money

    /** net и gross по событию счёта: независимые ставки на один матч коррелированы. */
    fun exposure(accountId: AccountId, fixtureId: FixtureId): Exposure

    fun portfolio(accountId: AccountId): PortfolioSnapshot
}
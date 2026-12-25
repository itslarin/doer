package com.example.doer.ledger.domain

import com.example.doer.ledger.OpenOrder
import com.example.doer.ledger.PortfolioSnapshot
import com.example.doer.shared.AccountId
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.LegIntent
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Проекции ledger одного счёта как чистая свёртка потока событий (NFR-03, ADR-0017,
 * семантика исполнения зафиксирована ADR-0025):
 *  * EnvelopeOpened увеличивает Bankroll; второго genesis не бывает (схема).
 *  * FundsReserved/FundsReleased двигают резерв ордера и venue; резерв — не риск,
 *    но недоступен; Bankroll не меняют.
 *  * Fill (ORDER_PARTIALLY_FILLED/ORDER_FILLED) переводит filled из резерва в позицию:
 *    Bankroll уменьшается на filled, резерв ордера уменьшается на filled.
 *    Поле `filled` — инкремент объёма этого исполнения, не накопительный итог.
 *  * Терминальный ORDER_FILLED освобождает избыточный остаток резерва ордера.
 *  * Отмена/истечение ордера освобождают оставшийся резерв этого ордера; явный
 *    FundsReleased тоже освобождает резерв (идемпотентно не ниже нуля).
 *  * PositionSettled возвращает payout в Bankroll; profit задаёт серию убытков;
 *    PositionVoided возвращает returned; оба закрывают экспозицию и остаток резерва.
 *  * Fee/Withdrawal уменьшают Bankroll; FundsAllocated/FundsReturned сумму счёта
 *    не меняют (перетоки между venue-субсчетами, ADR-0017).
 *
 * Available(venue) = Bankroll − суммарный Reserved счёта: единый пул счёта на все
 * площадки (MVP-0; per-venue субсчета — отдельное решение, ADR-0025).
 *
 * Exposure: сумма открытых matched-позиций по событию (net = gross, консервативно;
 * взвешивание корреляций — открытый Q-0015, арбитраж вне MVP-0).
 */
class LedgerState internal constructor(
    private val bankrollValue: BigDecimal,
    private val peakValue: BigDecimal,
    private val losingStreakValue: Int,
    private val reservedByVenue: Map<VenueId, BigDecimal>,
    private val openExposureByFixture: Map<FixtureId, BigDecimal>,
    private val openOrdersValue: List<OpenOrder>,
) {
    private val totalReserved: BigDecimal =
        reservedByVenue.values.fold(BigDecimal.ZERO, BigDecimal::add)

    fun bankroll(): Money = Money(bankrollValue)

    fun reserved(venueId: VenueId): Money =
        Money(reservedByVenue[venueId] ?: BigDecimal.ZERO)

    fun available(venueId: VenueId): Money = Money(bankrollValue - totalReserved)

    fun exposure(fixtureId: FixtureId): Exposure {
        val open = openExposureByFixture[fixtureId] ?: BigDecimal.ZERO
        return Exposure(net = Money(open), gross = Money(open))
    }

    fun portfolio(): PortfolioSnapshot = PortfolioSnapshot(
        bankroll = Money(bankrollValue),
        peak = Money(peakValue),
        drawdown = if (peakValue.signum() > 0) {
            peakValue.subtract(bankrollValue).max(BigDecimal.ZERO)
                .divide(peakValue, 8, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        },
        losingStreak = losingStreakValue,
    )

    /** Незавершённые ордера счёта в детерминированном порядке. */
    fun openOrders(): List<OpenOrder> = openOrdersValue
}

object LedgerFold {
    private val ZERO = BigDecimal.ZERO

    private class TrackedOrder(
        var venueId: VenueId,
        var leg: LegIntent? = null,
        var reserved: BigDecimal = ZERO,
        var matched: BigDecimal = ZERO,
        var settled: Boolean = false,
        var placed: Boolean = false,
        var terminal: Boolean = false,
    )

    private class Accumulator {
        var bankroll: BigDecimal = ZERO
        var peak: BigDecimal = ZERO
        var losingStreak: Int = 0
        val reservedByVenue = mutableMapOf<VenueId, BigDecimal>()
        val orders = mutableMapOf<OrderId, TrackedOrder>()

        fun changeBankroll(delta: BigDecimal, inflow: Boolean = false) {
            bankroll = bankroll.add(delta)
            if (inflow && bankroll > peak) peak = bankroll
        }

        fun order(orderId: OrderId, venueId: VenueId): TrackedOrder =
            orders.getOrPut(orderId) { TrackedOrder(venueId) }.also { it.venueId = venueId }

        fun addReserved(orderId: OrderId, venueId: VenueId, amount: BigDecimal) {
            val tracked = order(orderId, venueId)
            tracked.reserved = tracked.reserved.add(amount)
            reservedByVenue[venueId] = (reservedByVenue[venueId] ?: ZERO).add(amount)
        }

        fun releaseReserved(orderId: OrderId, venueId: VenueId, amount: BigDecimal) {
            val tracked = orders[orderId]
            val releasedFromOrder = if (tracked != null) {
                val release = minOf(amount, tracked.reserved).max(ZERO)
                tracked.reserved = tracked.reserved.subtract(release)
                release
            } else {
                amount.max(ZERO)
            }
            val current = reservedByVenue[venueId] ?: ZERO
            reservedByVenue[venueId] = current.subtract(releasedFromOrder).max(ZERO)
        }

        fun releaseRemaining(orderId: OrderId, venueId: VenueId) {
            val tracked = orders[orderId] ?: return
            if (tracked.reserved.signum() <= 0) return
            val remaining = tracked.reserved
            tracked.reserved = ZERO
            val current = reservedByVenue[venueId] ?: ZERO
            reservedByVenue[venueId] = current.subtract(remaining).max(ZERO)
        }

        fun fill(event: VenueLedgerEvent, orderId: OrderId, filled: BigDecimal, isFinal: Boolean) {
            val tracked = order(orderId, event.venueId)
            // Резерв под исполненную часть переходит в позицию; без предварительного
            // резерва списание всё равно уменьшает Bankroll (консервативно).
            releaseReserved(orderId, event.venueId, filled)
            tracked.matched = tracked.matched.add(filled)
            if (isFinal) {
                // ORDER_FILLED терминален: избыточный остаток резерва не зависает.
                releaseRemaining(orderId, event.venueId)
            }
            changeBankroll(filled.negate())
        }
    }

    fun fold(events: Iterable<LedgerEvent>): LedgerState {
        val state = Accumulator()
        events.forEach { event -> state.apply(event) }
        val exposureByFixture = mutableMapOf<FixtureId, BigDecimal>()
        state.orders.values.forEach { order ->
            val leg = order.leg
            if (!order.settled && leg != null && order.matched.signum() > 0) {
                exposureByFixture.merge(leg.fixtureId, order.matched, BigDecimal::add)
            }
        }
        val openOrders = state.orders.mapNotNull { (orderId, order) ->
            if (order.terminal || order.settled) return@mapNotNull null
            if (!order.placed && order.reserved.signum() <= 0) return@mapNotNull null
            OpenOrder(
                orderId = orderId,
                venueId = order.venueId,
                remainingReserved = Money(order.reserved),
                matched = Money(order.matched),
            )
        }.sortedBy { it.orderId.value }
        return LedgerState(
            bankrollValue = state.bankroll,
            peakValue = state.peak,
            losingStreakValue = state.losingStreak,
            reservedByVenue = state.reservedByVenue.toMap(),
            openExposureByFixture = exposureByFixture.toMap(),
            openOrdersValue = openOrders,
        )
    }

    private fun Accumulator.apply(event: LedgerEvent) {
        when (event) {
            is LedgerEvent.EnvelopeOpened -> changeBankroll(event.amount.units, inflow = true)
            is VenueLedgerEvent.FundsReserved ->
                addReserved(event.orderId, event.venueId, event.amount.units)
            is VenueLedgerEvent.FundsReleased ->
                releaseReserved(event.orderId, event.venueId, event.amount.units)
            is VenueLedgerEvent.OrderPlaced -> {
                val tracked = order(event.orderId, event.venueId)
                tracked.leg = event.leg
                tracked.placed = true
            }
            is VenueLedgerEvent.OrderPartiallyFilled ->
                fill(event, event.orderId, event.filled.units, isFinal = false)
            is VenueLedgerEvent.OrderFilled -> {
                fill(event, event.orderId, event.filled.units, isFinal = true)
                order(event.orderId, event.venueId).terminal = true
            }
            is VenueLedgerEvent.OrderCancelled -> {
                releaseRemaining(event.orderId, event.venueId)
                orders[event.orderId]?.terminal = true
            }
            is VenueLedgerEvent.OrderExpired -> {
                releaseRemaining(event.orderId, event.venueId)
                orders[event.orderId]?.terminal = true
            }
            is VenueLedgerEvent.PositionSettled -> {
                order(event.orderId, event.venueId).settled = true
                releaseRemaining(event.orderId, event.venueId)
                changeBankroll(event.payout.units, inflow = true)
                losingStreak = if (event.profit.units.signum() < 0) losingStreak + 1 else 0
            }
            is VenueLedgerEvent.PositionVoided -> {
                order(event.orderId, event.venueId).settled = true
                releaseRemaining(event.orderId, event.venueId)
                changeBankroll(event.returned.units, inflow = true)
            }
            is VenueLedgerEvent.Fee -> changeBankroll(event.amount.units.negate())
            is VenueLedgerEvent.FundsAllocated -> Unit // сумма счёта не меняется (ADR-0017)
            is VenueLedgerEvent.FundsReturned -> Unit
            is VenueLedgerEvent.Withdrawal -> changeBankroll(event.amount.units.negate())
        }
    }
}

package com.example.doer.report.internal.domain

import com.example.doer.ledger.LedgerProjections
import com.example.doer.report.AccountMetrics
import com.example.doer.report.ReportPeriod
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.VenueLedgerEvent
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/**
 * Чистый расчёт метрик счёта за окно `[from, to)` из событий его Ledger
 * (`REQ-REPORT-001`, `REQ-REPORT-003`, `ADR-0028`). События приходят в порядке
 * `commit_seq` только одного счёта; период фильтруется по `occurredAt`.
 */
object AccountMetricsCalculator {
    private const val SCALE = 6
    private val ZERO = BigDecimal.ZERO

    fun calculate(
        events: List<LedgerEvent>,
        period: ReportPeriod,
        autoResolutionShare: BigDecimal? = null,
    ): AccountMetrics {
        if (autoResolutionShare != null) {
            require(autoResolutionShare >= ZERO && autoResolutionShare <= BigDecimal.ONE) {
                "autoResolutionShare вне [0,1]"
            }
        }
        val openingBankroll = LedgerProjections.bankroll(events.filter { it.occurredAt.isBefore(period.from) })
        val closingBankroll = LedgerProjections.bankroll(events.filter { it.occurredAt.isBefore(period.to) })
        val windowEvents = events.filter { inWindow(it.occurredAt, period) }

        val realizedPnl = realizedPnlBetween(events, period.from, period.to)
        val turnover = turnover(events, windowEvents, period.to)
        val roi = if (turnover.signum() > 0) {
            realizedPnl.divide(turnover, SCALE, RoundingMode.HALF_UP)
        } else {
            null
        }

        val maxDrawdown = maxDrawdown(events, period)

        val placed = windowEvents.filterIsInstance<VenueLedgerEvent.OrderPlaced>()
        val placedIds = placed.map { it.orderId }.toSet()
        val placedVolume = placed.fold(ZERO) { acc, order -> acc.add(order.leg.stake.units) }
        val filledVolume = fillsByOrder(windowEvents).entries
            .filter { it.key in placedIds }
            .fold(ZERO) { acc, entry -> acc.add(entry.value) }
        val fillRate = if (placedVolume.signum() > 0) {
            filledVolume.divide(placedVolume, SCALE, RoundingMode.HALF_UP)
        } else {
            null
        }

        return AccountMetrics(
            openingBankroll = openingBankroll,
            closingBankroll = closingBankroll,
            realizedPnl = Money(realizedPnl),
            turnover = Money(turnover),
            roi = roi,
            maxDrawdown = maxDrawdown,
            fillRate = fillRate,
            placedVolume = Money(placedVolume),
            filledVolume = Money(filledVolume),
            ordersPlaced = placed.size,
            autoResolutionShare = autoResolutionShare,
        )
    }

    private fun inWindow(at: Instant, period: ReportPeriod): Boolean =
        !at.isBefore(period.from) && at.isBefore(period.to)

    private fun realizedPnlBetween(events: List<LedgerEvent>, from: Instant, to: Instant): BigDecimal {
        var pnl = ZERO
        for (event in events) {
            if (event.occurredAt.isBefore(from) || !event.occurredAt.isBefore(to)) continue
            when (event) {
                is VenueLedgerEvent.PositionSettled -> pnl = pnl.add(event.profit.units)
                is VenueLedgerEvent.Fee -> pnl = pnl.subtract(event.amount.units)
                else -> Unit
            }
        }
        return pnl
    }

    private fun turnover(
        events: List<LedgerEvent>,
        windowEvents: List<LedgerEvent>,
        to: Instant,
    ): BigDecimal {
        val settledOrderIds = linkedSetOf<OrderId>()
        val voidedReturned = mutableMapOf<OrderId, BigDecimal>()
        for (event in windowEvents) {
            when (event) {
                is VenueLedgerEvent.PositionSettled -> settledOrderIds += event.orderId
                is VenueLedgerEvent.PositionVoided -> {
                    settledOrderIds += event.orderId
                    voidedReturned[event.orderId] = event.returned.units
                }
                else -> Unit
            }
        }
        if (settledOrderIds.isEmpty()) return ZERO
        val fills = fillsByOrder(events.filter { it.occurredAt.isBefore(to) })
        return settledOrderIds.fold(ZERO) { acc, orderId ->
            acc.add(voidedReturned[orderId] ?: fills[orderId] ?: ZERO)
        }
    }

    private fun fillsByOrder(events: List<LedgerEvent>): Map<OrderId, BigDecimal> {
        val result = mutableMapOf<OrderId, BigDecimal>()
        for (event in events) {
            when (event) {
                is VenueLedgerEvent.OrderPartiallyFilled ->
                    result.merge(event.orderId, event.filled.units, BigDecimal::add)
                is VenueLedgerEvent.OrderFilled ->
                    result.merge(event.orderId, event.filled.units, BigDecimal::add)
                else -> Unit
            }
        }
        return result
    }

    private fun maxDrawdown(events: List<LedgerEvent>, period: ReportPeriod): BigDecimal {
        val prefix = events.filter { it.occurredAt.isBefore(period.from) }.toMutableList()
        var max = LedgerProjections.drawdown(prefix)
        for (event in events) {
            if (!inWindow(event.occurredAt, period)) continue
            prefix.add(event)
            val drawdown = LedgerProjections.drawdown(prefix)
            if (drawdown > max) max = drawdown
        }
        return max
    }
}

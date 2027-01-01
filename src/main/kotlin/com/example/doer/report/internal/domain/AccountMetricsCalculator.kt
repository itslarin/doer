package com.example.doer.report.internal.domain

import com.example.doer.ledger.LedgerProjections
import com.example.doer.report.AccountMetrics
import com.example.doer.report.M4GoalProgress
import com.example.doer.report.ReportPeriod
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.VenueLedgerEvent
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneOffset

/**
 * Чистый расчёт метрик счёта за окно `[from, to)` из событий его Ledger
 * (`REQ-REPORT-001`, `REQ-REPORT-003`, `ADR-0028`). События приходят в порядке
 * `commit_seq` только одного счёта; период фильтруется по `occurredAt`.
 */
object AccountMetricsCalculator {
    private const val SCALE = 6
    private val ZERO = BigDecimal.ZERO

    /** Цель M4 из `00-vision.md`; paper-единицы до Q-0008. */
    val M4_TARGET_MONTHLY_AVERAGE: Money = Money.of("50000")
    const val M4_HORIZON_MONTHS: Int = 12
    const val M4_NOTE: String =
        "Цель M4 — наблюдение на горизонте 12+ полных UTC-месяцев, не квота; " +
            "денежные значения в paper-единицах до Q-0008 (ADR-0005, ADR-0028)."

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

    /**
     * Цель M4 на счёт: полные UTC-календарные месяцы, целиком лежащие в
     * `[genesisAt, period.to)`; неполный первый месяц не входит (`ADR-0028`).
     */
    fun m4(events: List<LedgerEvent>, period: ReportPeriod): M4GoalProgress {
        val genesisAt = events.filterIsInstance<LedgerEvent.EnvelopeOpened>().firstOrNull()?.occurredAt
            ?: return M4GoalProgress(
                targetMonthlyAverage = M4_TARGET_MONTHLY_AVERAGE,
                horizonMonths = M4_HORIZON_MONTHS,
                observedMonths = 0,
                averageMonthlyPnl = null,
                horizonReached = false,
                note = M4_NOTE,
            )
        var monthStart = monthStartOf(genesisAt)
        if (monthStart.isBefore(genesisAt)) {
            monthStart = plusMonth(monthStart)
        }
        val monthlyPnls = mutableListOf<BigDecimal>()
        while (true) {
            val monthEnd = plusMonth(monthStart)
            if (monthEnd.isAfter(period.to)) break
            monthlyPnls += realizedPnlBetween(events, monthStart, monthEnd)
            monthStart = monthEnd
        }
        val observed = monthlyPnls.size
        val average = if (observed == 0) {
            null
        } else {
            Money(
                monthlyPnls.fold(ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(observed.toLong()), SCALE, RoundingMode.HALF_UP),
            )
        }
        return M4GoalProgress(
            targetMonthlyAverage = M4_TARGET_MONTHLY_AVERAGE,
            horizonMonths = M4_HORIZON_MONTHS,
            observedMonths = observed,
            averageMonthlyPnl = average,
            horizonReached = observed >= M4_HORIZON_MONTHS,
            note = M4_NOTE,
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

    private fun monthStartOf(instant: Instant): Instant =
        instant.atZone(ZoneOffset.UTC).toLocalDate().withDayOfMonth(1)
            .atStartOfDay(ZoneOffset.UTC).toInstant()

    private fun plusMonth(instant: Instant): Instant =
        instant.atZone(ZoneOffset.UTC).plusMonths(1).toInstant()
}

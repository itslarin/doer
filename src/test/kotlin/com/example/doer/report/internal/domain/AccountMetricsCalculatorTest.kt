package com.example.doer.report.internal.domain

import com.example.doer.report.ReportPeriod
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class AccountMetricsCalculatorTest {
    private val account = AccountId("acc-1")
    private val venue = VenueId("PAPER")
    private val fixture = FixtureId("fixture-1")

    private fun genesis(at: String, amount: String = "300000") =
        LedgerEvent.EnvelopeOpened(Instant.parse(at), account, Money.of(amount))

    private fun leg(stake: String, odds: String = "2.0") = LegIntent(
        venueId = venue,
        fixtureId = fixture,
        market = Market.X1X2.toMarketKey(),
        selection = Selection.HOME,
        stake = Money.of(stake),
        minOdds = BigDecimal(odds),
    )

    private fun placed(at: String, orderId: String, stake: String, odds: String = "2.0") =
        VenueLedgerEvent.OrderPlaced(
            Instant.parse(at), account, venue, OrderId(orderId), BundleId("bundle-$orderId"),
            leg(stake, odds),
        )

    private fun filled(at: String, orderId: String, amount: String, odds: String = "2.0") =
        VenueLedgerEvent.OrderFilled(
            Instant.parse(at), account, venue, OrderId(orderId), Money.of(amount), BigDecimal(odds),
        )

    private fun partial(at: String, orderId: String, amount: String, odds: String = "2.0") =
        VenueLedgerEvent.OrderPartiallyFilled(
            Instant.parse(at), account, venue, OrderId(orderId), Money.of(amount), BigDecimal(odds),
        )

    private fun settled(at: String, orderId: String, payout: String, profit: String) =
        VenueLedgerEvent.PositionSettled(
            Instant.parse(at), account, venue, OrderId(orderId), Money.of(payout), Money.of(profit),
        )

    private fun voided(at: String, orderId: String, returned: String) =
        VenueLedgerEvent.PositionVoided(
            Instant.parse(at), account, venue, OrderId(orderId), Money.of(returned),
        )

    private fun fee(at: String, amount: String) =
        VenueLedgerEvent.Fee(Instant.parse(at), account, venue, null, Money.of(amount))

    private fun period(from: String = "2025-12-01T00:00:00Z", to: String = "2026-01-01T00:00:00Z") =
        ReportPeriod(Instant.parse(from), Instant.parse(to))

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, BigDecimal(expected).compareTo(actual.units), "ожидалось $expected, получено ${actual.units}")
    }

    private fun assertDecimal(expected: String, actual: BigDecimal?) {
        assertEquals(0, BigDecimal(expected).compareTo(actual), "ожидалось $expected, получено $actual")
    }

    @Test
    fun `прибыльная ставка с комиссией дает PnL оборот ROI fill rate и просадку`() {
        val events = listOf(
            genesis("2025-11-15T12:00:00Z"),
            placed("2025-12-05T10:00:00Z", "o1", "1000"),
            filled("2025-12-05T10:00:00Z", "o1", "1000"),
            settled("2025-12-10T12:00:00Z", "o1", "2000", "1000"),
            fee("2025-12-10T12:00:00Z", "50"),
        )
        val metrics = AccountMetricsCalculator.calculate(events, period())
        assertMoney("300000", metrics.openingBankroll)
        assertMoney("300950", metrics.closingBankroll)
        assertMoney("950", metrics.realizedPnl)
        assertMoney("1000", metrics.turnover)
        assertDecimal("0.95", metrics.roi)
        assertDecimal("0.00333333", metrics.maxDrawdown)
        assertDecimal("1", metrics.fillRate)
        assertMoney("1000", metrics.placedVolume)
        assertMoney("1000", metrics.filledVolume)
        assertEquals(1, metrics.ordersPlaced)
        assertNull(metrics.autoResolutionShare)
    }

    @Test
    fun `убыточный месяц фиксируется как отрицательный PnL и отрицательный ROI`() {
        val events = listOf(
            genesis("2025-11-15T12:00:00Z"),
            placed("2025-12-05T10:00:00Z", "o1", "1000"),
            filled("2025-12-05T10:00:00Z", "o1", "1000"),
            settled("2025-12-10T12:00:00Z", "o1", "0", "-1000"),
        )
        val metrics = AccountMetricsCalculator.calculate(events, period())
        assertMoney("-1000", metrics.realizedPnl)
        assertMoney("1000", metrics.turnover)
        assertDecimal("-1", metrics.roi)
        assertDecimal("0.00333333", metrics.maxDrawdown)
        assertMoney("299000", metrics.closingBankroll)
    }

    @Test
    fun `нет данных в окне — метрики null а не ноль`() {
        val events = listOf(genesis("2025-11-15T12:00:00Z"))
        val metrics = AccountMetricsCalculator.calculate(events, period())
        assertMoney("300000", metrics.openingBankroll)
        assertMoney("300000", metrics.closingBankroll)
        assertMoney("0", metrics.realizedPnl)
        assertMoney("0", metrics.turnover)
        assertNull(metrics.roi)
        assertNull(metrics.fillRate)
        assertNull(metrics.autoResolutionShare)
        assertEquals(0, metrics.ordersPlaced)
        assertDecimal("0", metrics.maxDrawdown)
    }

    @Test
    fun `частичное исполнение без расчета дает fill rate по объему и null ROI`() {
        val events = listOf(
            genesis("2025-11-15T12:00:00Z"),
            placed("2025-12-05T10:00:00Z", "o1", "1000"),
            partial("2025-12-05T10:00:00Z", "o1", "400"),
        )
        val metrics = AccountMetricsCalculator.calculate(events, period())
        assertMoney("400", metrics.filledVolume)
        assertMoney("1000", metrics.placedVolume)
        assertDecimal("0.4", metrics.fillRate)
        assertEquals(1, metrics.ordersPlaced)
        assertMoney("0", metrics.turnover)
        assertNull(metrics.roi)
        assertMoney("299600", metrics.closingBankroll)
    }

    @Test
    fun `возврат позиции дает оборот без прибыли`() {
        val events = listOf(
            genesis("2025-11-15T12:00:00Z"),
            placed("2025-12-05T10:00:00Z", "o1", "1000"),
            filled("2025-12-05T10:00:00Z", "o1", "1000"),
            voided("2025-12-12T12:00:00Z", "o1", "1000"),
        )
        val metrics = AccountMetricsCalculator.calculate(events, period())
        assertMoney("0", metrics.realizedPnl)
        assertMoney("1000", metrics.turnover)
        assertDecimal("0", metrics.roi)
        assertMoney("300000", metrics.closingBankroll)
        assertDecimal("0.00333333", metrics.maxDrawdown)
    }

    @Test
    fun `расчет до окна не входит в окно`() {
        val events = listOf(
            genesis("2025-09-01T00:00:00Z"),
            placed("2025-09-05T10:00:00Z", "o1", "1000"),
            filled("2025-09-05T10:00:00Z", "o1", "1000"),
            settled("2025-09-10T12:00:00Z", "o1", "1500", "500"),
        )
        val metrics = AccountMetricsCalculator.calculate(events, period())
        assertMoney("300500", metrics.openingBankroll)
        assertMoney("300500", metrics.closingBankroll)
        assertMoney("0", metrics.realizedPnl)
        assertMoney("0", metrics.turnover)
        assertNull(metrics.roi)
        assertNull(metrics.fillRate)
        assertEquals(0, metrics.ordersPlaced)
    }

    @Test
    fun `доля авто-разрешения валидируется в диапазоне`() {
        val events = listOf(genesis("2025-11-15T12:00:00Z"))
        val metrics = AccountMetricsCalculator.calculate(events, period(), BigDecimal("0.75"))
        assertDecimal("0.75", metrics.autoResolutionShare)
        assertNull(AccountMetricsCalculator.calculate(events, period(), null).autoResolutionShare)
        assertThrows(IllegalArgumentException::class.java) {
            AccountMetricsCalculator.calculate(events, period(), BigDecimal("1.1"))
        }
    }

    @Test
    fun `M4 считает только полные UTC-месяцы и неполный первый месяц исключает`() {
        val events = listOf(
            genesis("2025-01-15T12:00:00Z"),
            placed("2025-02-01T10:00:00Z", "o1", "100"),
            filled("2025-02-01T10:00:00Z", "o1", "100"),
            settled("2025-02-10T12:00:00Z", "o1", "600", "500"),
        )
        val oneMonth = AccountMetricsCalculator.m4(
            events,
            period("2025-01-01T00:00:00Z", "2025-03-01T00:00:00Z"),
        )
        assertEquals(1, oneMonth.observedMonths)
        assertMoney("500", oneMonth.averageMonthlyPnl!!)
        assertEquals(false, oneMonth.horizonReached)
        assertEquals(12, oneMonth.horizonMonths)
        assertMoney("50000", oneMonth.targetMonthlyAverage)

        val thirteenMonths = AccountMetricsCalculator.m4(
            events,
            period("2025-01-01T00:00:00Z", "2026-03-01T00:00:00Z"),
        )
        assertEquals(13, thirteenMonths.observedMonths)
        assertDecimal("38.461538", thirteenMonths.averageMonthlyPnl!!.units)
        assertEquals(true, thirteenMonths.horizonReached)

        val partialOnly = AccountMetricsCalculator.m4(
            events,
            period("2025-01-01T00:00:00Z", "2025-02-01T00:00:00Z"),
        )
        assertEquals(0, partialOnly.observedMonths)
        assertNull(partialOnly.averageMonthlyPnl)
        assertEquals(false, partialOnly.horizonReached)
    }

    @Test
    fun `M4 без genesis — нет наблюдений`() {
        val m4 = AccountMetricsCalculator.m4(emptyList(), period())
        assertEquals(0, m4.observedMonths)
        assertNull(m4.averageMonthlyPnl)
        assertEquals(false, m4.horizonReached)
        assertMoney("50000", m4.targetMonthlyAverage)
    }
}
package com.example.doer.exec.application

import com.example.doer.exec.OrderReservationService
import com.example.doer.exec.ReservationDecision
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.risk.internal.application.MinimalRiskControl
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.RiskReject
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class OrderReservationServiceTest {
    private val account = AccountId("0190f5e0-0000-7000-8000-000000000031")
    private val otherAccount = AccountId("0190f5e0-0000-7000-8000-000000000032")
    private val venue = VenueId("PAPER")
    private val fixture = FixtureId("f-1")
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val clock = ReplayClock(now)

    private fun seeded(): InMemoryLedgerPort = InMemoryLedgerPort().apply {
        append(LedgerEvent.EnvelopeOpened(now, account, Money.of("1000")))
        append(LedgerEvent.EnvelopeOpened(now, otherAccount, Money.of("100000")))
    }

    private fun bundle(stake: String, accountId: AccountId = account): BundleIntent = BundleIntent(
        bundleId = BundleId("b-1"),
        accountId = accountId,
        legs = listOf(
            LegIntent(
                venueId = venue,
                fixtureId = fixture,
                market = Market.X1X2.toMarketKey(),
                selection = Selection.HOME,
                stake = Money.of(stake),
                minOdds = BigDecimal("2.0"),
            ),
        ),
    )

    @Test
    fun `check-and-reserve резервирует ставку и уменьшает available`() {
        val ledger = seeded()
        val service = OrderReservationService(ledger, MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal.ONE), clock)

        val result = service.checkAndReserve(bundle("100"), OrderId("o-1"))
        val reserved = result as ReservationDecision.Reserved

        assertEquals(OrderId("o-1"), reserved.orderId)
        assertEquals(0, BigDecimal("100").compareTo(reserved.amount.units))
        assertEquals(0, BigDecimal("100").compareTo(ledger.reserved(account, venue).units))
        assertEquals(0, BigDecimal("900").compareTo(ledger.available(account, venue).units))
        val events = ledger.events(account).toList()
        assertTrue(events.last() is VenueLedgerEvent.FundsReserved)
        assertEquals(OrderId("o-1"), events.last().let { (it as VenueLedgerEvent.FundsReserved).orderId })
    }

    @Test
    fun `отказ risk-контроля не пишет событий и не меняет проекции`() {
        val ledger = seeded()
        val strict = MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal("0.01"))
        val service = OrderReservationService(ledger, strict, clock)
        val before = ledger.events(account).toList()

        val result = service.checkAndReserve(bundle("100"), OrderId("o-1"))

        assertEquals(RiskReject.STAKE_CAP, (result as ReservationDecision.Rejected).code)
        assertEquals(before, ledger.events(account).toList())
        assertEquals(0, BigDecimal("0").compareTo(ledger.reserved(account, venue).units))
        assertEquals(0, BigDecimal("1000").compareTo(ledger.available(account, venue).units))
    }

    @Test
    fun `нехватка available отклоняется без записи`() {
        val ledger = seeded()
        val service = OrderReservationService(ledger, MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal.ONE), clock)
        assertTrue(service.checkAndReserve(bundle("900"), OrderId("o-1")) is ReservationDecision.Reserved)
        val before = ledger.events(account).toList()

        val result = service.checkAndReserve(bundle("200"), OrderId("o-2"))

        assertEquals(RiskReject.INSUFFICIENT_AVAILABLE, (result as ReservationDecision.Rejected).code)
        assertEquals(before, ledger.events(account).toList())
        assertEquals(0, BigDecimal("900").compareTo(ledger.reserved(account, venue).units))
    }

    @Test
    fun `остановленный счёт не резервирует - ACCOUNT_STOPPED без событий`() {
        val ledger = seeded()
        val service = OrderReservationService(
            ledger,
            MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal.ONE),
            clock,
            com.example.doer.shared.AccountStatusReader { _, _ -> com.example.doer.shared.AccountStatus.STOPPED },
        )
        val before = ledger.events(account).toList()

        val result = service.checkAndReserve(bundle("100"), OrderId("o-1"))

        assertEquals(RiskReject.ACCOUNT_STOPPED, (result as ReservationDecision.Rejected).code)
        assertEquals(before, ledger.events(account).toList())
    }

    @Test
    fun `доступное другого счёта не резервируется`() {
        val ledger = seeded()
        val service = OrderReservationService(ledger, MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal.ONE), clock)
        val before = ledger.events(otherAccount).toList()

        // У счёта A 1000; пробуем 1500 — на B доступно 100000, но оно не участвует.
        val result = service.checkAndReserve(bundle("1500", account), OrderId("o-1"))

        assertEquals(RiskReject.INSUFFICIENT_AVAILABLE, (result as ReservationDecision.Rejected).code)
        assertEquals(before, ledger.events(otherAccount).toList())
        assertEquals(0, BigDecimal("0").compareTo(ledger.reserved(otherAccount, venue).units))
        assertEquals(0, BigDecimal("1000").compareTo(ledger.available(account, venue).units))
    }
}
package com.example.doer.control

import com.example.doer.control.internal.application.ControlService
import com.example.doer.exec.FeeModel
import com.example.doer.exec.OrderReservationService
import com.example.doer.exec.OrderView
import com.example.doer.exec.ReservationDecision
import com.example.doer.exec.VenuePort
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.risk.internal.application.MinimalRiskControl
import com.example.doer.shared.AccountId
import com.example.doer.shared.AccountStatus
import com.example.doer.shared.BundleId
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderHandle
import com.example.doer.shared.OrderId
import com.example.doer.shared.OrderRequest
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.RiskReject
import com.example.doer.shared.Selection
import com.example.doer.shared.UserId
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

class ControlStopStartTest {
    private class RecordingVenue(override val venueId: VenueId) : VenuePort {
        val cancelled = mutableListOf<OrderId>()
        override fun place(request: OrderRequest): OrderHandle = error("not used")
        override fun view(handle: OrderHandle): OrderView = error("not used")
        override fun cancel(handle: OrderHandle) {
            cancelled += handle.orderId
        }
        override fun fees(accountId: AccountId): FeeModel = error("not used")
        override fun reportedBalance(accountId: AccountId): Money = error("not used")
    }

    private val opener = UserId("0190f5e0-0000-7000-8000-000000000001")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000002")
    private val viewer = UserId("0190f5e0-0000-7000-8000-000000000003")
    private val store = InMemoryControlStore()
    private val configStore = InMemoryAccountConfigStore()
    private val ledger = InMemoryLedgerPort()
    private val clock = ReplayClock(Instant.parse("2026-12-25T10:00:00Z"))
    private val venueId = VenueId("PAPER")
    private val venue = RecordingVenue(venueId)
    private val delay = Duration.ofHours(1)

    private fun service(controlDelay: Duration? = delay) = ControlService(
        store = store,
        ledger = ledger,
        clock = clock,
        openAuthority = AccountOpenAuthority { it == opener },
        transactions = DirectTransactions,
        configStore = configStore,
        controlChangeDelay = controlDelay,
        venue = venue,
    )

    private fun openedAccount(): AccountId {
        listOf(opener, owner, viewer).forEach { store.createUser(it) }
        return (service().openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value.accountId
    }

    private fun leg(fixture: String) = LegIntent(
        venueId = venueId,
        fixtureId = FixtureId(fixture),
        market = Market.X1X2.toMarketKey(),
        selection = Selection.HOME,
        stake = Money.of("100"),
        minOdds = BigDecimal("2.0"),
    )

    private fun seedOpenAndMatchedOrder(account: AccountId) {
        val now = clock.now()
        // o-1: unmatched, резерв 100
        ledger.append(VenueLedgerEvent.FundsReserved(now, account, venueId, OrderId("o-1"), Money.of("100")))
        ledger.append(
            VenueLedgerEvent.OrderPlaced(now, account, venueId, OrderId("o-1"), BundleId("b-1"), leg("f-1")),
        )
        // o-2: сматчен (50), позиция доживает до расчёта
        ledger.append(VenueLedgerEvent.FundsReserved(now, account, venueId, OrderId("o-2"), Money.of("50")))
        ledger.append(
            VenueLedgerEvent.OrderPlaced(now, account, venueId, OrderId("o-2"), BundleId("b-2"), leg("f-2")),
        )
        ledger.append(
            VenueLedgerEvent.OrderFilled(now, account, venueId, OrderId("o-2"), Money.of("50"), BigDecimal("2.0")),
        )
    }

    private fun reservationService() = OrderReservationService(
        ledger,
        MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal.ONE),
        clock,
        store,
    )

    private fun bundle(account: AccountId, stake: String = "10") = BundleIntent(
        bundleId = BundleId("b-res"),
        accountId = account,
        legs = listOf(
            LegIntent(
                venueId = venueId,
                fixtureId = FixtureId("f-3"),
                market = Market.X1X2.toMarketKey(),
                selection = Selection.HOME,
                stake = Money.of(stake),
                minOdds = BigDecimal("2.0"),
            ),
        ),
    )

    @Test
    fun `стоп мгновенен - отменяет незавершённые ордера, освобождает резерв и не трогает matched`() {
        val account = openedAccount()
        val other = (service().openAccount(opener, owner, Money.of("500")) as ControlResult.Ok).value.accountId
        seedOpenAndMatchedOrder(account)
        // o-2 исполнен: его резерв 50 перешёл в позицию; остался резерв o-1 = 100
        assertEquals(0, BigDecimal("100").compareTo(ledger.reserved(account, venueId).units))
        assertEquals(AccountStatus.ACTIVE, service().accountStatus(account))

        val stopped = service().stopAccount(owner, account) as ControlResult.Ok
        assertEquals(AccountStatus.STOPPED, stopped.value.status)
        assertEquals(clock.now(), stopped.value.changedAt)
        assertEquals(AccountStatus.STOPPED, service().accountStatus(account))
        assertEquals(AccountStatus.ACTIVE, service().accountStatus(other))

        // ордер o-1 отменён и резерв освобождён; matched-позиция o-2 (50) осталась
        assertEquals(0.toBigDecimal(), ledger.reserved(account, venueId).units)
        assertEquals(0, BigDecimal("950").compareTo(ledger.available(account, venueId).units))
        val cancelled = ledger.events(account).filterIsInstance<VenueLedgerEvent.OrderCancelled>().toList()
        assertEquals(listOf(OrderId("o-1")), cancelled.map { it.orderId })
        assertEquals(listOf(OrderId("o-1")), venue.cancelled)
        val filled = ledger.events(account).filterIsInstance<VenueLedgerEvent.OrderFilled>().toList()
        assertEquals(listOf(OrderId("o-2")), filled.map { it.orderId })
        assertNotNull(store.statusRecord(account))
        assertEquals(1, store.accountStopsFor(setOf(owner)).count { it.accountId == account })
        assertTrue(ledger.inAccountTransaction(account) { it.openOrders().isEmpty() })

        // остановленный счёт не резервирует
        val before = ledger.events(account).toList()
        val rejected = reservationService().checkAndReserve(bundle(account), OrderId("o-3"))
        assertEquals(RiskReject.ACCOUNT_STOPPED, (rejected as ReservationDecision.Rejected).code)
        assertEquals(before, ledger.events(account).toList())
    }

    @Test
    fun `старт счёта отложен на control_change_delay`() {
        val account = openedAccount()
        val svc = service()
        svc.stopAccount(owner, account)
        val started = svc.startAccount(owner, account) as ControlResult.Ok
        assertEquals(clock.now().plus(delay), started.value.pendingStartAt)
        assertEquals(AccountStatus.STOPPED, svc.accountStatus(account))
        assertEquals(
            AccountStatus.STOPPED,
            svc.accountStatus(account, clock.now().plus(delay).minusSeconds(1)),
        )
        assertEquals(AccountStatus.ACTIVE, svc.accountStatus(account, clock.now().plus(delay)))

        clock.advanceTo(clock.now().plus(delay))
        assertEquals(AccountStatus.ACTIVE, svc.accountStatus(account))
        val reserved = reservationService().checkAndReserve(bundle(account), OrderId("o-3"))
        assertTrue(reserved is ReservationDecision.Reserved)
    }

    @Test
    fun `стоп отменяет ожидающий старт и остаётся мгновенным`() {
        val account = openedAccount()
        val svc = service()
        svc.stopAccount(owner, account)
        svc.startAccount(owner, account)
        clock.advanceTo(clock.now().plus(Duration.ofMinutes(10)))
        val stoppedAgain = svc.stopAccount(owner, account) as ControlResult.Ok
        assertNull(stoppedAgain.value.pendingStartAt)
        clock.advanceTo(clock.now().plus(Duration.ofHours(2)))
        assertEquals(AccountStatus.STOPPED, svc.accountStatus(account))
    }

    @Test
    fun `старт без control_change_delay отклоняется fail closed`() {
        val account = openedAccount()
        val noDelay = service(controlDelay = null)
        noDelay.stopAccount(owner, account)
        val rejected = noDelay.startAccount(owner, account)
        assertEquals(ControlReject.CONTROL_DELAY_NOT_CONFIGURED, (rejected as ControlResult.Rejected).code)
        assertEquals(AccountStatus.STOPPED, noDelay.accountStatus(account))
    }

    @Test
    fun `останавливать и запускать счёт может только WORK или OWNER`() {
        val account = openedAccount()
        val denied = service().stopAccount(viewer, account)
        assertEquals(ControlReject.ACCESS_DENIED, (denied as ControlResult.Rejected).code)
        assertEquals(AccountStatus.ACTIVE, service().accountStatus(account))
        assertNull(store.statusRecord(account))
    }
}
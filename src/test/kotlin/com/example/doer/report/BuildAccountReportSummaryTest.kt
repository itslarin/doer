package com.example.doer.report

import com.example.doer.control.AccountOpenAuthority
import com.example.doer.control.ControlResult
import com.example.doer.control.DirectTransactions
import com.example.doer.control.InMemoryAccountConfigStore
import com.example.doer.control.InMemoryControlStore
import com.example.doer.control.internal.application.ControlService
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.report.internal.application.BuildAccountReport
import com.example.doer.report.internal.application.BuildAccountReportSummary
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.Selection
import com.example.doer.shared.UserId
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class BuildAccountReportSummaryTest {
    private val opener = UserId("0190f5e0-0000-7000-8000-000000000011")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000012")
    private val clock = ReplayClock(Instant.parse("2025-11-01T00:00:00Z"))
    private val period = ReportPeriod(
        Instant.parse("2025-12-01T00:00:00Z"),
        Instant.parse("2026-01-01T00:00:00Z"),
    )
    private val ledger = InMemoryLedgerPort()
    private val store = InMemoryControlStore()
    private val trackRecords = InMemoryTrackRecordStore()
    private val control: ControlService

    init {
        store.createUser(opener)
        store.createUser(owner)
        control = ControlService(
            store = store,
            ledger = ledger,
            clock = clock,
            openAuthority = AccountOpenAuthority { it == opener },
            transactions = DirectTransactions,
            configStore = InMemoryAccountConfigStore(),
        )
    }

    private val venue = VenueId("PAPER")

    private fun open(amount: String): AccountId =
        (control.openAccount(opener, owner, Money.of(amount)) as ControlResult.Ok).value.accountId

    private fun builder() = BuildAccountReport(
        ledger = ledger,
        controlStore = store,
        trackRecords = trackRecords,
        clock = clock,
    )

    private fun bet(accountId: AccountId, orderId: String, stake: String, profit: String) {
        val at = Instant.parse("2025-12-05T10:00:00Z")
        val leg = LegIntent(
            venueId = venue,
            fixtureId = FixtureId("fixture-1"),
            market = Market.X1X2.toMarketKey(),
            selection = Selection.HOME,
            stake = Money.of(stake),
            minOdds = BigDecimal("2.0"),
        )
        ledger.append(
            VenueLedgerEvent.OrderPlaced(at, accountId, venue, OrderId(orderId), BundleId("b-$orderId"), leg),
        )
        ledger.append(
            VenueLedgerEvent.OrderFilled(at, accountId, venue, OrderId(orderId), Money.of(stake), BigDecimal("2.0")),
        )
        val payout = BigDecimal(stake).add(BigDecimal(profit)).toPlainString()
        ledger.append(
            VenueLedgerEvent.PositionSettled(
                at.plusSeconds(60), accountId, venue, OrderId(orderId), Money.of(payout), Money.of(profit),
            ),
        )
    }

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, BigDecimal(expected).compareTo(actual.units), "ожидалось $expected, получено ${actual.units}")
    }

    @Test
    fun `прибыль A не засчитывается B, сводка справочна и отчёты не меняются`() {
        val a = open("300000")
        val b = open("100000")
        bet(a, "oa", "100", "200")
        bet(b, "ob", "500", "-500")
        val reportA = builder().build(
            a,
            period,
            AccountM1Evidence(a, M1Status.GRANTED, certificateAdmission = null),
        )
        val reportB = builder().build(
            b,
            period,
            AccountM1Evidence(b, M1Status.REFUSED, listOf("ROI_BELOW_THRESHOLD")),
        )
        val snapshotA = reportA.copy()
        val snapshotB = reportB.copy()

        // M4: 2 полных месяца (ноябрь, декабрь) у каждого счёта свои
        assertEquals(2, reportA.m4.observedMonths)
        assertMoney("100", reportA.m4.averageMonthlyPnl!!)
        assertEquals(2, reportB.m4.observedMonths)
        assertMoney("-250", reportB.m4.averageMonthlyPnl!!)
        assertEquals(false, reportA.m4.horizonReached)
        assertEquals(false, reportB.m4.horizonReached)

        val summary = BuildAccountReportSummary().build(listOf(reportB, reportA), clock.now())
        assertEquals(period, summary.period)
        assertEquals(true, summary.referenceOnly)
        assertEquals(false, summary.admissionBasis)
        assertEquals(AccountReportsSummary.NOTICE, summary.notice)
        assertEquals(listOf(a, b).sortedBy { it.value }, summary.accounts.map { it.accountId })
        assertMoney("-300", summary.totalRealizedPnl)
        val rowA = summary.accounts.single { it.accountId == a }
        val rowB = summary.accounts.single { it.accountId == b }
        assertMoney("200", rowA.realizedPnl)
        assertMoney("-500", rowB.realizedPnl)
        assertEquals(M1Status.GRANTED, rowA.m1Status)
        assertEquals(M1Status.REFUSED, rowB.m1Status)
        assertMoney("100", rowA.m4AverageMonthlyPnl!!)
        assertMoney("-250", rowB.m4AverageMonthlyPnl!!)
        assertTrue(summary.accounts.size == 2)

        // сводка не меняет исходные отчёты счетов
        assertEquals(snapshotA, reportA)
        assertEquals(snapshotB, reportB)
    }

    @Test
    fun `сводка требует одно окно, уникальные счета и непустой список`() {
        val a = open("300000")
        val b = open("100000")
        val reportA = builder().build(a, period)
        val reportB = builder().build(b, period)
        val otherPeriod = ReportPeriod(
            Instant.parse("2026-01-01T00:00:00Z"),
            Instant.parse("2026-02-01T00:00:00Z"),
        )
        val summary = BuildAccountReportSummary()
        assertThrows(IllegalArgumentException::class.java) {
            summary.build(emptyList(), clock.now())
        }
        assertThrows(IllegalArgumentException::class.java) {
            summary.build(listOf(reportA, reportB.copy(period = otherPeriod)), clock.now())
        }
        assertThrows(IllegalArgumentException::class.java) {
            summary.build(listOf(reportA, reportA), clock.now())
        }
    }
}
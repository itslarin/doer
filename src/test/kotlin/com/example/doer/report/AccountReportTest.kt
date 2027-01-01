package com.example.doer.report

import com.example.doer.control.AccountOpenAuthority
import com.example.doer.control.ControlResult
import com.example.doer.control.DirectTransactions
import com.example.doer.control.InMemoryAccountConfigStore
import com.example.doer.control.InMemoryControlStore
import com.example.doer.control.internal.application.ControlService
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.report.internal.application.BuildAccountReport
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.UserId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class AccountReportTest {
    private val opener = UserId("0190f5e0-0000-7000-8000-000000000011")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000012")
    private val store = InMemoryControlStore()
    private val configStore = InMemoryAccountConfigStore()
    private val ledger = InMemoryLedgerPort()
    private val trackRecords = InMemoryTrackRecordStore()
    private val clock = ReplayClock(Instant.parse("2026-12-25T12:00:00Z"))
    private val period = ReportPeriod(
        Instant.parse("2026-12-01T00:00:00Z"),
        Instant.parse("2027-01-01T00:00:00Z"),
    )

    private fun service() = ControlService(
        store = store,
        ledger = ledger,
        clock = clock,
        openAuthority = AccountOpenAuthority { it == opener },
        transactions = DirectTransactions,
        configStore = configStore,
    )

    private fun builder() = BuildAccountReport(
        ledger = ledger,
        controlStore = store,
        trackRecords = trackRecords,
        clock = clock,
    )

    @Test
    fun `открытие счёта показывается отдельной строкой от счётчика касаний`() {
        store.createUser(opener)
        store.createUser(owner)
        val svc = service()
        val first = (svc.openAccount(opener, owner, Money.of("300000")) as ControlResult.Ok).value
        val report = builder().build(first.accountId, period)

        assertEquals(first.accountId, report.accountId)
        assertEquals(0, report.humanTouchesInWorkCycle)
        val row = report.opening
        assertNotNull(row)
        assertEquals(first.accountId, row!!.accountId)
        assertEquals(opener, row.actorId)
        assertEquals(owner, row.ownerId)
        assertEquals(clock.now(), row.openedAt)
        assertEquals(0, BigDecimal("300000").compareTo(row.genesisAmount.units))
        assertNull(row.relatedStoppedAccountId)

        // открытие второго счёта не меняет денежные проекции первого и его строку отчёта
        val second = (svc.openAccount(opener, owner, Money.of("100000")) as ControlResult.Ok).value
        val other = builder().build(second.accountId, period)
        assertTrue(other.opening != null)
        assertEquals(0, BigDecimal("300000").compareTo(ledger.bankroll(first.accountId).units))
        assertEquals(0, BigDecimal("100000").compareTo(ledger.bankroll(second.accountId).units))
        assertEquals(row, builder().build(first.accountId, period).opening)
    }
}

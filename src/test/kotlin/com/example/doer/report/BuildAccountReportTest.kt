package com.example.doer.report

import com.example.doer.control.AccountOpenAuthority
import com.example.doer.control.ControlResult
import com.example.doer.control.DirectTransactions
import com.example.doer.control.InMemoryAccountConfigStore
import com.example.doer.control.InMemoryControlStore
import com.example.doer.control.OpenedAccount
import com.example.doer.control.internal.application.ControlService
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.report.internal.application.BuildAccountReport
import com.example.doer.risk.CertificateAdmission
import com.example.doer.shared.AccountId
import com.example.doer.shared.AccountStatus
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.Selection
import com.example.doer.shared.SourceId
import com.example.doer.shared.UserId
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import com.example.doer.validate.internal.domain.GateM1
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class BuildAccountReportTest {
    private val opener = UserId("0190f5e0-0000-7000-8000-000000000011")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000012")
    private val clock = ReplayClock(Instant.parse("2026-12-25T12:00:00Z"))
    private val period = ReportPeriod(
        Instant.parse("2026-12-01T00:00:00Z"),
        Instant.parse("2027-01-01T00:00:00Z"),
    )
    private val ledger = InMemoryLedgerPort()
    private val store = InMemoryControlStore()
    private val configStore = InMemoryAccountConfigStore()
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
            configStore = configStore,
        )
    }

    private val venue = VenueId("PAPER")

    private fun open(amount: String): OpenedAccount =
        (control.openAccount(opener, owner, Money.of(amount)) as ControlResult.Ok).value

    private fun builder(autoResolution: AutoResolutionSource? = null) = BuildAccountReport(
        ledger = ledger,
        controlStore = store,
        trackRecords = trackRecords,
        clock = clock,
        autoResolution = autoResolution,
    )

    private fun bet(
        accountId: AccountId,
        orderId: String,
        stake: String,
        profit: String,
        at: String = "2026-12-26T10:00:00Z",
    ) {
        val instant = Instant.parse(at)
        val leg = LegIntent(
            venueId = venue,
            fixtureId = FixtureId("fixture-1"),
            market = Market.X1X2.toMarketKey(),
            selection = Selection.HOME,
            stake = Money.of(stake),
            minOdds = BigDecimal("2.0"),
        )
        ledger.append(
            VenueLedgerEvent.OrderPlaced(instant, accountId, venue, OrderId(orderId), BundleId("b-$orderId"), leg),
        )
        ledger.append(
            VenueLedgerEvent.OrderFilled(instant, accountId, venue, OrderId(orderId), Money.of(stake), BigDecimal("2.0")),
        )
        val payout = BigDecimal(stake).add(BigDecimal(profit)).toPlainString()
        ledger.append(
            VenueLedgerEvent.PositionSettled(
                instant.plusSeconds(60), accountId, venue, OrderId(orderId),
                Money.of(payout), Money.of(profit),
            ),
        )
    }

    private fun attribution(
        accountId: AccountId,
        id: String,
        source: String,
        outcome: TrackRecordOutcome,
        pnl: String = "0",
        turnover: String = "0",
        decision: StrategyDecision = StrategyDecision.COMPOSED,
    ) {
        trackRecords.append(
            TrackRecordRecord(
                recordId = id,
                accountId = accountId,
                sourceId = SourceId(source),
                strategyVersion = "v1",
                recommendationId = "rec-$id",
                recordedAt = Instant.parse("2026-12-26T12:00:00Z"),
                outcome = outcome,
                strategyDecision = decision,
                turnover = Money.of(turnover),
                realizedPnl = Money.of(pnl),
            ),
        )
    }

    @Test
    fun `отчёт счёта A не содержит метрик и track record счёта B`() {
        val a = open("300000").accountId
        val b = open("100000").accountId
        // счета открыты в 12:00; события и атрибуция — после, в том же окне
        val at = "2026-12-25T13:00:00Z"
        bet(a, "oa", "100", "200", at)
        bet(b, "ob", "500", "-500", at)
        attribution(a, "ra", "S1", TrackRecordOutcome.WON, pnl = "200", turnover = "100")
        attribution(b, "rb", "S1", TrackRecordOutcome.LOST, pnl = "-500", turnover = "500")
        attribution(b, "rc", "S2", TrackRecordOutcome.LOST, pnl = "-1", turnover = "1")

        val reportA = builder().build(a, period)
        assertEquals(a, reportA.accountId)
        // счёт открыт в окне (25 декабря), поэтому на начало окна банкролл равен нулю
        assertEquals(0, BigDecimal.ZERO.compareTo(reportA.metrics.openingBankroll.units))
        assertEquals(0, BigDecimal("300200").compareTo(reportA.metrics.closingBankroll.units))
        assertEquals(0, BigDecimal("200").compareTo(reportA.metrics.realizedPnl.units))
        assertEquals(0, BigDecimal("100").compareTo(reportA.metrics.turnover.units))
        assertEquals(1, reportA.metrics.ordersPlaced)
        assertEquals(listOf("S1"), reportA.trackRecord.sources.map { it.sourceId.value })
        assertEquals(1, reportA.trackRecord.sources.single().counts.won)
        assertEquals(0, reportA.trackRecord.sources.single().counts.lost)
        assertEquals(listOf("v1"), reportA.trackRecord.strategies.map { it.strategyVersion })
        assertEquals(1, reportA.trackRecord.strategies.single().composed)
        assertNotNull(reportA.opening)
        assertEquals(0, reportA.humanTouchesInWorkCycle)
        assertEquals(AccountStatus.ACTIVE, control.accountStatus(a))

        val reportB = builder().build(b, period)
        assertEquals(0, BigDecimal("-500").compareTo(reportB.metrics.realizedPnl.units))
        assertEquals(listOf("S1", "S2"), reportB.trackRecord.sources.map { it.sourceId.value })
        assertEquals(1, reportB.trackRecord.sources.first { it.sourceId.value == "S1" }.counts.lost)
        assertEquals(0, reportB.trackRecord.sources.first { it.sourceId.value == "S1" }.counts.won)
        assertNull(reportA.metrics.autoResolutionShare)
    }

    @Test
    fun `отчёт — наблюдение без побочных эффектов и строка открытия отдельно от касаний`() {
        val opened = open("300000")
        val eventsBefore = ledger.events(opened.accountId).toList()
        val openingBefore = store.opening(opened.accountId)
        val report = builder().build(opened.accountId, period)
        assertEquals(eventsBefore, ledger.events(opened.accountId).toList())
        assertEquals(openingBefore, store.opening(opened.accountId))
        assertNotNull(report.opening)
        assertEquals(opened.opening.actorId, report.opening!!.actorId)
        assertEquals(opened.opening.ownerId, report.opening.ownerId)
        assertEquals(0, report.humanTouchesInWorkCycle)
        assertEquals(AccountReport.NOTICE, report.notice)
        assertEquals("account-report-v1", report.schemaVersion)
    }

    @Test
    fun `M1 без свидетельства не оценен, свое свидетельство отражено, чужое отклоняется`() {
        val a = open("300000").accountId
        val b = open("100000").accountId
        val notEvaluated = builder().build(a, period).m1
        assertEquals(M1Status.NOT_EVALUATED, notEvaluated.status)
        assertEquals(emptyList<String>(), notEvaluated.refusalCodes)
        assertNull(notEvaluated.certificateAdmission)
        assertEquals(0, GateM1.MIN_ROI_NET.compareTo(notEvaluated.roiNetThreshold))
        assertEquals(a, notEvaluated.accountId)

        val evidence = AccountM1Evidence(
            accountId = a,
            status = M1Status.REFUSED,
            refusalCodes = listOf("LEAK_SUSPECTED"),
            certificateAdmission = CertificateAdmission.CertificateStale,
        )
        val evaluated = builder().build(a, period, evidence).m1
        assertEquals(M1Status.REFUSED, evaluated.status)
        assertEquals(listOf("LEAK_SUSPECTED"), evaluated.refusalCodes)
        assertEquals(CertificateAdmission.CertificateStale, evaluated.certificateAdmission)
        assertEquals(a, evaluated.accountId)

        assertThrows(IllegalArgumentException::class.java) {
            builder().build(a, period, evidence.copy(accountId = b))
        }
    }

    @Test
    fun `доля авто-разрешения null без источника и валидируется от источника`() {
        val a = open("300000").accountId
        assertNull(builder().build(a, period).metrics.autoResolutionShare)
        assertNull(
            builder(AutoResolutionSource { _, _ -> null }).build(a, period).metrics.autoResolutionShare,
        )
        val source = AutoResolutionSource { accountId, window ->
            assertEquals(a, accountId)
            assertEquals(period, window)
            BigDecimal("0.75")
        }
        assertEquals(
            0,
            BigDecimal("0.75").compareTo(builder(source).build(a, period).metrics.autoResolutionShare),
        )
        assertThrows(IllegalArgumentException::class.java) {
            builder(AutoResolutionSource { _, _ -> BigDecimal("1.5") }).build(a, period)
        }
        assertThrows(IllegalArgumentException::class.java) {
            builder(AutoResolutionSource { _, _ -> BigDecimal("-0.1") }).build(a, period)
        }
    }
}
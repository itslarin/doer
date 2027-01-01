package com.example.doer.report

import com.example.doer.report.internal.domain.M1Criteria
import com.example.doer.risk.CertificateAdmission
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.SourceId
import com.example.doer.validate.internal.domain.GateM1
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class ReportModelsTest {
    private val account = AccountId("acc-1")
    private val period = ReportPeriod(
        Instant.parse("2026-12-01T00:00:00Z"),
        Instant.parse("2027-01-01T00:00:00Z"),
    )

    private fun metrics(
        turnover: Money = Money.of("100"),
        roi: BigDecimal? = BigDecimal("0.1"),
        auto: BigDecimal? = null,
    ) = AccountMetrics(
        openingBankroll = Money.of("300000"),
        closingBankroll = Money.of("300000"),
        realizedPnl = Money.of("10"),
        turnover = turnover,
        roi = roi,
        maxDrawdown = BigDecimal.ZERO,
        fillRate = null,
        placedVolume = Money.ZERO,
        filledVolume = Money.ZERO,
        ordersPlaced = 0,
        autoResolutionShare = auto,
    )

    private fun report(
        accountId: AccountId = account,
        m1Account: AccountId = account,
    ) = AccountReport(
        reportId = "report-1",
        generatedAt = Instant.parse("2027-01-02T00:00:00Z"),
        accountId = accountId,
        period = period,
        metrics = metrics(),
        trackRecord = TrackRecordReport(emptyList(), emptyList()),
        m4 = M4GoalProgress(
            targetMonthlyAverage = Money.of("50000"),
            horizonMonths = 12,
            observedMonths = 0,
            averageMonthlyPnl = null,
            horizonReached = false,
            note = "наблюдение",
        ),
        m1 = M1Criteria.view(m1Account, null),
        opening = null,
        humanTouchesInWorkCycle = 0,
        notice = AccountReport.NOTICE,
    )

    @Test
    fun `окно отчёта требует from раньше to`() {
        assertThrows(IllegalArgumentException::class.java) {
            ReportPeriod(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z"))
        }
        assertEquals(period, ReportPeriod(period.from, period.to))
    }

    @Test
    fun `счётчики track record неотрицательны и согласованы`() {
        val counts = TrackRecordCounts(won = 1, lost = 2, notActionable = 3, unresolved = 4)
        assertEquals(10, counts.total)
        assertThrows(IllegalArgumentException::class.java) { TrackRecordCounts(won = -1) }
        assertThrows(IllegalArgumentException::class.java) {
            SourceTrackRecordRow(SourceId("S"), counts, total = 9)
        }
        assertEquals(10, SourceTrackRecordRow(SourceId("S"), counts, total = 10).total)
    }

    @Test
    fun `запись track record валидирует идентификаторы и деньги композиции`() {
        val base = TrackRecordRecord(
            recordId = "r-1",
            accountId = account,
            sourceId = SourceId("S"),
            strategyVersion = "v1",
            recommendationId = "rec-1",
            recordedAt = Instant.parse("2026-12-10T00:00:00Z"),
            outcome = TrackRecordOutcome.WON,
            strategyDecision = StrategyDecision.COMPOSED,
            turnover = Money.of("100"),
            realizedPnl = Money.of("50"),
        )
        assertEquals("S", base.sourceId.value)
        assertThrows(IllegalArgumentException::class.java) {
            base.copy(strategyDecision = StrategyDecision.REFUSED)
        }
        assertThrows(IllegalArgumentException::class.java) { base.copy(sourceId = SourceId(" ")) }
        assertThrows(IllegalArgumentException::class.java) { base.copy(recommendationId = "") }
        assertThrows(IllegalArgumentException::class.java) { base.copy(turnover = Money.of("-1")) }
    }

    @Test
    fun `строка стратегии требует roi ровно при положительном обороте и counts по composed`() {
        val counts = TrackRecordCounts(won = 1)
        val valid = StrategyTrackRecordRow(
            strategyVersion = "v1",
            recommendations = 3,
            composed = 1,
            refused = 1,
            counts = counts,
            turnover = Money.of("100"),
            realizedPnl = Money.of("10"),
            roi = BigDecimal("0.1"),
        )
        assertEquals("v1", valid.strategyVersion)
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(roi = null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(turnover = Money.ZERO, realizedPnl = Money.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(counts = TrackRecordCounts(won = 2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(recommendations = 1)
        }
    }

    @Test
    fun `цель M4 и метрики валидируют границы`() {
        assertThrows(IllegalArgumentException::class.java) {
            M4GoalProgress(
                targetMonthlyAverage = Money.of("50000"),
                horizonMonths = 12,
                observedMonths = 0,
                averageMonthlyPnl = null,
                horizonReached = true,
                note = "n",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            metrics(auto = BigDecimal("1.1"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            metrics(turnover = Money.of("-1"), roi = null)
        }
        assertNull(metrics(turnover = Money.of("0"), roi = null).roi)
    }

    @Test
    fun `отчёт счёта не принимает чужой M1 и невалидные поля`() {
        val valid = report()
        assertEquals("account-report-v1", valid.schemaVersion)
        assertThrows(IllegalArgumentException::class.java) {
            report(m1Account = AccountId("acc-2"))
        }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(humanTouchesInWorkCycle = -1) }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(notice = " ") }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(reportId = "") }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(schemaVersion = "v2") }
    }

    @Test
    fun `справочная сводка всегда referenceOnly и не является основанием допуска`() {
        val row = AccountSummaryRow(
            accountId = account,
            realizedPnl = Money.of("10"),
            closingBankroll = Money.of("300000"),
            m4AverageMonthlyPnl = null,
            m4HorizonReached = false,
            m1Status = M1Status.NOT_EVALUATED,
        )
        val summary = AccountReportsSummary(
            generatedAt = Instant.parse("2027-01-02T00:00:00Z"),
            period = period,
            accounts = listOf(row),
            totalRealizedPnl = Money.of("10"),
            notice = AccountReportsSummary.NOTICE,
        )
        assertEquals("account-report-summary-v1", summary.schemaVersion)
        assertEquals(true, summary.referenceOnly)
        assertEquals(false, summary.admissionBasis)
        assertThrows(IllegalArgumentException::class.java) { summary.copy(referenceOnly = false) }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(admissionBasis = true) }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(accounts = listOf(row, row)) }
    }

    @Test
    fun `критерии M1 берутся только из свидетельства своего счёта`() {
        assertEquals(GateM1.MIN_ROI_NET.compareTo(M1Criteria.ROI_NET_THRESHOLD), 0)
        val notEvaluated = M1Criteria.view(account, null)
        assertEquals(M1Status.NOT_EVALUATED, notEvaluated.status)
        assertEquals(emptyList<String>(), notEvaluated.refusalCodes)
        assertNull(notEvaluated.certificateAdmission)

        val evidence = AccountM1Evidence(
            accountId = account,
            status = M1Status.GRANTED,
            refusalCodes = listOf("ROI_BELOW_THRESHOLD"),
            certificateAdmission = CertificateAdmission.Admitted,
        )
        val view = M1Criteria.view(account, evidence)
        assertEquals(M1Status.GRANTED, view.status)
        assertEquals(listOf("ROI_BELOW_THRESHOLD"), view.refusalCodes)
        assertEquals(CertificateAdmission.Admitted, view.certificateAdmission)
        assertThrows(IllegalArgumentException::class.java) {
            M1Criteria.view(account, evidence.copy(accountId = AccountId("acc-2")))
        }
    }
}

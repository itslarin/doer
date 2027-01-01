package com.example.doer.report.internal.application

import com.example.doer.report.AccountReport
import com.example.doer.report.AccountReportsSummary
import com.example.doer.report.AccountSummaryRow
import com.example.doer.shared.Money
import java.time.Instant

/**
 * Справочная сводка по счетам из уже собранных отчётов за одно окно
 * (`REQ-REPORT-003`, `ADR-0020`, `ADR-0028`). Не читает Ledger/конфигурацию
 * счетов, не меняет отчёты; `referenceOnly=true`, `admissionBasis=false`.
 */
class BuildAccountReportSummary {
    fun build(reports: List<AccountReport>, generatedAt: Instant): AccountReportsSummary {
        require(reports.isNotEmpty()) { "сводка требует хотя бы один отчёт счёта" }
        val period = reports.first().period
        require(reports.all { it.period == period }) {
            "все отчёты сводки должны быть за одно окно"
        }
        val ordered = reports.sortedBy { it.accountId.value }
        val rows = ordered.map { report ->
            AccountSummaryRow(
                accountId = report.accountId,
                realizedPnl = report.metrics.realizedPnl,
                closingBankroll = report.metrics.closingBankroll,
                m4AverageMonthlyPnl = report.m4.averageMonthlyPnl,
                m4HorizonReached = report.m4.horizonReached,
                m1Status = report.m1.status,
            )
        }
        val total = ordered.fold(Money.ZERO) { acc, report -> acc + report.metrics.realizedPnl }
        return AccountReportsSummary(
            generatedAt = generatedAt,
            period = period,
            accounts = rows,
            totalRealizedPnl = total,
            referenceOnly = true,
            admissionBasis = false,
            notice = AccountReportsSummary.NOTICE,
        )
    }
}

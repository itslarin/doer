package com.example.doer.report

import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import java.time.Instant

data class AccountSummaryRow(
    val accountId: AccountId,
    val realizedPnl: Money,
    val closingBankroll: Money,
    val m4AverageMonthlyPnl: Money?,
    val m4HorizonReached: Boolean,
    val m1Status: M1Status,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
    }
}

/**
 * Справочная сводка по счетам за одно окно (REQ-REPORT-003, ADR-0020, ADR-0028).
 * Не подменяет цель M4 счёта, не является выполнением M4 или основанием допуска.
 */
data class AccountReportsSummary(
    val schemaVersion: String = SCHEMA_VERSION,
    val generatedAt: Instant,
    val period: ReportPeriod,
    val accounts: List<AccountSummaryRow>,
    val totalRealizedPnl: Money,
    val referenceOnly: Boolean = true,
    val admissionBasis: Boolean = false,
    val notice: String,
) {
    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(referenceOnly) { "сводка всегда справочная (referenceOnly=true)" }
        require(!admissionBasis) { "сводка не является основанием допуска (admissionBasis=false)" }
        require(accounts.map { it.accountId }.distinct().size == accounts.size) {
            "счета в сводке не должны повторяться"
        }
        require(notice.isNotBlank()) { "notice не может быть пустым" }
    }

    companion object {
        const val SCHEMA_VERSION = "account-report-summary-v1"
        const val NOTICE =
            "Сводка справочна: не подменяет цель M4 счёта и не является основанием допуска (ADR-0020)."
    }
}

package com.example.doer.report.application

import com.example.doer.control.ControlStore
import com.example.doer.report.AccountOpeningReportRow
import com.example.doer.report.AccountReport
import com.example.doer.shared.AccountId

/**
 * Сборка отчёта счёта по учёту открытий (`REQ-REPORT-004`). Журнал открытий —
 * учёт `CAP-CONTROL`, не денежная проекция: сборка читает его и не меняет
 * `Bankroll`/`Available`/проекции счетов. Счётчик касаний рабочего цикла равен
 * нулю: рабочая операция касания человека отсутствует (`ADR-0002`, `NFR-05`/M2).
 */
class BuildAccountReport(private val store: ControlStore) {
    fun build(accountId: AccountId): AccountReport {
        val opening = store.opening(accountId)?.let { entry ->
            AccountOpeningReportRow(
                accountId = entry.accountId,
                actorId = entry.actorId,
                ownerId = entry.ownerId,
                openedAt = entry.openedAt,
                genesisAmount = entry.genesisAmount,
                barrierConfigVersion = entry.barrierConfigVersion,
                barrierParams = entry.barrierParams,
                relatedStoppedAccountId = entry.relatedStoppedAccountId,
            )
        }
        return AccountReport(
            accountId = accountId,
            opening = opening,
            humanTouchesInWorkCycle = 0,
        )
    }
}

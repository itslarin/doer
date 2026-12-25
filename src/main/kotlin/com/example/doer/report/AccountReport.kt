package com.example.doer.report

import com.example.doer.control.OpeningBarrierParams
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.UserId
import java.time.Instant

/** Строка открытия счёта в отчёте отдельно от счётчика касаний (REQ-REPORT-004). */
data class AccountOpeningReportRow(
    val accountId: AccountId,
    val actorId: UserId,
    val ownerId: UserId,
    val openedAt: Instant,
    val genesisAmount: Money,
    val barrierConfigVersion: Long,
    val barrierParams: OpeningBarrierParams,
    val relatedStoppedAccountId: AccountId?,
)

/**
 * Отчёт счёта в части учёта открытия (`REQ-REPORT-004`, `ADR-0019`, `ADR-0023`).
 * Открытие показывается отдельной строкой и не маскируется под ноль касаний:
 * `humanTouchesInWorkCycle` — счётчик касаний рабочего цикла `NFR-05`/M2,
 * операция открытия его не меняет.
 */
data class AccountReport(
    val accountId: AccountId,
    val opening: AccountOpeningReportRow?,
    val humanTouchesInWorkCycle: Int,
)

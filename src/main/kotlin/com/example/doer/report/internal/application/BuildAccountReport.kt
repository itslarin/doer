package com.example.doer.report.internal.application

import com.example.doer.control.ControlStore
import com.example.doer.ledger.LedgerPort
import com.example.doer.report.AccountM1Evidence
import com.example.doer.report.AccountOpeningReportRow
import com.example.doer.report.AccountReport
import com.example.doer.report.AutoResolutionSource
import com.example.doer.report.ReportPeriod
import com.example.doer.report.TrackRecordStore
import com.example.doer.report.internal.domain.AccountMetricsCalculator
import com.example.doer.report.internal.domain.M1Criteria
import com.example.doer.report.internal.domain.TrackRecordAggregator
import com.example.doer.shared.AccountId
import com.example.doer.shared.ClockPort
import com.example.doer.shared.Ids
/**
 * Сборка отчёта счёта `account-report-v1` (`REQ-REPORT-001…004`, `ADR-0028`).
 *
 * Читает только Ledger своего счёта (в порядке `commit_seq`), журнал открытий
 * этого счёта и его track record; не пишет событий и не меняет конфигурацию.
 * Отчёт — окно наблюдения `[from, to)`; строка открытия показывается отдельно
 * от счётчика касаний рабочего цикла (в MVP-0 равен нулю).
 */
class BuildAccountReport(
    private val ledger: LedgerPort,
    private val controlStore: ControlStore,
    private val trackRecords: TrackRecordStore,
    private val clock: ClockPort,
    private val autoResolution: AutoResolutionSource? = null,
) {
    fun build(
        accountId: AccountId,
        period: ReportPeriod,
        m1Evidence: AccountM1Evidence? = null,
    ): AccountReport {
        val events = ledger.events(accountId).toList()
        val autoResolutionShare = autoResolution?.share(accountId, period)
        val metrics = AccountMetricsCalculator.calculate(events, period, autoResolutionShare)
        val trackRecord = TrackRecordAggregator.aggregate(
            accountId = accountId,
            records = trackRecords.records(accountId, period.from, period.to),
            period = period,
        )
        val m4 = AccountMetricsCalculator.m4(events, period)
        val m1 = M1Criteria.view(accountId, m1Evidence)
        val opening = controlStore.opening(accountId)?.let { entry ->
            AccountOpeningReportRow(
                accountId = entry.accountId,
                actorId = entry.actorId,
                ownerId = entry.ownerId,
                openedAt = entry.openedAt,
                genesisAmount = entry.genesisAmount,
                relatedStoppedAccountId = entry.relatedStoppedAccountId,
            )
        }
        return AccountReport(
            reportId = Ids.newId().toString(),
            generatedAt = clock.now(),
            accountId = accountId,
            period = period,
            metrics = metrics,
            trackRecord = trackRecord,
            m4 = m4,
            m1 = m1,
            opening = opening,
            humanTouchesInWorkCycle = 0,
            notice = AccountReport.NOTICE,
        )
    }
}

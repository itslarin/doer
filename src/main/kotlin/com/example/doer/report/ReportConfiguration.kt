package com.example.doer.report

import com.example.doer.control.ControlStore
import com.example.doer.ledger.LedgerPort
import com.example.doer.report.application.BuildAccountReport
import com.example.doer.report.application.BuildAccountReportSummary
import com.example.doer.shared.ClockPort
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Проводка CAP-REPORT: отчёт счёта и справочная сводка (`ADR-0028`). */
@Configuration
class ReportConfiguration {
    @Bean
    fun buildAccountReport(
        ledger: LedgerPort,
        controlStore: ControlStore,
        trackRecords: TrackRecordStore,
        clock: ClockPort,
    ): BuildAccountReport = BuildAccountReport(
        ledger = ledger,
        controlStore = controlStore,
        trackRecords = trackRecords,
        clock = clock,
    )

    @Bean
    fun buildAccountReportSummary(): BuildAccountReportSummary = BuildAccountReportSummary()
}

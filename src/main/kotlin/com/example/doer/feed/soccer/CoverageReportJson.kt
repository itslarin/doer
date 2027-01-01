package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.adapter.outbound.json.CoverageReportJsonCodec

/**
 * Публичный API-кодек отчёта покрытия архива (`coverage-report-v1`, `ADR-0030`,
 * `REQ-STRATEGY-008`). Реализация — в `feed.soccer.internal.adapter.outbound.json`.
 */
object CoverageReportJson {
    const val SCHEMA_VERSION = CoverageReportJsonCodec.SCHEMA_VERSION

    fun encode(report: CoverageReport): String = CoverageReportJsonCodec.encode(report)
}

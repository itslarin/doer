package com.example.doer.feed.basketball

import com.example.doer.feed.basketball.internal.adapter.outbound.json.BasketballCoverageReportJsonCodec

/**
 * Публичный API-кодек покрытия NBA (`basketball-coverage-report-v1`, `REQ-FEED-015`).
 * Реализация — в `feed.basketball.internal.adapter.outbound.json`.
 */
object BasketballCoverageReportJson {
    const val SCHEMA_VERSION = BasketballCoverageReportJsonCodec.SCHEMA_VERSION

    fun encode(report: BasketballCoverageReport): String = BasketballCoverageReportJsonCodec.encode(report)
}

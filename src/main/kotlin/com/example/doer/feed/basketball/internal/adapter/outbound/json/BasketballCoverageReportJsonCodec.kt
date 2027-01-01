package com.example.doer.feed.basketball.internal.adapter.outbound.json

import com.example.doer.feed.basketball.BasketballCoverageReport
import tools.jackson.databind.json.JsonMapper

/** Детерминированная сериализация `basketball-coverage-report-v1` (`REQ-FEED-015`). */
object BasketballCoverageReportJsonCodec {
    const val SCHEMA_VERSION = "basketball-coverage-report-v1"
    private val mapper = JsonMapper()

    fun encode(report: BasketballCoverageReport): String {
        val root = linkedMapOf<String, Any?>(
            "schema_version" to SCHEMA_VERSION,
            "dataset" to linkedMapOf(
                "name" to report.dataset.name,
                "version" to report.dataset.version,
                "source_url" to report.dataset.sourceUrl,
                "license" to report.dataset.license,
                "attribution" to report.dataset.attribution,
            ),
            "seasons" to report.seasons.sorted(),
            "league" to report.league,
            "events_total" to report.eventsTotal,
            "quotes_total" to report.quotesTotal,
            "quarantined_rows" to report.quarantinedRows,
            "rows" to report.rows.sortedWith(compareBy({ it.season }, { it.market.ordinal }, { it.bookmaker.value })).map {
                linkedMapOf(
                    "season" to it.season,
                    "market" to it.market.name,
                    "bookmaker" to it.bookmaker.value,
                    "events_total" to it.eventsTotal,
                    "events_with_complete_quote" to it.eventsWithCompleteQuote,
                    "share" to it.share.toPlainString(),
                )
            },
            "consensus" to report.consensus.sortedWith(compareBy({ it.season }, { it.market.ordinal })).map {
                linkedMapOf(
                    "season" to it.season,
                    "market" to it.market.name,
                    "events_total" to it.eventsTotal,
                    "events_eligible" to it.eventsEligible,
                    "events_excluded" to it.eventsExcluded,
                    "eligible_share" to it.eligibleShare.toPlainString(),
                    "excluded_share" to it.excludedShare.toPlainString(),
                    "limited_coverage" to it.limitedCoverage,
                )
            },
            "exclusions" to report.exclusions
                .sortedWith(compareBy({ it.season }, { it.market.ordinal }, { it.reason.ordinal })).map {
                    linkedMapOf(
                        "season" to it.season,
                        "market" to it.market.name,
                        "reason" to it.reason.name,
                        "rows" to it.rows,
                    )
                },
        )
        return mapper.writeValueAsString(root) + "\n"
    }
}

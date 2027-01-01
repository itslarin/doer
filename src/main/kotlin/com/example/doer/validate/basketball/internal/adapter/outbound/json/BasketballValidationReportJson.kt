package com.example.doer.validate.basketball.internal.adapter.outbound.json

import com.example.doer.validate.basketball.internal.domain.BasketballValidationReport
import tools.jackson.databind.json.JsonMapper
import java.math.BigDecimal

/** Детерминированная сериализация `basketball-validation-report-v1` (`REQ-VALIDATE-016/003`). */
object BasketballValidationReportJson {
    private val mapper = JsonMapper()

    fun encode(report: BasketballValidationReport): String {
        val root = linkedMapOf<String, Any?>(
            "schema_version" to report.schemaVersion,
            "report_id" to report.reportId,
            "generated_at" to report.generatedAt.toString(),
            "dataset" to linkedMapOf(
                "name" to report.dataset.name,
                "version" to report.dataset.version,
                "source_url" to report.dataset.sourceUrl,
                "license" to report.dataset.license,
                "attribution" to report.dataset.attribution,
            ),
            "input" to linkedMapOf(
                "account_id" to report.input.accountId.value,
                "policy_version" to report.input.policyVersion,
                "constitution_version" to report.input.constitutionVersion,
                "bankroll" to report.input.bankroll.toPlainString(),
                "seasons" to report.input.seasons.distinct().sorted(),
                "strategy" to linkedMapOf(
                    "name" to report.input.strategy.name,
                    "version" to report.input.strategy.version,
                    "produces_evidence" to report.input.strategy.producesEvidence,
                ),
                "staking_policy" to linkedMapOf(
                    "name" to report.input.stakingPolicy.name,
                    "version" to report.input.stakingPolicy.version,
                ),
                "quote_bookmaker" to report.input.quoteBookmaker.value,
            ),
            "configuration" to linkedMapOf(
                "settlement_offset_hours" to report.configuration.settlementOffsetHours,
                "bootstrap_seed" to report.configuration.bootstrapSeed,
                "bootstrap_replicates" to report.configuration.bootstrapReplicates,
            ),
            "clv_basis" to report.clvBasis,
            "research_only" to report.researchOnly,
            "gate_m1_evidence" to report.gateM1Evidence,
            "certificate" to report.certificate,
            "notice" to report.notice,
            "replay" to linkedMapOf(
                "fixtures_total" to report.replay.fixturesTotal,
                "bets_placed" to report.replay.betsPlaced,
                "bets_settled" to report.replay.betsSettled,
                "open_positions" to report.replay.openPositions,
                "won" to report.replay.won,
                "lost" to report.replay.lost,
                "push" to report.replay.push,
                "pending" to report.replay.pending,
                "turnover" to report.replay.turnover.units.toPlainString(),
                "pnl" to report.replay.pnl.units.toPlainString(),
                "roi" to report.replay.roi?.toPlainString(),
                "opening_bankroll" to report.replay.openingBankroll.units.toPlainString(),
                "closing_bankroll" to report.replay.closingBankroll.units.toPlainString(),
            ),
            "clv" to report.clv
                .sortedWith(compareBy({ it.season }, { it.market.ordinal }, { it.method.ordinal }))
                .map {
                    linkedMapOf(
                        "season" to it.season,
                        "market" to it.market.name,
                        "method" to it.method.name,
                        "summary" to linkedMapOf(
                            "mean" to it.summary.mean.toPlainString(),
                            "ci_low" to it.summary.ciLow.toPlainString(),
                            "ci_high" to it.summary.ciHigh.toPlainString(),
                            "n_bets" to it.summary.nBets,
                            "n_events" to it.summary.nEvents,
                        ),
                        "coverage_limited" to it.coverageLimited,
                    )
                },
            "clv_sign_consistent" to report.clvSignConsistent,
            "roi" to report.roi
                .sortedWith(
                    compareBy(
                        { it.season.orEmpty() },
                        { it.market?.ordinal ?: -1 },
                        { it.scope.ordinal },
                    ),
                )
                .map {
                    linkedMapOf(
                        "season" to it.season,
                        "market" to it.market?.name,
                        "scope" to it.scope.name,
                        "roi_net" to it.roiNet?.toPlainString(),
                        "turnover" to it.turnover.toPlainString(),
                        "pnl" to it.pnl.toPlainString(),
                        "n_bets" to it.nBets,
                        "reference_only" to it.referenceOnly,
                    )
                },
            "coverage" to report.coverage
                .sortedWith(compareBy({ it.season }, { it.market.ordinal }))
                .map {
                    linkedMapOf(
                        "season" to it.season,
                        "market" to it.market.name,
                        "events_total" to it.eventsTotal,
                        "bets_total" to it.betsTotal,
                        "bets_clv_eligible" to it.betsClvEligible,
                        "bets_excluded" to it.betsExcluded,
                        "clv_eligible_share" to it.clvEligibleShare.toPlainString(),
                        "excluded_from_clv_share" to it.excludedFromClvShare.toPlainString(),
                        "limited_coverage" to it.limitedCoverage,
                    )
                },
            "exclusions" to report.exclusions
                .sortedWith(compareBy({ it.season }, { it.market.ordinal }, { it.reason.ordinal }))
                .map {
                    linkedMapOf(
                        "season" to it.season,
                        "market" to it.market.name,
                        "reason" to it.reason.name,
                        "bets" to it.bets,
                    )
                },
            "quarantined_rows" to report.quarantinedRows,
        )
        return mapper.writeValueAsString(root) + "\n"
    }
}

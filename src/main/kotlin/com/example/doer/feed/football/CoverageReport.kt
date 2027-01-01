package com.example.doer.feed.football

import com.example.doer.shared.BookmakerId
import com.example.doer.shared.football.Market
import com.example.doer.shared.Snapshot
import java.math.BigDecimal

/**
 * Строка отчёта покрытия (REQ-FEED-007, `feed-records.schema.json#CoverageRow`).
 *
 * [matchesTotal] — число матчей лиги в сезоне; [matchesWithQuote] — из них с котировкой
 * указанного рынка/источника/снимка. [clvEligibleShare] — доля матчей строки, у которых
 * рынок строки помечен `clv_eligible` (полный набор Pinnacle closing именно для этого
 * рынка, REQ-VALIDATE-006).
 */
data class CoverageRow(
    val leagueCode: String,
    val season: String,
    val market: Market,
    val bookmaker: BookmakerId,
    val snapshot: Snapshot,
    val matchesTotal: Int,
    val matchesWithQuote: Int,
    val share: BigDecimal,
    val clvEligibleShare: BigDecimal,
)

/**
 * Покрытие эталоном CLV по сезону (REQ-FEED-007, Q-0025, R-11).
 * Доля исключённых из CLV указывается отдельно по каждому сезону.
 */
data class SeasonClvCoverage(
    val season: String,
    val matchesTotal: Int,
    val matchesClvEligible: Int,
    val clvEligibleShare: BigDecimal,
    val excludedFromClvShare: BigDecimal,
)

/** Покрытие эталоном CLV по сезону и рынку (REQ-VALIDATE-006). */
data class SeasonMarketClvCoverage(
    val season: String,
    val market: Market,
    val matchesTotal: Int,
    val matchesClvEligible: Int,
    val clvEligibleShare: BigDecimal,
    val excludedFromClvShare: BigDecimal,
)

data class CoverageReport(
    val rows: List<CoverageRow>,
    val seasonClv: List<SeasonClvCoverage>,
    val seasonMarketClv: List<SeasonMarketClvCoverage> = emptyList(),
)

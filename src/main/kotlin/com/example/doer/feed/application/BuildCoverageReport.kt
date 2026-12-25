package com.example.doer.feed.application

import com.example.doer.feed.FeedStore
import com.example.doer.feed.ResolvedFixture
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.Market
import com.example.doer.shared.Snapshot
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Строка отчёта покрытия (REQ-FEED-007, `feed-records.schema.json#CoverageRow`).
 *
 * [matchesTotal] — число матчей лиги в сезоне; [matchesWithQuote] — из них с котировкой
 * указанного рынка/источника/снимка. [clvEligibleShare] — доля матчей строки, помеченных
 * `clv_eligible` (наличие Pinnacle closing); она одинакова для строк одного сезона и
 * дублирует сезонную сводку [SeasonClvCoverage] для машинного контракта.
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

data class CoverageReport(
    val rows: List<CoverageRow>,
    val seasonClv: List<SeasonClvCoverage>,
)

/**
 * Отчёт покрытия архива по лиге × сезону × рынку × источнику котировки × снимку.
 *
 * Матч без закрывающей котировки Pinnacle помечен непригодным для CLV, но остаётся
 * в строках покрытия (пригоден для ROI). Матчи без сезона не выдумывают сезон:
 * попадают в строку с пустым `season` — это сигнал о неполных метаданных загрузки.
 */
class BuildCoverageReport(private val store: FeedStore) {

    fun build(): CoverageReport {
        val fixtures = store.activeFixtures()
        val rows = fixtures
            .groupBy { it.leagueCode to it.season.orEmpty() }
            .flatMap { (leagueSeason, group) -> rowsFor(leagueSeason.first, leagueSeason.second, group) }
            .sortedWith(
                compareBy(
                    { it.leagueCode },
                    { it.season },
                    { it.market.ordinal },
                    { it.bookmaker.value },
                    { it.snapshot.ordinal },
                ),
            )

        val seasonClv = fixtures
            .groupBy { it.season.orEmpty() }
            .map { (season, group) ->
                val total = group.size
                val eligible = group.count { fixture -> fixture.quotes.any { it.clvEligible } }
                val eligibleShare = share(eligible, total)
                SeasonClvCoverage(
                    season = season,
                    matchesTotal = total,
                    matchesClvEligible = eligible,
                    clvEligibleShare = eligibleShare,
                    excludedFromClvShare = BigDecimal.ONE.subtract(eligibleShare),
                )
            }
            .sortedBy { it.season }

        return CoverageReport(rows, seasonClv)
    }

    private fun rowsFor(
        leagueCode: String,
        season: String,
        fixtures: List<ResolvedFixture>,
    ): List<CoverageRow> {
        val total = fixtures.size
        val clvEligible = fixtures.count { fixture -> fixture.quotes.any { it.clvEligible } }
        val clvEligibleShare = share(clvEligible, total)
        val dimensions = fixtures
            .flatMap { fixture ->
                fixture.quotes.map { Triple(it.market, it.bookmakerId, it.snapshot) }
            }
            .distinct()

        return dimensions.map { (market, bookmaker, snapshot) ->
            val withQuote = fixtures.count { fixture ->
                fixture.quotes.any {
                    it.market == market && it.bookmakerId == bookmaker && it.snapshot == snapshot
                }
            }
            CoverageRow(
                leagueCode = leagueCode,
                season = season,
                market = market,
                bookmaker = bookmaker,
                snapshot = snapshot,
                matchesTotal = total,
                matchesWithQuote = withQuote,
                share = share(withQuote, total),
                clvEligibleShare = clvEligibleShare,
            )
        }
    }

    private fun share(part: Int, total: Int): BigDecimal =
        if (total == 0) BigDecimal.ZERO
        else BigDecimal.valueOf(part.toLong()).divide(BigDecimal.valueOf(total.toLong()), SCALE, RoundingMode.HALF_UP)

    private companion object {
        const val SCALE = 6
    }
}

package com.example.doer.feed.soccer.internal.application

import com.example.doer.feed.soccer.CoverageReport
import com.example.doer.feed.soccer.CoverageRow
import com.example.doer.feed.soccer.internal.application.FeedStore
import com.example.doer.feed.soccer.internal.application.ResolvedFixture
import com.example.doer.feed.soccer.SeasonClvCoverage
import com.example.doer.feed.soccer.SeasonMarketClvCoverage
import com.example.doer.shared.soccer.Market
import java.math.BigDecimal
import java.math.RoundingMode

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

        val seasonMarketClv = fixtures
            .groupBy { it.season.orEmpty() }
            .flatMap { (season, group) ->
                val total = group.size
                Market.values().map { market ->
                    val eligible = group.count { fixture ->
                        fixture.quotes.any { it.market == market && it.clvEligible }
                    }
                    val eligibleShare = share(eligible, total)
                    SeasonMarketClvCoverage(
                        season = season,
                        market = market,
                        matchesTotal = total,
                        matchesClvEligible = eligible,
                        clvEligibleShare = eligibleShare,
                        excludedFromClvShare = BigDecimal.ONE.subtract(eligibleShare),
                    )
                }
            }
            .sortedWith(compareBy({ it.season }, { it.market.ordinal }))

        return CoverageReport(rows, seasonClv, seasonMarketClv)
    }

    private fun rowsFor(
        leagueCode: String,
        season: String,
        fixtures: List<ResolvedFixture>,
    ): List<CoverageRow> {
        val total = fixtures.size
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
            val clvEligible = fixtures.count { fixture ->
                fixture.quotes.any { it.market == market && it.clvEligible }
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
                clvEligibleShare = share(clvEligible, total),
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

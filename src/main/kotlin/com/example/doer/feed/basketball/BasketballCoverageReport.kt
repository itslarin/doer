package com.example.doer.feed.basketball

import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.shared.BookmakerId
import java.math.BigDecimal
import java.math.RoundingMode

enum class BasketballExclusionReason {
    FEWER_THAN_3_BOOKMAKERS_ON_SAME_LINE,
    INCOMPLETE_TWO_WAY_QUOTE,
}

data class BasketballCoverageRow(
    val season: String,
    val market: BasketballMarketType,
    val bookmaker: BookmakerId,
    val eventsTotal: Int,
    val eventsWithCompleteQuote: Int,
    val share: BigDecimal,
)

data class BasketballConsensusCoverageRow(
    val season: String,
    val market: BasketballMarketType,
    val eventsTotal: Int,
    val eventsEligible: Int,
    val eventsExcluded: Int,
    val eligibleShare: BigDecimal,
    val excludedShare: BigDecimal,
    val limitedCoverage: Boolean,
)

data class BasketballExclusionRow(
    val season: String,
    val market: BasketballMarketType,
    val reason: BasketballExclusionReason,
    val rows: Int,
)

data class BasketballCoverageReport(
    val dataset: DatasetProvenance,
    val seasons: List<String>,
    val league: String = "NBA",
    val eventsTotal: Int,
    val quotesTotal: Int,
    val quarantinedRows: Int,
    val rows: List<BasketballCoverageRow>,
    val consensus: List<BasketballConsensusCoverageRow>,
    val exclusions: List<BasketballExclusionRow>,
)

/**
 * Отчёт покрытия баскетбольного среза (`REQ-FEED-015`, `Q-0052`):
 * по сезону×рынку×букмекеру, пригодность к консенсусному CLV (событие + рынок +
 * одна линия + ≥3 различных букмекеров) и исключения по причинам.
 */
class BasketballCoverageReportBuilder {
    fun build(loaded: BasketballFeedLoadResult): BasketballCoverageReport {
        val seasons = loaded.seasons.sorted()
        val bookmakers = loaded.bookmakers.sortedBy { it.value }
        val rows = mutableListOf<BasketballCoverageRow>()
        val consensus = mutableListOf<BasketballConsensusCoverageRow>()
        val exclusions = mutableListOf<BasketballExclusionRow>()

        val quotesByFixture = loaded.quotes.groupBy { it.fixtureId }

        for (season in seasons) {
            val seasonFixtures = loaded.fixtures.filter { it.season == season }
            val seasonFixtureIds = seasonFixtures.map { it.fixtureId }.toSet()
            val total = seasonFixtures.size

            for (market in BasketballMarketType.entries) {
                for (bookmaker in bookmakers) {
                    val covered = loaded.quotes
                        .filter { it.bookmakerId == bookmaker && it.market.type == market && it.fixtureId in seasonFixtureIds }
                        .map { it.fixtureId }
                        .distinct()
                        .size
                    rows += BasketballCoverageRow(
                        season = season,
                        market = market,
                        bookmaker = bookmaker,
                        eventsTotal = total,
                        eventsWithCompleteQuote = covered,
                        share = share(covered, total),
                    )
                }
                val eligible = seasonFixtures.count { fixture ->
                    quotesByFixture[fixture.fixtureId].orEmpty().any { quote ->
                        quote.market.type == market && quote.clvEligible
                    }
                }
                val excluded = total - eligible
                consensus += BasketballConsensusCoverageRow(
                    season = season,
                    market = market,
                    eventsTotal = total,
                    eventsEligible = eligible,
                    eventsExcluded = excluded,
                    eligibleShare = share(eligible, total),
                    excludedShare = share(excluded, total),
                    limitedCoverage = excluded > 0,
                )
            }
        }

        val ineligibleGroups = loaded.quotes.groupBy { it.fixtureId to it.market }
            .filterValues { groupQuotes -> groupQuotes.none { it.clvEligible } }
        val fewerBySeasonMarket = mutableMapOf<Pair<String, BasketballMarketType>, Int>()
        for ((groupKey, groupQuotes) in ineligibleGroups) {
            val fixtureId = groupKey.first
            val season = loaded.fixtures.firstOrNull { it.fixtureId == fixtureId }?.season ?: continue
            val market = groupQuotes.first().market.type
            val bookmakersInGroup = groupQuotes.map { it.bookmakerId }.distinct().size
            fewerBySeasonMarket.merge(season to market, bookmakersInGroup, Int::plus)
        }
        for ((key, rowsCount) in fewerBySeasonMarket) {
            if (rowsCount > 0) {
                exclusions += BasketballExclusionRow(
                    season = key.first,
                    market = key.second,
                    reason = BasketballExclusionReason.FEWER_THAN_3_BOOKMAKERS_ON_SAME_LINE,
                    rows = rowsCount,
                )
            }
        }
        val incompleteBySeasonMarket = mutableMapOf<Pair<String, BasketballMarketType>, Int>()
        for (quarantine in loaded.quarantines) {
            if (quarantine.reason != BasketballQuarantineReason.INCOMPLETE_TWO_WAY_QUOTE) continue
            val season = quarantine.season ?: continue
            val market = quarantine.market ?: continue
            incompleteBySeasonMarket.merge(season to market, 1, Int::plus)
        }
        for ((key, rowsCount) in incompleteBySeasonMarket) {
            exclusions += BasketballExclusionRow(
                season = key.first,
                market = key.second,
                reason = BasketballExclusionReason.INCOMPLETE_TWO_WAY_QUOTE,
                rows = rowsCount,
            )
        }

        return BasketballCoverageReport(
            dataset = loaded.provenance,
            seasons = seasons,
            eventsTotal = loaded.fixtures.size,
            quotesTotal = loaded.quotes.size,
            quarantinedRows = loaded.quarantines.size,
            rows = rows.sortedWith(compareBy({ it.season }, { it.market.ordinal }, { it.bookmaker.value })),
            consensus = consensus.sortedWith(compareBy({ it.season }, { it.market.ordinal })),
            exclusions = exclusions.sortedWith(compareBy({ it.season }, { it.market.ordinal }, { it.reason.ordinal })),
        )
    }

    private fun share(part: Int, total: Int): BigDecimal =
        if (total == 0) BigDecimal.ZERO
        else BigDecimal.valueOf(part.toLong()).divide(BigDecimal.valueOf(total.toLong()), SCALE, RoundingMode.HALF_UP)

    private companion object {
        const val SCALE = 6
    }
}
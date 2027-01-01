package com.example.doer.validate.basketball.internal.application

import com.example.doer.validate.basketball.internal.domain.BasketballValidationExclusionEntry
import com.example.doer.validate.basketball.internal.domain.BasketballClusteredObservation
import com.example.doer.validate.basketball.internal.domain.BasketballRoiScope
import com.example.doer.validate.basketball.internal.domain.BasketballReplayBet
import com.example.doer.validate.basketball.internal.domain.BasketballMarginMethod
import com.example.doer.validate.basketball.internal.domain.BasketballConsensusGroupKey
import com.example.doer.validate.basketball.internal.domain.BasketballClvEntry
import com.example.doer.validate.basketball.internal.domain.BasketballClusterBootstrap
import com.example.doer.validate.basketball.internal.domain.BasketballMetricSummary
import com.example.doer.validate.basketball.internal.domain.BasketballValidationCoverageEntry
import com.example.doer.validate.basketball.internal.domain.BasketballValidationConfiguration
import com.example.doer.validate.basketball.internal.domain.BasketballReplayResult
import com.example.doer.validate.basketball.internal.domain.BasketballRoiEntry
import com.example.doer.validate.basketball.internal.domain.BasketballConsensusClv
import com.example.doer.validate.internal.domain.BetClv
import com.example.doer.validate.basketball.internal.domain.BasketballValidationInput
import com.example.doer.validate.basketball.internal.domain.BasketballValidationReport
import com.example.doer.shared.basketball.BasketballBetOutcome
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.feed.basketball.BasketballExclusionReason
import com.example.doer.feed.basketball.BasketballFeedLoadResult
import java.math.BigDecimal
import java.math.RoundingMode

data class BasketballValidationBuildInput(
    val reportId: String,
    val generatedAt: java.time.Instant,
    val input: BasketballValidationInput,
    val configuration: BasketballValidationConfiguration,
    val replay: BasketballReplayResult,
    val loaded: BasketballFeedLoadResult,
)

/**
 * Сборка `basketball-validation-report-v1` (`REQ-VALIDATE-015/002`):
 * исследовательский консенсусный CLV (Shin + proportional), ROI с учётом `PUSH`,
 * покрытие и исключения по сезону×рынку; отчёт не является Gate M1 и не содержит
 * `PolicyCertificate`.
 */
class BasketballValidationReportBuilder(
    private val consensusClv: BasketballConsensusClv = BasketballConsensusClv(),
) {
    private data class BetClv(
        val fixtureId: com.example.doer.shared.FixtureId,
        val season: String,
        val market: BasketballMarketType,
        val eligible: Boolean,
        val shin: BigDecimal?,
        val proportional: BigDecimal?,
    )

    fun build(input: BasketballValidationBuildInput): BasketballValidationReport {
        val bootstrap = BasketballClusterBootstrap(
            seed = input.configuration.bootstrapSeed,
            replicates = input.configuration.bootstrapReplicates,
        )
        val groups = consensusClv.groups(input.loaded.quotes)
        val seasons = input.input.seasons.distinct().sorted()
        val loadedSeasons = input.loaded.fixtures.map { it.season }.distinct()
        val allSeasons = (seasons + loadedSeasons).distinct().sorted()

        val betClvs = input.replay.bets.map { bet ->
            val group = groups[BasketballConsensusGroupKey(bet.fixtureId, bet.market)]
            val eligible = group?.eligible == true &&
                group.fairShin.containsKey(bet.selection) &&
                group.fairProportional.containsKey(bet.selection)
            val shin = if (eligible) consensusClv.clv(bet.odds, group!!.fairShin.getValue(bet.selection)) else null
            val proportional = if (eligible) {
                consensusClv.clv(bet.odds, group!!.fairProportional.getValue(bet.selection))
            } else {
                null
            }
            BetClv(
                fixtureId = bet.fixtureId,
                season = bet.season,
                market = bet.market.type,
                eligible = eligible,
                shin = shin,
                proportional = proportional,
            )
        }

        val coverage = mutableListOf<BasketballValidationCoverageEntry>()
        val exclusions = mutableListOf<BasketballValidationExclusionEntry>()
        for (season in allSeasons) {
            val eventsTotal = input.loaded.fixtures.count { it.season == season }
            val seasonBets = input.replay.bets.filter { it.season == season }
            for (market in BasketballMarketType.entries) {
                val marketBets = seasonBets.filter { it.market.type == market }
                val marketClvs = betClvs.filter { it.season == season && it.market == market }
                val eligibleCount = marketClvs.count { it.eligible }
                val totalBets = marketBets.size
                val excluded = totalBets - eligibleCount
                coverage += BasketballValidationCoverageEntry(
                    season = season,
                    market = market,
                    eventsTotal = eventsTotal,
                    betsTotal = totalBets,
                    betsClvEligible = eligibleCount,
                    betsExcluded = excluded,
                    clvEligibleShare = share(eligibleCount, totalBets),
                    excludedFromClvShare = share(excluded, totalBets),
                    limitedCoverage = excluded > 0,
                )
                if (excluded > 0) {
                    exclusions += BasketballValidationExclusionEntry(
                        season = season,
                        market = market,
                        reason = BasketballExclusionReason.FEWER_THAN_3_BOOKMAKERS_ON_SAME_LINE,
                        bets = excluded,
                    )
                }
            }
        }

        val clvEntries = mutableListOf<BasketballClvEntry>()
        var signConsistent = true
        for (season in allSeasons) {
            for (market in BasketballMarketType.entries) {
                val stratum = betClvs.filter { it.season == season && it.market == market && it.eligible }
                if (stratum.isEmpty()) continue
                val coverageLimited = coverage.first { it.season == season && it.market == market }.limitedCoverage
                val entriesForMarket = mutableListOf<Pair<BasketballMarginMethod, BigDecimal>>()
                for ((method, getter) in listOf(
                    BasketballMarginMethod.SHIN to { item: BetClv -> item.shin },
                    BasketballMarginMethod.PROPORTIONAL to { item: BetClv -> item.proportional },
                )) {
                    val observations = stratum.mapNotNull { item ->
                        val value = getter(item) ?: return@mapNotNull null
                        BasketballClusteredObservation(item.fixtureId, value)
                    }
                    if (observations.isEmpty()) continue
                    val interval = checkNotNull(bootstrap.mean(observations)) {
                        "CLV-агрегат $season/$market/$method без bootstrap-интервала"
                    }
                    clvEntries += BasketballClvEntry(
                        season = season,
                        market = market,
                        method = method,
                        summary = BasketballMetricSummary(
                            mean = interval.pointEstimate,
                            ciLow = interval.ciLow,
                            ciHigh = interval.ciHigh,
                            nBets = observations.size,
                            nEvents = observations.map { it.fixtureId }.distinct().size,
                        ),
                        coverageLimited = coverageLimited,
                    )
                    entriesForMarket += method to interval.pointEstimate
                }
                val shinMean = entriesForMarket.firstOrNull { it.first == BasketballMarginMethod.SHIN }?.second
                val propMean = entriesForMarket.firstOrNull { it.first == BasketballMarginMethod.PROPORTIONAL }?.second
                if (!consensusClv.signConsistent(shinMean, propMean)) signConsistent = false
            }
        }

        val roi = mutableListOf<BasketballRoiEntry>()
        for (season in allSeasons) {
            for (market in BasketballMarketType.entries) {
                val marketBets = input.replay.bets.filter { it.season == season && it.market.type == market }
                val marketClvs = betClvs.filter { it.season == season && it.market == market }
                roi += roiEntry(
                    season = season,
                    market = market,
                    scope = BasketballRoiScope.ALL_MATCHES,
                    settled = marketBets.filter { it.outcome != BasketballBetOutcome.PENDING },
                    referenceOnly = false,
                )
                val eligibleFixtureBets = marketBets.filterIndexed { index, _ ->
                    marketClvs.getOrNull(index)?.eligible == true
                }
                roi += roiEntry(
                    season = season,
                    market = market,
                    scope = BasketballRoiScope.CLV_COVERED,
                    settled = eligibleFixtureBets.filter { it.outcome != BasketballBetOutcome.PENDING },
                    referenceOnly = false,
                )
            }
        }
        roi += roiEntry(
            season = null,
            market = null,
            scope = BasketballRoiScope.ALL_MATCHES,
            settled = input.replay.bets.filter { it.outcome != BasketballBetOutcome.PENDING },
            referenceOnly = true,
        )

        val notice = buildString {
            append("исследовательский консенсусный CLV MVP-0b; не доказательство и не Gate M1; PolicyCertificate не выдаётся")
            if (!signConsistent) {
                append("; расхождение знака Shin/proportional: вывод о крае не формируется")
            }
        }
        return BasketballValidationReport(
            reportId = input.reportId,
            generatedAt = input.generatedAt,
            dataset = input.loaded.provenance,
            input = input.input,
            configuration = input.configuration,
            notice = notice,
            replay = input.replay.summary,
            clv = clvEntries,
            clvSignConsistent = signConsistent,
            roi = roi.sortedWith(
                compareBy(
                    { it.season.orEmpty() },
                    { it.market?.ordinal ?: -1 },
                    { it.scope.ordinal },
                ),
            ),
            coverage = coverage.sortedWith(compareBy({ it.season }, { it.market.ordinal })),
            exclusions = exclusions.sortedWith(compareBy({ it.season }, { it.market.ordinal }, { it.reason.ordinal })),
            quarantinedRows = input.loaded.quarantines.size,
        )
    }

    private fun roiEntry(
        season: String?,
        market: BasketballMarketType?,
        scope: BasketballRoiScope,
        settled: List<BasketballReplayBet>,
        referenceOnly: Boolean,
    ): BasketballRoiEntry {
        val turnover = settled.fold(BigDecimal.ZERO) { acc, bet -> acc + bet.stake.units }
        val pnl = settled.fold(BigDecimal.ZERO) { acc, bet -> acc + bet.profit.units }
        val roiNet = if (turnover.signum() > 0) {
            pnl.divide(turnover, SCALE, RoundingMode.HALF_UP)
        } else {
            null
        }
        return BasketballRoiEntry(
            season = season,
            market = market,
            scope = scope,
            roiNet = roiNet,
            turnover = turnover,
            pnl = pnl,
            nBets = settled.size,
            referenceOnly = referenceOnly,
        )
    }

    private fun share(part: Int, total: Int): BigDecimal =
        if (total == 0) BigDecimal.ZERO
        else BigDecimal.valueOf(part.toLong()).divide(BigDecimal.valueOf(total.toLong()), SCALE, RoundingMode.HALF_UP)

    private companion object {
        const val SCALE = 10
    }
}
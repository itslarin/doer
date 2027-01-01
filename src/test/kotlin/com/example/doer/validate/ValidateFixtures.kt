package com.example.doer.validate

import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.feed.soccer.ClvSkeleton
import com.example.doer.feed.soccer.ReplayBet
import com.example.doer.feed.soccer.CoverageReport
import com.example.doer.feed.soccer.ReplayReport
import com.example.doer.feed.soccer.SeasonMarketClvCoverage
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import com.example.doer.strategy.StrategyDescriptor
import com.example.doer.validate.internal.application.RunMetrics
import com.example.doer.validate.internal.application.SensitivityOutcome
import com.example.doer.validate.internal.domain.LookbackSensitivityEntry
import com.example.doer.validate.internal.domain.MetricSummary
import com.example.doer.validate.internal.domain.OffsetSensitivityEntry
import com.example.doer.validate.internal.domain.SensitivityReport
import com.example.doer.validate.internal.domain.SizingMetrics
import com.example.doer.validate.internal.domain.StressEntry
import com.example.doer.validate.internal.domain.StressScenario
import java.math.BigDecimal
import java.time.Instant

/** Общие синтетические данные для тестов сборки/оркестрации `CAP-VALIDATE`. */
object ValidateFixtures {

    val generatedAt: Instant = Instant.parse("2026-12-25T12:00:00Z")
    val lookbackHoursAt = 72
    val offsetHoursAt = 48

    val closingX1x2: Map<Selection, BigDecimal> = mapOf(
        Selection.HOME to BigDecimal("2.00"),
        Selection.DRAW to BigDecimal("3.50"),
        Selection.AWAY to BigDecimal("4.00"),
    )

    fun bet(
        fixtureId: String = "f1",
        season: String = "2425",
        league: String = "E0",
        selection: Selection = Selection.HOME,
        oddsTaken: String = "2.20",
        stake: String = "100.00",
        outcome: BetOutcome = BetOutcome.WON,
        profit: String = "10.00",
        closingOdds: Map<Selection, BigDecimal>? = closingX1x2,
        strategyProbability: String? = "0.6000000000",
        marketOutcome: Selection? = Selection.HOME,
    ): ReplayBet {
        val closingReference = closingOdds?.get(selection)
        val payout = when (outcome) {
            BetOutcome.WON -> Money.of(stake).times(BigDecimal(oddsTaken))
            else -> Money.ZERO
        }
        return ReplayBet(
            fixtureId = FixtureId(fixtureId),
            market = Market.X1X2,
            selection = selection,
            stake = Money.of(stake),
            odds = BigDecimal(oddsTaken),
            placedAt = Instant.parse("2024-08-01T00:00:00Z"),
            outcome = outcome,
            payout = payout,
            profit = Money.of(profit),
            closingReferenceOdds = closingReference,
            closingMarketOdds = closingOdds,
            season = season,
            leagueCode = league,
            strategyProbability = strategyProbability?.let { BigDecimal(it) },
            marketOutcome = marketOutcome,
        )
    }

    fun report(
        season: String = "2425",
        league: String = "E0",
        producesEvidence: Boolean = true,
        vararg bets: ReplayBet,
    ): ReplayReport {
        val allBets = bets.toList()
        val settled = allBets.filter { it.outcome != BetOutcome.PENDING }
        val turnover = settled.fold(Money.ZERO) { acc, bet -> acc + bet.stake }
        val pnl = settled.fold(Money.ZERO) { acc, bet -> acc + bet.profit }
        val roi = if (turnover.isPositive) {
            pnl.units.divide(turnover.units, 6, java.math.RoundingMode.HALF_UP)
        } else {
            null
        }
        val covered = allBets.count { it.clvReferenceAvailable }
        val share = if (allBets.isEmpty()) {
            BigDecimal.ZERO
        } else {
            BigDecimal.valueOf(covered.toLong())
                .divide(BigDecimal.valueOf(allBets.size.toLong()), 6, java.math.RoundingMode.HALF_UP)
        }
        return ReplayReport(
            season = season,
            leagueCode = league,
            strategy = StrategyDescriptor("test-strategy", "v1", producesEvidence),
            producesEvidence = producesEvidence,
            notice = if (producesEvidence) "прогон с доказательством" else "не доказательство",
            fixturesTotal = allBets.map { it.fixtureId }.distinct().size,
            betsPlaced = allBets.size,
            betsSettled = settled.size,
            openPositions = allBets.size - settled.size,
            turnover = turnover,
            pnl = pnl,
            roi = roi,
            openingBankroll = Money.of("300000.00"),
            closingBankroll = Money.of("300000.00"),
            bets = allBets,
            clv = ClvSkeleton(allBets.size, covered, share),
        )
    }

    fun fullCoverage(season: String = "2425", market: Market = Market.X1X2, total: Int = 10, eligible: Int = 10): CoverageReport {
        val share = if (total == 0) {
            BigDecimal.ZERO
        } else {
            BigDecimal.valueOf(eligible.toLong()).divide(BigDecimal.valueOf(total.toLong()), 6, java.math.RoundingMode.HALF_UP)
        }
        return CoverageReport(
            rows = emptyList(),
            seasonClv = emptyList(),
            seasonMarketClv = listOf(
                SeasonMarketClvCoverage(
                    season = season,
                    market = market,
                    matchesTotal = total,
                    matchesClvEligible = eligible,
                    clvEligibleShare = share,
                    excludedFromClvShare = BigDecimal.ONE.subtract(share),
                ),
            ),
        )
    }

    fun sensitivity(leak: Boolean = false): SensitivityOutcome {
        val summary = MetricSummary(
            mean = BigDecimal("0.0123456789"),
            ciLow = BigDecimal("0.0040000000"),
            ciHigh = BigDecimal("0.0200000000"),
            nBets = 8,
            nEvents = 6,
        )
        val lookback = listOf(24, 48, 72, 120).map { hours ->
            LookbackSensitivityEntry(
                hours = hours,
                clvShin = summary,
                clvProportional = summary,
                roiNet = BigDecimal("0.1000000000"),
                leakSuspected = leak,
                baseline = hours == 72,
                conservative = hours == 120,
            )
        }
        val offset = listOf(24, 48, 72, 120).map { hours ->
            OffsetSensitivityEntry(
                hours = hours,
                roiNet = BigDecimal("0.1000000000"),
                pnl = BigDecimal("10.0000000000"),
                pendingBets = 0,
                leakSuspected = leak,
                baseline = hours == 48,
                conservative = hours == 120,
            )
        }
        return SensitivityOutcome(
            report = SensitivityReport(lookback, offset),
            missingTimeFixtures = 0,
            lookbackLeakSuspected = leak,
            offsetLeakSuspected = false,
            missingTimeLeakSuspected = false,
            baseline = RunMetrics(
                clvShin = summary,
                clvProportional = summary,
                roiNet = BigDecimal("0.1000000000"),
                pnl = BigDecimal("10.0000000000"),
                turnover = BigDecimal("100.0000000000"),
                pendingBets = 0,
            ),
        )
    }

    fun sizing(): SizingMetrics = SizingMetrics(
        probRuin = BigDecimal("0.001000"),
        probDrawdownGtThreshold = BigDecimal("0.050000"),
        drawdownThreshold = BigDecimal("0.200000"),
        maxRequiredStake = BigDecimal("4500.000000"),
        cvar = BigDecimal("-0.030000"),
        nSimulations = 1000,
        seed = 0,
    )

    fun stress(): List<StressEntry> = listOf(
        StressEntry(StressScenario.ROI_0, sizing()),
        StressEntry(StressScenario.ROI_MINUS_2, sizing()),
    )
}

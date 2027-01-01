package com.example.doer.strategy.basketball.internal.application

import com.example.doer.strategy.basketball.BasketballStrategyPort
import com.example.doer.strategy.basketball.BasketballTotalsPaceConfig
import com.example.doer.strategy.basketball.internal.domain.BasketballConsensusTotalsSelector
import com.example.doer.strategy.basketball.BasketballEntryPrice
import com.example.doer.strategy.basketball.BasketballStrategyDescriptor
import com.example.doer.strategy.basketball.BasketballAssessment
import com.example.doer.strategy.basketball.BasketballTotalsFeatures
import com.example.doer.strategy.basketball.BasketballFeatureSource
import com.example.doer.strategy.basketball.BasketballTeamWindow
import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballQuote
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import kotlin.math.abs
import kotlin.math.exp

/**
 * PIT-модель вероятности баскетбольного тотала (`REQ-STRATEGY-015`,
 * `ADR-0047`, `Q-0056`): сглаженные средние очки команд + нормальное
 * распределение; только полуцелые линии `Totals`; сторона с максимальным
 * `edge = p × consensusOdds − 1 ≥ min_edge`. `producesEvidence=true`, но
 * отчёт `MVP-0b` остаётся исследовательским и не является Gate M1.
 */
class BasketballTotalsPaceStrategy(
    private val featureSource: BasketballFeatureSource,
    private val config: BasketballTotalsPaceConfig,
    private val consensus: BasketballConsensusTotalsSelector =
        BasketballConsensusTotalsSelector(config.minConsensusBookmakers),
) : BasketballStrategyPort {
    override val descriptor: BasketballStrategyDescriptor = BasketballStrategyDescriptor(
        name = config.name,
        version = config.version,
        producesEvidence = true,
    )

    override val priceSource: BookmakerId get() = BasketballTotalsPaceConfig.CONSENSUS_SOURCE

    override fun assess(
        fixtureId: FixtureId,
        quotes: List<BasketballQuote>,
        asOf: Instant,
    ): BasketballAssessment? {
        val selected = consensus.select(fixtureId, quotes, asOf) ?: return null
        val features = featureSource.features(fixtureId, asOf) ?: return null
        val probability = overProbability(features, selected.market.line!!) ?: return null
        val pOver = probability.first
        val pUnder = probability.second
        val edgeOver = pOver.multiply(selected.overOdds).subtract(BigDecimal.ONE)
        val edgeUnder = pUnder.multiply(selected.underOdds).subtract(BigDecimal.ONE)
        val chooseOver = edgeOver >= edgeUnder
        val bestEdge = if (chooseOver) edgeOver else edgeUnder
        if (bestEdge < config.minEdge) return null
        return BasketballAssessment(
            fixtureId = fixtureId,
            market = selected.market,
            selection = if (chooseOver) Selection.OVER else Selection.UNDER,
            fairProb = if (chooseOver) pOver else pUnder,
            edge = bestEdge,
        )
    }

    override fun entryPrice(
        fixtureId: FixtureId,
        market: BasketballMarketKey,
        selection: Selection,
        quotes: List<BasketballQuote>,
        asOf: Instant,
    ): BasketballEntryPrice? {
        val selected = consensus.select(fixtureId, quotes, asOf) ?: return null
        if (selected.market != market) return null
        val odds = when (selection) {
            Selection.OVER -> selected.overOdds
            Selection.UNDER -> selected.underOdds
            else -> return null
        }
        return BasketballEntryPrice(odds, BasketballTotalsPaceConfig.CONSENSUS_SOURCE)
    }

    private fun overProbability(
        features: BasketballTotalsFeatures,
        line: BigDecimal,
    ): Pair<BigDecimal, BigDecimal>? {
        val shrinkage = config.shrinkageMatches
        if (features.home.matches + shrinkage == 0 || features.away.matches + shrinkage == 0) return null
        val leagueTeam = features.leagueAverageTotal.divide(BigDecimal.valueOf(2L), SCALE, RoundingMode.HALF_UP)
        fun attack(window: BasketballTeamWindow): BigDecimal {
            val denom = BigDecimal.valueOf((window.matches + shrinkage).toLong())
            val prior = leagueTeam.multiply(BigDecimal.valueOf(shrinkage.toLong()))
            return BigDecimal.valueOf(window.pointsFor).add(prior).divide(denom, SCALE, RoundingMode.HALF_UP)
        }
        fun defense(window: BasketballTeamWindow): BigDecimal {
            val denom = BigDecimal.valueOf((window.matches + shrinkage).toLong())
            val prior = leagueTeam.multiply(BigDecimal.valueOf(shrinkage.toLong()))
            return BigDecimal.valueOf(window.pointsAgainst).add(prior).divide(denom, SCALE, RoundingMode.HALF_UP)
        }
        val avgForHome = attack(features.home)
        val avgAgainstHome = defense(features.home)
        val avgForAway = attack(features.away)
        val avgAgainstAway = defense(features.away)
        val half = BigDecimal.valueOf(2L)
        val estimateHome = avgForHome.add(avgAgainstAway).divide(half, SCALE, RoundingMode.HALF_UP)
        val estimateAway = avgForAway.add(avgAgainstHome).divide(half, SCALE, RoundingMode.HALF_UP)
        val mu = estimateHome.add(estimateAway).multiply(config.homeFactor).setScale(SCALE, RoundingMode.HALF_UP)
        val z = line.subtract(mu).divide(config.sigma, SCALE, RoundingMode.HALF_UP).toDouble()
        val pOverDouble = 1.0 - normalCdf(z)
        if (!pOverDouble.isFinite() || pOverDouble <= 0.0 || pOverDouble >= 1.0) return null
        val pOver = BigDecimal.valueOf(pOverDouble).setScale(PROBABILITY_SCALE, RoundingMode.HALF_UP)
        val pUnder = BigDecimal.ONE.subtract(pOver)
        if (pOver <= BigDecimal.ZERO || pOver >= BigDecimal.ONE || pUnder <= BigDecimal.ZERO || pUnder >= BigDecimal.ONE) {
            return null
        }
        return pOver to pUnder
    }

    /** Приближение нормальной CDF (Abramowitz & Stegun 26.2.17), как в `GateM1`. */
    private fun normalCdf(z: Double): Double {
        val x = abs(z)
        val t = 1.0 / (1.0 + 0.2316419 * x)
        val density = 0.3989422804014327 * exp(-x * x / 2.0)
        val tail = density * t * (
            0.319381530 + t * (
                -0.356563782 + t * (
                    1.781477937 + t * (-1.821255978 + t * 1.330274429)
                    )
                )
            )
        return if (z >= 0.0) 1.0 - tail else tail
    }

    private companion object {
        const val SCALE = 10
        const val PROBABILITY_SCALE = 12
    }
}

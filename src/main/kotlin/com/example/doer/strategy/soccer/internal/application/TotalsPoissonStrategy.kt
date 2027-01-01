package com.example.doer.strategy.soccer.internal.application

import com.example.doer.strategy.soccer.TotalsFeatures
import com.example.doer.strategy.soccer.TotalsFeatureSource
import com.example.doer.strategy.soccer.TotalsPoissonStrategyConfig
import com.example.doer.strategy.StrategyDescriptor
import com.example.doer.strategy.StrategyPort
import com.example.doer.shared.Assessment
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.Quote
import com.example.doer.shared.Selection
import com.example.doer.shared.soccer.selections
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/**
 * Totals-стратегия `totals-poisson-ou25` (`REQ-STRATEGY-011`, `ADR-0030`):
 * оценивает только одиночную ставку `OU_2_5` по PIT-фичам голов и
 * независимому Poisson. Числовые параметры берутся из явной
 * [TotalsPoissonStrategyConfig] (без дефолтов, `Q-0048`), `producesEvidence` —
 * свойство реализации (`true`).
 */
class TotalsPoissonStrategy(
    private val features: TotalsFeatureSource,
    private val config: TotalsPoissonStrategyConfig,
) : StrategyPort {
    override val descriptor: StrategyDescriptor = StrategyDescriptor(
        name = config.descriptor.name,
        version = config.descriptor.version,
        producesEvidence = true,
    )

    private val params = config.params

    private data class Candidate(
        val selection: Selection,
        val fairProb: BigDecimal,
        val odds: BigDecimal,
        val edge: BigDecimal,
    )

    override fun assess(fixtureId: FixtureId, quotes: List<Quote>, asOf: Instant): Assessment? {
        val snapshot = features.features(fixtureId, asOf) ?: return null
        val probabilities = probabilities(snapshot)
        val latest: Map<Selection, Quote> = quotes
            .asSequence()
            .filter {
                it.market == Market.OU_2_5 &&
                    it.bookmakerId == params.quoteBookmaker &&
                    !it.asOf.isAfter(asOf)
            }
            .groupBy { it.selection }
            .mapValues { (_, list) ->
                list.maxWithOrNull(compareBy<Quote>({ it.asOf }, { it.snapshot.ordinal }))!!
            }
        if (!latest.keys.containsAll(Market.OU_2_5.selections)) return null

        val candidates = Market.OU_2_5.selections.map { selection ->
            val fairProb = probabilities.getValue(selection)
            val odds = latest.getValue(selection).odds
            Candidate(
                selection = selection,
                fairProb = fairProb,
                odds = odds,
                edge = fairProb.multiply(odds).subtract(BigDecimal.ONE)
                    .setScale(SCALE, RoundingMode.HALF_UP),
            )
        }
        val best = candidates.sortedWith(
            compareByDescending<Candidate> { it.edge }.thenBy { it.selection.ordinal },
        ).first()
        if (best.edge < params.minEdge) return null
        return Assessment(
            fixtureId = fixtureId,
            selection = best.selection,
            fairProb = best.fairProb,
            edge = best.edge,
        )
    }

    private fun probabilities(snapshot: TotalsFeatures): Map<Selection, BigDecimal> {
        val base = snapshot.leagueAverageGoals.toDouble() / 2.0
        val k = params.smoothingMatches.toDouble()
        fun rate(goals: Int, matches: Int): Double =
            ((goals + k * base) / (matches + k)) / base
        val attackHome = rate(snapshot.home.goalsFor, snapshot.home.matches)
        val defenseHome = rate(snapshot.home.goalsAgainst, snapshot.home.matches)
        val attackAway = rate(snapshot.away.goalsFor, snapshot.away.matches)
        val defenseAway = rate(snapshot.away.goalsAgainst, snapshot.away.matches)
        val lambdaHome = base * attackHome * defenseAway * params.homeFactor.toDouble()
        val lambdaAway = base * attackAway * defenseHome
        val lambdaTotal = lambdaHome + lambdaAway
        val pUnderRaw = Math.exp(-lambdaTotal) *
            (1.0 + lambdaTotal + lambdaTotal * lambdaTotal / 2.0)
        val pUnder = BigDecimal.valueOf(pUnderRaw).setScale(SCALE, RoundingMode.HALF_UP)
        val pOver = BigDecimal.ONE.subtract(pUnder).setScale(SCALE, RoundingMode.HALF_UP)
        require(pOver > BigDecimal.ZERO && pOver < BigDecimal.ONE) { "pOver вне (0,1): $pOver" }
        require(pUnder > BigDecimal.ZERO && pUnder < BigDecimal.ONE) { "pUnder вне (0,1): $pUnder" }
        return mapOf(
            Selection.OVER to pOver,
            Selection.UNDER to pUnder,
        )
    }

    private companion object {
        const val SCALE = 12
    }
}

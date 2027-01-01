package com.example.doer.strategy.soccer.internal.application

import com.example.doer.strategy.soccer.BaselineStrategyConfig
import com.example.doer.strategy.soccer.FeatureSource
import com.example.doer.strategy.soccer.TeamFeatures
import com.example.doer.strategy.soccer.FixtureFeatures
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
 * Baseline-стратегия `baseline-elo-form` (`REQ-STRATEGY-003`, `ADR-0030`):
 * оценивает только одиночную 1X2-ставку по PIT-фичам архива. Числовые параметры
 * берутся из явной [BaselineStrategyConfig] (без дефолтов, `Q-0043`),
 * `producesEvidence` — свойство реализации (`true`).
 */
class BaselineStrategy(
    private val features: FeatureSource,
    private val config: BaselineStrategyConfig,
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
                it.market == Market.X1X2 &&
                    it.bookmakerId == params.quoteBookmaker &&
                    !it.asOf.isAfter(asOf)
            }
            .groupBy { it.selection }
            .mapValues { (_, list) ->
                list.maxWithOrNull(compareBy<Quote>({ it.asOf }, { it.snapshot.ordinal }))!!
            }
        if (!latest.keys.containsAll(Market.X1X2.selections)) return null

        val candidates = Market.X1X2.selections.map { selection ->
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

    private fun probabilities(snapshot: FixtureFeatures): Map<Selection, BigDecimal> {
        val home = snapshot.home
        val away = snapshot.away
        val ratingHome = home.elo
            .add(params.eloHomeAdvantage)
            .add(params.formWeight.multiply(formCentered(home)))
            .add(params.restWeight.multiply(restAdjusted(home)))
        val ratingAway = away.elo
            .add(params.formWeight.multiply(formCentered(away)))
            .add(params.restWeight.multiply(restAdjusted(away)))
        val exponent = ratingHome.subtract(ratingAway).toDouble() / 400.0
        val pairHome = 1.0 / (1.0 + Math.pow(10.0, -exponent))
        val remainder = BigDecimal.ONE.subtract(params.drawProbability)
        val pHome = remainder.multiply(BigDecimal.valueOf(pairHome))
            .setScale(SCALE, RoundingMode.HALF_UP)
        val pAway = remainder.subtract(pHome).setScale(SCALE, RoundingMode.HALF_UP)
        val pDraw = params.drawProbability.setScale(SCALE, RoundingMode.HALF_UP)
        require(pHome > BigDecimal.ZERO && pHome < BigDecimal.ONE) { "pHome вне (0,1): $pHome" }
        require(pDraw > BigDecimal.ZERO && pDraw < BigDecimal.ONE) { "pDraw вне (0,1): $pDraw" }
        require(pAway > BigDecimal.ZERO && pAway < BigDecimal.ONE) { "pAway вне (0,1): $pAway" }
        return mapOf(
            Selection.HOME to pHome,
            Selection.DRAW to pDraw,
            Selection.AWAY to pAway,
        )
    }

    private fun formCentered(features: TeamFeatures): BigDecimal {
        val form = features.form ?: HALF
        return form.multiply(TWO).subtract(BigDecimal.ONE)
    }

    private fun restAdjusted(features: TeamFeatures): BigDecimal {
        val restDays = features.restDays ?: return BigDecimal.ZERO
        val capped = minOf(restDays, params.restDaysCap)
        return BigDecimal.valueOf(capped.toLong())
            .divide(BigDecimal.valueOf(params.restDaysCap.toLong()), SCALE, RoundingMode.HALF_UP)
            .multiply(TWO)
            .subtract(BigDecimal.ONE)
    }

    private companion object {
        const val SCALE = 12
        val TWO: BigDecimal = BigDecimal.valueOf(2)
        val HALF: BigDecimal = BigDecimal("0.5")
    }
}

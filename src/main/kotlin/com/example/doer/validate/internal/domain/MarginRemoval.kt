package com.example.doer.validate.internal.domain

import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.soccer.selections
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Снятие маржи с полного набора котировок рынка (REQ-VALIDATE-001, ADR-0012, `ADR-0024`).
 *
 * proportional: `p_i = q_i / Σq`. Shin (основной): `p_i(z) = (sqrt(z² + 4(1−z)q_i²/S) − z) / (2(1−z))`,
 * `z ∈ [0, 1]` — корень `Σp_i(z) = 1` (бисекция до `1e-12`). Неполный набор исходов,
 * невалидный корень или вероятность вне `(0, 1]` — отказ (`null`), а не суррогат.
 */
object MarginRemoval {

    private const val PROBABILITY_SCALE = 12
    private const val SHIN_TOLERANCE = 1e-12
    private const val SUM_TOLERANCE = 1e-9

    fun selectionsFor(market: Market): Set<Selection> = market.selections

    fun fair(
        method: MarginMethod,
        market: Market,
        odds: Map<Selection, BigDecimal>,
    ): Map<Selection, BigDecimal>? = when (method) {
        MarginMethod.SHIN -> shin(market, odds)
        MarginMethod.PROPORTIONAL -> proportional(market, odds)
    }

    fun proportional(
        market: Market,
        odds: Map<Selection, BigDecimal>,
    ): Map<Selection, BigDecimal>? {
        val implied = impliedProbabilities(market, odds) ?: return null
        val sum = implied.values.sum()
        if (!sum.isFinite() || sum < 1.0 - SUM_TOLERANCE) return null
        return implied.mapValues { (_, q) ->
            BigDecimal.valueOf(q / sum).setScale(PROBABILITY_SCALE, RoundingMode.HALF_UP)
        }
    }

    fun shin(
        market: Market,
        odds: Map<Selection, BigDecimal>,
    ): Map<Selection, BigDecimal>? {
        val implied = impliedProbabilities(market, odds) ?: return null
        val overround = implied.values.sum()
        if (!overround.isFinite() || overround < 1.0 - SUM_TOLERANCE) return null

        fun probabilities(z: Double): Map<Selection, Double> {
            val oneMinusZ = 1.0 - z
            return implied.mapValues { (_, q) ->
                if (oneMinusZ < 1e-15) {
                    q * q / overround
                } else {
                    (sqrt(z * z + 4.0 * oneMinusZ * q * q / overround) - z) / (2.0 * oneMinusZ)
                }
            }
        }

        fun excess(z: Double): Double = probabilities(z).values.sum() - 1.0

        val z = if (overround <= 1.0 + SUM_TOLERANCE) {
            0.0
        } else {
            if (excess(0.0) < 0.0) return null
            if (excess(1.0) > 0.0) return null
            var low = 0.0
            var high = 1.0
            var iterations = 0
            while (high - low > SHIN_TOLERANCE && iterations < 200) {
                val mid = (low + high) / 2.0
                if (excess(mid) > 0.0) low = mid else high = mid
                iterations++
            }
            if (high - low > SHIN_TOLERANCE) return null
            (low + high) / 2.0
        }

        val fair = probabilities(z)
        if (fair.any { (_, p) -> !p.isFinite() || p <= 0.0 || p > 1.0 + SUM_TOLERANCE }) {
            return null
        }
        if (abs(fair.values.sum() - 1.0) > SUM_TOLERANCE) return null
        return fair.mapValues { (_, p) ->
            BigDecimal.valueOf(p).setScale(PROBABILITY_SCALE, RoundingMode.HALF_UP)
        }
    }

    private fun impliedProbabilities(
        market: Market,
        odds: Map<Selection, BigDecimal>,
    ): Map<Selection, Double>? {
        if (odds.keys != selectionsFor(market)) return null
        val implied = LinkedHashMap<Selection, Double>()
        for ((selection, value) in odds) {
            if (value <= BigDecimal.ONE) return null
            val q = 1.0 / value.toDouble()
            if (!q.isFinite() || q <= 0.0) return null
            implied[selection] = q
        }
        return implied
    }
}

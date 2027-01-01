package com.example.doer.validate.basketball.internal.domain

import com.example.doer.shared.FixtureId
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Random
import kotlin.math.ceil
import kotlin.math.floor

enum class BasketballMarginMethod {
    SHIN,
    PROPORTIONAL,
}

enum class BasketballRoiScope {
    ALL_MATCHES,
    CLV_COVERED,
}

data class BasketballMetricSummary(
    val mean: BigDecimal,
    val ciLow: BigDecimal,
    val ciHigh: BigDecimal,
    val nBets: Int,
    val nEvents: Int,
) {
    init {
        require(nBets >= 1) { "nBets должен быть >= 1" }
        require(nEvents >= 1) { "nEvents должен быть >= 1" }
        require(ciLow <= ciHigh) { "ciLow не может быть больше ciHigh" }
    }
}

data class BasketballClusteredObservation<T>(
    val fixtureId: FixtureId,
    val value: T,
)

data class BasketballBootstrapInterval(
    val pointEstimate: BigDecimal,
    val ciLow: BigDecimal,
    val ciHigh: BigDecimal,
    val nBets: Int,
    val nEvents: Int,
)

/** Кластерный bootstrap по событиям для исследовательского отчёта баскетбольного среза. */
class BasketballClusterBootstrap(
    val seed: Long = 0,
    val replicates: Int = 10_000,
) {
    init {
        require(replicates >= 1) { "replicates должен быть >= 1" }
    }

    fun <T> interval(
        observations: List<BasketballClusteredObservation<T>>,
        statistic: (List<T>) -> BigDecimal?,
    ): BasketballBootstrapInterval? {
        if (observations.isEmpty()) return null
        val events = observations
            .groupBy { it.fixtureId }
            .entries
            .sortedBy { it.key.value }
            .map { it.value.map { observation -> observation.value } }
        val allValues = observations.map { it.value }
        val point = statistic(allValues) ?: return null
        val random = Random(seed)
        val estimates = ArrayList<BigDecimal>(replicates)
        for (replicate in 0 until replicates) {
            val sampled = ArrayList<T>()
            for (draw in events.indices) {
                sampled += events[random.nextInt(events.size)]
            }
            val estimate = statistic(sampled)
            if (estimate != null) estimates += estimate
        }
        if (estimates.isEmpty()) {
            return BasketballBootstrapInterval(point, point, point, observations.size, events.size)
        }
        estimates.sort()
        return BasketballBootstrapInterval(
            pointEstimate = point,
            ciLow = percentile(estimates, 0.025),
            ciHigh = percentile(estimates, 0.975),
            nBets = observations.size,
            nEvents = events.size,
        )
    }

    fun mean(observations: List<BasketballClusteredObservation<BigDecimal>>): BasketballBootstrapInterval? =
        interval(observations) { values ->
            if (values.isEmpty()) {
                null
            } else {
                values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
                    .divide(BigDecimal.valueOf(values.size.toLong()), SCALE, RoundingMode.HALF_UP)
            }
        }

    private companion object {
        const val SCALE = 10

        private fun percentile(sorted: List<BigDecimal>, probability: Double): BigDecimal {
            if (sorted.size == 1) return sorted.single()
            val position = probability * (sorted.size - 1)
            val lower = floor(position).toInt()
            val upper = ceil(position).toInt()
            if (lower == upper) return sorted[lower]
            val fraction = BigDecimal.valueOf(position - lower)
            val delta = sorted[upper].subtract(sorted[lower])
            return sorted[lower].add(delta.multiply(fraction)).setScale(SCALE, RoundingMode.HALF_UP)
        }
    }
}

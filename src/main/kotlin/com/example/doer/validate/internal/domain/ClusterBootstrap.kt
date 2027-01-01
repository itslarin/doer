package com.example.doer.validate.internal.domain

import com.example.doer.shared.FixtureId
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Random
import kotlin.math.ceil
import kotlin.math.floor

/** Наблюдение, привязанное к событию; события — единица кластерного ресэмплинга. */
data class ClusteredObservation<T>(
    val fixtureId: FixtureId,
    val value: T,
)

data class BootstrapInterval(
    val pointEstimate: BigDecimal,
    val ciLow: BigDecimal,
    val ciHigh: BigDecimal,
    val nBets: Int,
    val nEvents: Int,
)

/**
 * Кластерный bootstrap по событиям (REQ-VALIDATE-002, ADR-0024):
 * все ставки одного `fixtureId` входят в реплику вместе; события выбираются
 * с возвращением; фиксированный seed, 95%-й перцентильный интервал.
 * Детерминизм: одинаковые вход и seed дают одинаковый результат.
 */
class ClusterBootstrap(
    val seed: Long = 0,
    val replicates: Int = 10_000,
) {
    init {
        require(replicates >= 1) { "replicates должен быть ≥ 1" }
    }

    fun <T> interval(
        observations: List<ClusteredObservation<T>>,
        statistic: (List<T>) -> BigDecimal?,
    ): BootstrapInterval? {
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
            return BootstrapInterval(
                pointEstimate = point,
                ciLow = point,
                ciHigh = point,
                nBets = observations.size,
                nEvents = events.size,
            )
        }
        estimates.sort()
        return BootstrapInterval(
            pointEstimate = point,
            ciLow = percentile(estimates, 0.025),
            ciHigh = percentile(estimates, 0.975),
            nBets = observations.size,
            nEvents = events.size,
        )
    }

    fun mean(observations: List<ClusteredObservation<BigDecimal>>): BootstrapInterval? =
        interval(observations) { values ->
            if (values.isEmpty()) {
                null
            } else {
                values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
                    .divide(BigDecimal.valueOf(values.size.toLong()), SCALE, RoundingMode.HALF_UP)
            }
        }

    companion object {
        private const val SCALE = 10

        /** Линейная интерполяция между соседними порядковыми статистиками. */
        private fun percentile(sorted: List<BigDecimal>, probability: Double): BigDecimal {
            if (sorted.size == 1) return sorted.single()
            val position = probability * (sorted.size - 1)
            val lower = floor(position).toInt()
            val upper = ceil(position).toInt()
            if (lower == upper) return sorted[lower]
            val fraction = BigDecimal.valueOf(position - lower)
            val delta = sorted[upper].subtract(sorted[lower])
            return sorted[lower]
                .add(delta.multiply(fraction))
                .setScale(SCALE, RoundingMode.HALF_UP)
        }
    }
}

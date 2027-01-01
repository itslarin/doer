package com.example.doer.validate.internal.domain

import com.example.doer.shared.FixtureId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class ClusterBootstrapTest {

    private val eventA = FixtureId("event-a")
    private val eventB = FixtureId("event-b")

    @Test
    fun `bootstrap пересэмплирует события целиком, а не ставки по отдельности`() {
        val observations = listOf(
            ClusteredObservation(eventA, 1),
            ClusteredObservation(eventA, 2),
            ClusteredObservation(eventA, 3),
            ClusteredObservation(eventB, 4),
        )
        val bootstrap = ClusterBootstrap(seed = 0, replicates = 10_000)
        val result = bootstrap.interval(observations) { values -> BigDecimal.valueOf(values.size.toLong()) }!!

        assertEquals(BigDecimal("4"), result.pointEstimate)
        assertEquals(4, result.nBets)
        assertEquals(2, result.nEvents)
        // Событие A несёт 3 ставки, B — 1: реплика AA даёт 6, AB — 4, BB — 2.
        // При ресэмплинге отдельных ставок размер выборки был бы всегда 4.
        assertEquals(0, BigDecimal("2").compareTo(result.ciLow), "нижняя граница: ${result.ciLow}")
        assertEquals(0, BigDecimal("6").compareTo(result.ciHigh), "верхняя граница: ${result.ciHigh}")
    }

    @Test
    fun `95-й перцентильный интервал среднего и точка совпадают с входом`() {
        val observations = listOf(
            ClusteredObservation(eventA, BigDecimal("10")),
            ClusteredObservation(eventA, BigDecimal("10")),
            ClusteredObservation(eventA, BigDecimal("10")),
            ClusteredObservation(eventB, BigDecimal("0")),
        )
        val bootstrap = ClusterBootstrap(seed = 0, replicates = 10_000)
        val result = bootstrap.mean(observations)!!

        assertEquals(0, BigDecimal("7.5").compareTo(result.pointEstimate))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.ciLow), "нижняя граница: ${result.ciLow}")
        assertEquals(0, BigDecimal("10").compareTo(result.ciHigh), "верхняя граница: ${result.ciHigh}")
        assertEquals(4, result.nBets)
        assertEquals(2, result.nEvents)
    }

    @Test
    fun `одинаковые вход и seed дают одинаковый результат`() {
        val observations = listOf(
            ClusteredObservation(eventA, BigDecimal("0.02")),
            ClusteredObservation(eventA, BigDecimal("-0.01")),
            ClusteredObservation(eventB, BigDecimal("0.04")),
        )
        val first = ClusterBootstrap(seed = 42, replicates = 500).mean(observations)!!
        val second = ClusterBootstrap(seed = 42, replicates = 500).mean(observations)!!

        assertEquals(first, second)
    }

    @Test
    fun `пустой вход не даёт интервала`() {
        assertNull(ClusterBootstrap(seed = 0, replicates = 100).mean(emptyList()))
    }
}

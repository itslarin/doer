package com.example.doer.validate.internal.domain

import com.example.doer.risk.Stratum
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class StrataTest {

    private data class Row(val market: Market, val league: String, val id: Int)

    private val x1x2E0 = Stratum(Market.X1X2.toMarketKey(), "E0")
    private val ouE0 = Stratum(Market.OU_2_5.toMarketKey(), "E0")
    private val x1x2E1 = Stratum(Market.X1X2.toMarketKey(), "E1")

    @Test
    fun `группировка по рынку и лиге, пул только справочный и не входит в допуск`() {
        val rows = listOf(
            Row(Market.OU_2_5, "E0", 1),
            Row(Market.X1X2, "E0", 2),
            Row(Market.X1X2, "E0", 3),
            Row(Market.X1X2, "E1", 4),
        )
        val partition = Strata.partition(rows) { Stratum(it.market.toMarketKey(), it.league) }

        assertEquals(setOf(x1x2E0, ouE0, x1x2E1), partition.strata.keys)
        assertEquals(listOf(2, 3), partition.strata.getValue(x1x2E0).map { it.id })
        assertEquals(4, partition.pool.observations.size)
        assertTrue(partition.pool.referenceOnly)
        assertEquals(partition.strata, partition.admissionBasis)
        assertFalse(ouE0 == x1x2E0)
    }

    @Test
    fun `Holm-поправка меняет значимость при K больше 1`() {
        val single = Strata.holmBonferroni(mapOf(x1x2E0 to BigDecimal("0.04")))
        assertTrue(single.isRejected(x1x2E0))
        assertEquals(0, BigDecimal("0.04").compareTo(single.entries.single().adjustedPValue))

        val multiple = Strata.holmBonferroni(
            mapOf(
                x1x2E0 to BigDecimal("0.03"),
                ouE0 to BigDecimal("0.04"),
            ),
        )
        assertFalse(multiple.isRejected(x1x2E0))
        assertFalse(multiple.isRejected(ouE0))
        assertEquals(0, BigDecimal("0.06").compareTo(multiple.entries.single { it.stratum == x1x2E0 }.adjustedPValue))
        assertEquals(0, BigDecimal("0.06").compareTo(multiple.entries.single { it.stratum == ouE0 }.adjustedPValue))
        assertTrue(multiple.rejectedStrata.isEmpty())

        val small = Strata.holmBonferroni(
            mapOf(
                x1x2E0 to BigDecimal("0.01"),
                ouE0 to BigDecimal("0.03"),
                x1x2E1 to BigDecimal("0.04"),
            ),
            alpha = BigDecimal("0.05"),
        )
        assertTrue(small.isRejected(x1x2E0))
        assertEquals(0, BigDecimal("0.03").compareTo(small.entries.single { it.stratum == x1x2E0 }.adjustedPValue))
        assertEquals(0, BigDecimal("0.06").compareTo(small.entries.single { it.stratum == ouE0 }.adjustedPValue))
        assertFalse(small.isRejected(ouE0))
        assertFalse(small.isRejected(x1x2E1))
    }

    @Test
    fun `adjusted p-value ограничен единицей и монотонен`() {
        val result = Strata.holmBonferroni(
            mapOf(
                x1x2E0 to BigDecimal("0.6"),
                ouE0 to BigDecimal("0.9"),
            ),
        )
        assertEquals(0, BigDecimal.ONE.compareTo(result.entries.single { it.stratum == x1x2E0 }.adjustedPValue))
        assertEquals(0, BigDecimal.ONE.compareTo(result.entries.single { it.stratum == ouE0 }.adjustedPValue))
    }

    @Test
    fun `невалидная вероятность и alpha отклоняются`() {
        assertThrows(IllegalArgumentException::class.java) {
            Strata.holmBonferroni(mapOf(x1x2E0 to BigDecimal("1.1")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Strata.holmBonferroni(mapOf(x1x2E0 to BigDecimal("0.1")), alpha = BigDecimal.ZERO)
        }
    }
}
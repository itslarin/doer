package com.example.doer.validate.internal.domain

import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class MarginRemovalTest {

    private val x1x2 = mapOf(
        Selection.HOME to BigDecimal("2.00"),
        Selection.DRAW to BigDecimal("3.50"),
        Selection.AWAY to BigDecimal("4.00"),
    )

    private fun assertSumIsOne(probabilities: Map<Selection, BigDecimal>) {
        val sum = probabilities.values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
        assertEquals(1.0, sum.toDouble(), 1e-9)
    }

    @Test
    fun `proportional - известный вектор и сумма вероятностей 1`() {
        val fair = MarginRemoval.proportional(Market.X1X2, x1x2)
        assertNotNull(fair)
        assertSumIsOne(fair!!)
        assertEquals(0.482758620690, fair[Selection.HOME]!!.toDouble(), 1e-9)
        assertEquals(0.275862068966, fair[Selection.DRAW]!!.toDouble(), 1e-9)
        assertEquals(0.241379310345, fair[Selection.AWAY]!!.toDouble(), 1e-9)
    }

    @Test
    fun `Shin - известный вектор, корень до 1e-12, сумма 1 и вероятности в диапазоне 0 до 1`() {
        val fair = MarginRemoval.shin(Market.X1X2, x1x2)
        assertNotNull(fair)
        assertSumIsOne(fair!!)
        assertEquals(0.486733634763, fair[Selection.HOME]!!.toDouble(), 1e-9)
        assertEquals(0.274328396123, fair[Selection.DRAW]!!.toDouble(), 1e-9)
        assertEquals(0.238937969114, fair[Selection.AWAY]!!.toDouble(), 1e-9)
        assertTrue(fair.values.all { it > BigDecimal.ZERO && it <= BigDecimal.ONE })
    }

    @Test
    fun `симметричный рынок OU 2_5 - равные честные вероятности`() {
        val odds = mapOf(
            Selection.OVER to BigDecimal("1.90"),
            Selection.UNDER to BigDecimal("1.90"),
        )
        val proportional = MarginRemoval.proportional(Market.OU_2_5, odds)!!
        val shin = MarginRemoval.shin(Market.OU_2_5, odds)!!
        assertSumIsOne(proportional)
        assertSumIsOne(shin)
        assertEquals(0.5, proportional[Selection.OVER]!!.toDouble(), 1e-9)
        assertEquals(0.5, shin[Selection.OVER]!!.toDouble(), 1e-9)
    }

    @Test
    fun `неполный набор исходов не даёт эталона`() {
        val incomplete = mapOf(
            Selection.HOME to BigDecimal("2.00"),
            Selection.DRAW to BigDecimal("3.50"),
        )
        assertNull(MarginRemoval.proportional(Market.X1X2, incomplete))
        assertNull(MarginRemoval.shin(Market.X1X2, incomplete))
        assertNull(MarginRemoval.fair(MarginMethod.SHIN, Market.X1X2, incomplete))
        assertNull(MarginRemoval.fair(MarginMethod.PROPORTIONAL, Market.OU_2_5, x1x2))
    }

    @Test
    fun `невалидные коэффициенты и underround - отказ, а не суррогат`() {
        val underround = mapOf(
            Selection.HOME to BigDecimal("3.10"),
            Selection.DRAW to BigDecimal("3.10"),
            Selection.AWAY to BigDecimal("3.10"),
        )
        assertNull(MarginRemoval.proportional(Market.X1X2, underround))
        assertNull(MarginRemoval.shin(Market.X1X2, underround))

        val invalidOdds = x1x2 + (Selection.HOME to BigDecimal.ONE)
        assertNull(MarginRemoval.proportional(Market.X1X2, invalidOdds))
        assertNull(MarginRemoval.shin(Market.X1X2, invalidOdds))
    }
}

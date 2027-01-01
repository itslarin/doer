package com.example.doer.validate.internal.domain

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.RoundingMode

class ClvCalculatorTest {

    private val calculator = ClvCalculator()
    private val fixtureA = FixtureId("fixture-a")
    private val fixtureB = FixtureId("fixture-b")

    private val closingX1x2 = mapOf(
        Selection.HOME to BigDecimal("2.00"),
        Selection.DRAW to BigDecimal("3.50"),
        Selection.AWAY to BigDecimal("4.00"),
    )

    private val closingFavorite = mapOf(
        Selection.HOME to BigDecimal("1.10"),
        Selection.DRAW to BigDecimal("10.00"),
        Selection.AWAY to BigDecimal("20.00"),
    )

    private fun bet(
        fixtureId: FixtureId = fixtureA,
        selection: Selection = Selection.HOME,
        oddsTaken: String = "2.20",
        closingOdds: Map<Selection, BigDecimal>? = closingX1x2,
    ) = ClvBet(
        fixtureId = fixtureId,
        market = Market.X1X2,
        selection = selection,
        oddsTaken = BigDecimal(oddsTaken),
        closingOdds = closingOdds,
    )

    @Test
    fun `CLV ставки с эталоном считается под Shin и proportional`() {
        val result = calculator.calculate(listOf(bet(oddsTaken = "2.20")))

        val shin = result.shin.entries.single()
        val proportional = result.proportional.entries.single()
        val fairShin = MarginRemoval.shin(Market.X1X2, closingX1x2)!![Selection.HOME]!!
        val fairProportional = MarginRemoval.proportional(Market.X1X2, closingX1x2)!![Selection.HOME]!!

        assertEquals(MarginMethod.SHIN, shin.method)
        assertEquals(MarginMethod.PROPORTIONAL, proportional.method)
        assertEquals(fairShin, shin.fairProbability)
        assertEquals(fairProportional, proportional.fairProbability)
        assertEquals(
            BigDecimal("2.20").multiply(fairShin).subtract(BigDecimal.ONE)
                .setScale(10, RoundingMode.HALF_UP),
            shin.clv,
        )
        assertEquals(
            BigDecimal("2.20").multiply(fairProportional).subtract(BigDecimal.ONE)
                .setScale(10, RoundingMode.HALF_UP),
            proportional.clv,
        )
        assertEquals(shin.clv, result.shin.mean)
        assertEquals(proportional.clv, result.proportional.mean)
        assertEquals(1, result.shin.nBets)
        assertEquals(1, result.shin.nEvents)
        assertFalse(result.signMismatch)
    }

    @Test
    fun `отсутствие эталона не даёт нулевой CLV`() {
        val noClosing = calculator.calculate(listOf(bet(closingOdds = null)))
        val incompleteClosing = calculator.calculate(
            listOf(bet(closingOdds = mapOf(Selection.HOME to BigDecimal("2.00")))),
        )

        listOf(noClosing, incompleteClosing).forEach { result ->
            assertNull(result.shin.mean)
            assertNull(result.proportional.mean)
            assertEquals(0, result.shin.nBets)
            assertEquals(0, result.shin.nEvents)
            assertTrue(result.shin.entries.isEmpty())
            assertEquals(0, result.proportional.nBets)
            assertTrue(result.proportional.entries.isEmpty())
        }
    }

    @Test
    fun `среднее равновесное по ставкам, ставки без эталона исключаются`() {
        val bets = listOf(
            bet(fixtureId = fixtureA, oddsTaken = "2.20"),
            bet(fixtureId = fixtureA, oddsTaken = "2.05"),
            bet(fixtureId = fixtureB, oddsTaken = "1.95", selection = Selection.DRAW),
            bet(fixtureId = fixtureB, oddsTaken = "2.10", closingOdds = null),
        )
        val result = calculator.calculate(bets)

        assertEquals(3, result.shin.nBets)
        assertEquals(2, result.shin.nEvents)
        val expectedShinMean = result.shin.entries
            .fold(BigDecimal.ZERO) { acc, entry -> acc + entry.clv }
            .divide(BigDecimal.valueOf(3), 10, RoundingMode.HALF_UP)
        assertEquals(expectedShinMean, result.shin.mean)

        assertEquals(3, result.proportional.nBets)
        assertEquals(2, result.proportional.nEvents)
        val expectedProportionalMean = result.proportional.entries
            .fold(BigDecimal.ZERO) { acc, entry -> acc + entry.clv }
            .divide(BigDecimal.valueOf(3), 10, RoundingMode.HALF_UP)
        assertEquals(expectedProportionalMean, result.proportional.mean)
    }

    @Test
    fun `расхождение знака Shin и proportional помечается для отказа вывода`() {
        val result = calculator.calculate(
            listOf(bet(selection = Selection.HOME, oddsTaken = "1.15", closingOdds = closingFavorite)),
        )

        assertTrue(result.shin.mean!! > BigDecimal.ZERO, "Shin должен быть положительным")
        assertTrue(result.proportional.mean!! < BigDecimal.ZERO, "proportional должен быть отрицательным")
        assertTrue(result.signMismatch)
        assertEquals(1, result.shin.nBets)
        assertEquals(1, result.proportional.nBets)
    }

    @Test
    fun `CLV формула - odds taken умножить на честную вероятность минус 1`() {
        val clv = calculator.clv(BigDecimal("2.00"), BigDecimal("0.500000000000"))
        assertEquals(BigDecimal("0.0000000000"), clv)
        val positive = calculator.clv(BigDecimal("2.10"), BigDecimal("0.500000000000"))
        assertEquals(BigDecimal("0.0500000000"), positive)
    }
}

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

class CalibrationTest {

    private val closingX1x2 = mapOf(
        Selection.HOME to BigDecimal("2.00"),
        Selection.DRAW to BigDecimal("3.50"),
        Selection.AWAY to BigDecimal("4.00"),
    )

    private fun observation(
        strategyProbability: String,
        closingOdds: Map<Selection, BigDecimal>? = closingX1x2,
        actualOutcome: Selection? = Selection.HOME,
        selection: Selection = Selection.HOME,
        fixtureId: String = "fixture-1",
    ) = CalibrationObservation(
        fixtureId = FixtureId(fixtureId),
        market = Market.X1X2,
        league = "E0",
        selection = selection,
        strategyProbability = BigDecimal(strategyProbability),
        closingOdds = closingOdds,
        actualOutcome = actualOutcome,
    )

    @Test
    fun `улучшенная калибровка - log-loss стратегии ниже рыночного baseline`() {
        // Рынок ~0.48-0.49 на HOME, стратегия 0.8 и HOME выиграл -> стратегия точнее.
        val report = Calibration().evaluate(listOf(observation(strategyProbability = "0.80")))

        val entry = report.entries.single()
        assertTrue(entry.available)
        assertFalse(entry.calibrationFailed)
        assertFalse(report.failed)
        assertTrue(entry.strategyLogLoss!! < entry.marketLogLoss!!)
        assertEquals(1, entry.nBets)
        assertNull(entry.note)
    }

    @Test
    fun `ухудшенная калибровка - ранний стоп до CLV и ROI`() {
        // Стратегия 0.2 при выигрыше HOME даёт больший log-loss, чем рынок ~0.49.
        val report = Calibration().evaluate(listOf(observation(strategyProbability = "0.20")))

        val entry = report.entries.single()
        assertTrue(entry.calibrationFailed)
        assertTrue(report.failed)
        assertTrue(entry.strategyLogLoss!! > entry.marketLogLoss!!)
    }

    @Test
    fun `без Pinnacle калибровка помечается недоступной, без подмены MARKET_AVG`() {
        val report = Calibration().evaluate(
            listOf(
                observation(strategyProbability = "0.80", closingOdds = null),
                observation(
                    strategyProbability = "0.80",
                    closingOdds = mapOf(Selection.HOME to BigDecimal("2.00")),
                ),
            ),
        )

        val entry = report.entries.single()
        assertFalse(entry.available)
        assertNull(entry.strategyLogLoss)
        assertNull(entry.marketLogLoss)
        assertEquals(0, entry.nBets)
        assertFalse(entry.calibrationFailed)
        assertEquals(Calibration.UNAVAILABLE_NOTE, entry.note)
        assertFalse(report.failed)

        val contractEntry = entry.toEntry()
        assertEquals(0, BigDecimal.ZERO.compareTo(contractEntry.strategyLogLoss))
        assertEquals(Calibration.UNAVAILABLE_NOTE, contractEntry.note)
        assertFalse(contractEntry.calibrationFailed)
    }

    @Test
    fun `неразрешённый исход исключается из покрытого подмножества`() {
        val report = Calibration().evaluate(
            listOf(
                observation(strategyProbability = "0.80", actualOutcome = null),
                observation(strategyProbability = "0.80", actualOutcome = Selection.HOME, fixtureId = "fixture-2"),
            ),
        )
        val entry = report.entries.single()
        assertTrue(entry.available)
        assertEquals(1, entry.nBets)
    }
}

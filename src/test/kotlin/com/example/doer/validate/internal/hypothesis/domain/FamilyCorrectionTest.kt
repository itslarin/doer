package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.risk.Stratum
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.validate.internal.domain.Strata
import com.example.doer.validate.hypothesis.HypothesisTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class FamilyCorrectionTest {

    private val target = FamilyHypothesisRef("h1", HypothesisVersion(1))

    @Test
    fun `полное семейство - Holm по family_size с монотонным running max`() {
        val correction = FamilyCorrectionCalculator.correct(
            familyId = "fam",
            familySize = 3,
            alpha = BigDecimal("0.05"),
            target = target,
            targetRawP = BigDecimal("0.04"),
            evaluated = mapOf(
                FamilyHypothesisRef("h2", HypothesisVersion(1)) to BigDecimal("0.01"),
                FamilyHypothesisRef("h3", HypothesisVersion(1)) to BigDecimal("0.03"),
            ),
        )
        assertEquals(0, BigDecimal("0.04").compareTo(correction.rawP))
        assertEquals(0, BigDecimal("0.06").compareTo(correction.adjustedP))
        assertEquals(0, BigDecimal("0.03").compareTo(adjusted(correction, "h2")))
        assertEquals(0, BigDecimal("0.06").compareTo(adjusted(correction, "h3")))
        val targetEntry = correction.entries.single { it.target }
        assertEquals(target, FamilyHypothesisRef(targetEntry.hypothesisId, targetEntry.version))
        assertFalse(targetEntry.missing)
    }

    @Test
    fun `неполное семейство - отсутствующие гипотезы учитываются как p=1`() {
        val correction = FamilyCorrectionCalculator.correct(
            familyId = "fam",
            familySize = 3,
            alpha = BigDecimal("0.05"),
            target = target,
            targetRawP = BigDecimal("0.02"),
            registered = listOf(
                target,
                FamilyHypothesisRef("h2", HypothesisVersion(1)),
                FamilyHypothesisRef("h3", HypothesisVersion(1)),
            ),
        )
        assertEquals(0, BigDecimal("0.06").compareTo(correction.adjustedP))
        assertEquals(3, correction.entries.size)
        val missing = correction.entries.filter { it.missing }
        assertEquals(2, missing.size)
        missing.forEach {
            assertNull(it.rawP)
            assertEquals(0, BigDecimal.ONE.compareTo(it.adjustedP))
            assertFalse(it.target)
        }
    }

    @Test
    fun `family_size=1 не меняет p-значение`() {
        val correction = FamilyCorrectionCalculator.correct(
            familyId = "fam",
            familySize = 1,
            alpha = BigDecimal("0.05"),
            target = target,
            targetRawP = BigDecimal("0.03"),
        )
        assertEquals(0, BigDecimal("0.03").compareTo(correction.rawP))
        assertEquals(0, BigDecimal("0.03").compareTo(correction.adjustedP))
        assertEquals(1, correction.entries.size)
    }

    @Test
    fun `сырое p значимо, скорректированное нет - решение не CONTINUE_RESEARCH`() {
        val protocol = HypothesisTestSupport.protocol(familySize = 3)
        val correction = FamilyCorrectionCalculator.correct(
            familyId = protocol.familyId,
            familySize = 3,
            alpha = protocol.decisionRule.alpha,
            target = FamilyHypothesisRef(protocol.id, protocol.version),
            targetRawP = BigDecimal("0.03"),
        )
        val decision = HypothesisDecision.decide(
            protocol = protocol,
            oos = HypothesisTestSupport.metrics(),
            family = correction,
            comparatorAvailable = true,
        )
        assertEquals(Decision.REJECT_CANDIDATE, decision.decision)
        val reasons = decision.reasons.joinToString("\n")
        assertTrue(reasons.contains("p_raw=0.030000000000"), reasons)
        assertTrue(reasons.contains("p_adjusted=0.090000000000"), reasons)
        assertTrue(reasons.contains("вывод по сырому p запрещён"), reasons)
    }

    @Test
    fun `поправка согласована с Holm из Strata на общем наборе p-значений`() {
        val pValues = listOf(
            "h1" to BigDecimal("0.010"),
            "h2" to BigDecimal("0.040"),
            "h3" to BigDecimal("0.030"),
            "h4" to BigDecimal("0.500"),
        )
        val targetRef = FamilyHypothesisRef("h1", HypothesisVersion(1))
        val evaluated = pValues.drop(1).associate { (id, p) ->
            FamilyHypothesisRef(id, HypothesisVersion(1)) to p
        }
        val correction = FamilyCorrectionCalculator.correct(
            familyId = "fam",
            familySize = pValues.size,
            alpha = BigDecimal("0.05"),
            target = targetRef,
            targetRawP = pValues.first().second,
            evaluated = evaluated,
        )
        val strataResult = Strata.holmBonferroni(
            pValues.mapIndexed { index, (_, p) ->
                Stratum(Market.X1X2.toMarketKey(), "L${index + 1}") to p
            }.toMap(),
            alpha = BigDecimal("0.05"),
        )
        pValues.forEachIndexed { index, (id, rawP) ->
            val expected = strataResult.entries.single { it.stratum.league == "L${index + 1}" }
            val actual = correction.entries.single { it.hypothesisId == id }
            assertEquals(0, rawP.compareTo(actual.rawP!!), "raw p для $id")
            assertEquals(
                0,
                expected.adjustedPValue.compareTo(actual.adjustedP),
                "adjusted p для $id: ${actual.adjustedP} vs ${expected.adjustedPValue}",
            )
        }
    }

    private fun adjusted(correction: FamilyCorrection, id: String): BigDecimal =
        correction.entries.single { it.hypothesisId == id }.adjustedP
}
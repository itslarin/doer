package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.validate.hypothesis.HypothesisTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class HypothesisDecisionTest {

    private fun correction(
        protocol: HypothesisProtocol,
        rawP: String = "0.01",
        familySize: Int = protocol.familySize,
    ): FamilyCorrection = FamilyCorrectionCalculator.correct(
        familyId = protocol.familyId,
        familySize = familySize,
        alpha = protocol.decisionRule.alpha,
        target = FamilyHypothesisRef(protocol.id, protocol.version),
        targetRawP = BigDecimal(rawP),
    )

    @Test
    fun `значимая положительная гипотеза - CONTINUE_RESEARCH с числами в причинах`() {
        val protocol = HypothesisTestSupport.protocol()
        val outcome = HypothesisDecision.decide(
            protocol = protocol,
            oos = HypothesisTestSupport.metrics(),
            family = correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.CONTINUE_RESEARCH, outcome.decision)
        val reasons = outcome.reasons.joinToString("\n")
        assertTrue(reasons.contains("CLV_SHIN"), reasons)
        assertTrue(reasons.contains("p_raw=0.010000000000"), reasons)
        assertTrue(reasons.contains("p_adjusted=0.010000000000"), reasons)
        assertTrue(reasons.contains("alpha=0.05"), reasons)
        assertTrue(reasons.contains("family_size=1"), reasons)
    }

    @Test
    fun `отрицательный эффект - REJECT_CANDIDATE`() {
        val protocol = HypothesisTestSupport.protocol()
        val oos = HypothesisTestSupport.metrics(
            clvShin = HypothesisTestSupport.summary(mean = "-0.0500000000", ciLow = "-0.08", ciHigh = "-0.02"),
            clvProportional = HypothesisTestSupport.summary(mean = "-0.0400000000", ciLow = "-0.07", ciHigh = "-0.01"),
            roiNet = "-0.10",
            roiBootstrap = HypothesisTestSupport.summary(mean = "-0.10", ciLow = "-0.15", ciHigh = "-0.05"),
        )
        val outcome = HypothesisDecision.decide(
            protocol = protocol,
            oos = oos,
            family = correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.REJECT_CANDIDATE, outcome.decision)
        assertTrue(outcome.reasons.any { it.contains("эффект основной метрики не положителен") }, outcome.reasons.toString())
    }

    @Test
    fun `расхождение знака CLV Shin и proportional - REJECT_CANDIDATE`() {
        val protocol = HypothesisTestSupport.protocol()
        val oos = HypothesisTestSupport.metrics(
            clvShin = HypothesisTestSupport.summary(mean = "0.0500000000", ciLow = "0.02", ciHigh = "0.08"),
            clvProportional = HypothesisTestSupport.summary(mean = "-0.0100000000", ciLow = "-0.03", ciHigh = "0.01"),
        )
        val outcome = HypothesisDecision.decide(
            protocol = protocol,
            oos = oos,
            family = correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.REJECT_CANDIDATE, outcome.decision)
        assertTrue(outcome.reasons.any { it.contains("знак CLV") }, outcome.reasons.toString())
    }

    @Test
    fun `нарушение порогов достаточности - INSUFFICIENT_DATA`() {
        val protocol = HypothesisTestSupport.protocol(
            minOosEvents = 5,
            minOosBets = 10,
            minClvCoverage = "0.80",
        )

        val smallEvents = HypothesisDecision.decide(
            protocol,
            HypothesisTestSupport.metrics(nEvents = 4),
            correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.INSUFFICIENT_DATA, smallEvents.decision)
        assertTrue(smallEvents.reasons.any { it.contains("min_oos_events=5") }, smallEvents.reasons.toString())

        val smallBets = HypothesisDecision.decide(
            protocol,
            HypothesisTestSupport.metrics(nBets = 9),
            correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.INSUFFICIENT_DATA, smallBets.decision)
        assertTrue(smallBets.reasons.any { it.contains("min_oos_bets=10") }, smallBets.reasons.toString())

        val lowCoverage = HypothesisDecision.decide(
            protocol,
            HypothesisTestSupport.metrics(clvCoverage = "0.50"),
            correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.INSUFFICIENT_DATA, lowCoverage.decision)
        assertTrue(lowCoverage.reasons.any { it.contains("min_clv_coverage=0.80") }, lowCoverage.reasons.toString())

        val noComparator = HypothesisDecision.decide(
            protocol,
            HypothesisTestSupport.metrics(),
            correction(protocol),
            comparatorAvailable = false,
        )
        assertEquals(Decision.INSUFFICIENT_DATA, noComparator.decision)
        assertTrue(noComparator.reasons.any { it.contains("нет компаратора") }, noComparator.reasons.toString())

        val empty = HypothesisDecision.decide(
            protocol,
            HypothesisTestSupport.metrics(
                nBets = 0,
                nEvents = 0,
                settled = 0,
                clvCoverage = "0",
                clvShin = null,
                clvProportional = null,
                roiBootstrap = null,
            ),
            correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.INSUFFICIENT_DATA, empty.decision)
        assertTrue(empty.reasons.any { it.contains("OOS пуст") }, empty.reasons.toString())
    }

    @Test
    fun `ROI_NET как основная метрика использует roi_bootstrap`() {
        val protocol = HypothesisTestSupport.protocol(primaryMetric = PrimaryMetric.ROI_NET)
        val positive = HypothesisDecision.decide(
            protocol,
            HypothesisTestSupport.metrics(),
            correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.CONTINUE_RESEARCH, positive.decision)
        assertTrue(positive.reasons.any { it.contains("ROI_NET") }, positive.reasons.toString())

        val negative = HypothesisDecision.decide(
            protocol,
            HypothesisTestSupport.metrics(
                roiBootstrap = HypothesisTestSupport.summary(
                    mean = "-0.1000000000",
                    ciLow = "-0.1500000000",
                    ciHigh = "-0.0500000000",
                ),
            ),
            correction(protocol),
            comparatorAvailable = true,
        )
        assertEquals(Decision.REJECT_CANDIDATE, negative.decision)
    }

    @Test
    fun `односторонняя p-оценка детерминирована и соответствует знаку`() {
        val positive = HypothesisDecision.oneSidedPValue(
            HypothesisTestSupport.summary(mean = "0.05", ciLow = "0.02", ciHigh = "0.08"),
        )
        assertTrue(positive < BigDecimal("0.05"), positive.toString())
        val negative = HypothesisDecision.oneSidedPValue(
            HypothesisTestSupport.summary(mean = "-0.05", ciLow = "-0.08", ciHigh = "-0.02"),
        )
        assertTrue(negative > BigDecimal("0.95"), negative.toString())
        val constantPositive = HypothesisDecision.oneSidedPValue(
            HypothesisTestSupport.summary(mean = "0.05", ciLow = "0.05", ciHigh = "0.05"),
        )
        assertEquals(0, BigDecimal.ZERO.compareTo(constantPositive))
        assertFalse(HypothesisDecision.clvSignMismatch(HypothesisTestSupport.metrics()))
    }
}

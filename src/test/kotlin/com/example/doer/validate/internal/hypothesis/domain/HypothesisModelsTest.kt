package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.validate.hypothesis.HypothesisTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class HypothesisModelsTest {

    @Test
    fun `OOS-разбиение требует непустые непересекающиеся уникальные списки`() {
        assertThrows(IllegalArgumentException::class.java) {
            OosSplit(SplitDimension.SEASON, emptyList(), listOf("2526"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OosSplit(SplitDimension.SEASON, listOf("2425"), emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            OosSplit(SplitDimension.SEASON, listOf("2425", "2526"), listOf("2526"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OosSplit(SplitDimension.SEASON, listOf("2425", "2425"), listOf("2526"))
        }
        val valid = OosSplit(SplitDimension.TOURNAMENT, listOf("E0"), listOf("E1"))
        assertEquals(SplitDimension.TOURNAMENT, valid.dimension)
    }

    @Test
    fun `правило решения проверяет alpha и неотрицательные пороги`() {
        assertThrows(IllegalArgumentException::class.java) {
            DecisionRule(BigDecimal.ZERO, 0, 0, BigDecimal.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DecisionRule(BigDecimal.ONE, 0, 0, BigDecimal.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DecisionRule(BigDecimal("0.05"), -1, 0, BigDecimal.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DecisionRule(BigDecimal("0.05"), 0, -1, BigDecimal.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DecisionRule(BigDecimal("0.05"), 0, 0, BigDecimal("1.1"))
        }
        val valid = DecisionRule(BigDecimal("0.05"), 10, 10, BigDecimal("0.8"))
        assertEquals(BigDecimal("0.05"), valid.alpha)
    }

    @Test
    fun `протокол проверяет версию, family_size, id и обязательные поля CLV`() {
        assertThrows(IllegalArgumentException::class.java) { HypothesisVersion(0) }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.protocol(familySize = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.protocol(id = "bad id")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.protocol(familyId = "bad/family")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.protocol().copy(
                metricDefinition = MetricDefinition("CLV", reference = null, direction = "greater"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.protocol().copy(
                metricDefinition = MetricDefinition("CLV", reference = "pinnacle", direction = null),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.protocol().copy(sources = emptyList())
        }
        val protocol = HypothesisTestSupport.protocol()
        assertEquals("hypothesis-protocol-v1", protocol.schemaVersion)
        assertEquals(1, protocol.version.value)
    }

    @Test
    fun `семейство не может содержать больше членов, чем family_size`() {
        val member = HypothesisVersionRef("h1", HypothesisVersion(1))
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisFamily("fam", familySize = 1, members = listOf(member, HypothesisVersionRef("h2", HypothesisVersion(1))))
        }
        val family = HypothesisFamily("fam", familySize = 2, members = listOf(member))
        assertEquals(2, family.familySize)
    }

    @Test
    fun `наблюдение проверяет коэффициенты, вероятность и идентификатор события`() {
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.observation("f1", odds = "1.00")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.observation("f1", strategyProbability = "1.0")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.observation("f1", strategyProbability = "0.0")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Observation(
                eventId = " ",
                tournament = null,
                market = Market.X1X2,
                league = "E0",
                selection = Selection.HOME,
                odds = BigDecimal("2.00"),
                stake = BigDecimal("10.00"),
                pnl = BigDecimal.ZERO,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.observation("f1", stake = "-1")
        }
    }

    @Test
    fun `источник и метрики проверяют хэш и покрытие`() {
        assertThrows(IllegalArgumentException::class.java) {
            EvaluationSource(HypothesisTestSupport.protocol().dataset, "not-a-hash")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.metrics(clvCoverage = "1.5")
        }
        val source = EvaluationSource(HypothesisTestSupport.protocol().dataset, "b".repeat(64))
        assertEquals("b".repeat(64), source.inputHash)
    }

    @Test
    fun `отчёт не является доказательством Gate M1 и проверяет семейство`() {
        val evaluation = HypothesisTestSupport.evaluation()
        assertFalse(evaluation.gateM1Evidence)
        assertEquals(HypothesisEvaluation.NOTICE, evaluation.notice)
        assertTrue(evaluation.notice.contains("не доказательство Gate M1"))

        assertThrows(IllegalArgumentException::class.java) {
            evaluation.copy(gateM1Evidence = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            evaluation.copy(familyId = "other")
        }
        assertThrows(IllegalArgumentException::class.java) {
            evaluation.copy(familySize = 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            evaluation.copy(reasons = emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            evaluation.copy(protocolHash = "xyz")
        }
    }
}

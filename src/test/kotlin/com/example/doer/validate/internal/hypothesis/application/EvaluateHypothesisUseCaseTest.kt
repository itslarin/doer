package com.example.doer.validate.internal.hypothesis.application

import com.example.doer.validate.hypothesis.HypothesisTestSupport
import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.FileHypothesisRegistry
import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.HypothesisJson
import com.example.doer.validate.internal.hypothesis.domain.Decision
import com.example.doer.validate.internal.hypothesis.domain.EvaluateHypothesis
import com.example.doer.validate.internal.hypothesis.domain.HypothesisEvaluation
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.HypothesisVersion
import com.example.doer.validate.internal.hypothesis.domain.ObservationBatch
import com.example.doer.validate.internal.hypothesis.domain.SplitDimension
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class EvaluateHypothesisUseCaseTest {

    @TempDir
    lateinit var tempDir: Path

    private val generatedAt = Instant.parse("2026-12-26T12:00:00Z")
    private val replicates = 200

    private fun positiveBatch(): ObservationBatch = HypothesisTestSupport.batch(
        observations = HypothesisTestSupport.positiveObservations(count = 5, season = "2425", prefix = "in") +
            HypothesisTestSupport.positiveObservations(count = 10, season = "2526", prefix = "out"),
        comparator = HypothesisTestSupport.positiveObservations(count = 10, prefix = "cmp"),
    )

    private fun negativeBatch(): ObservationBatch {
        val closing = HypothesisTestSupport.closingX1x2
        val out = (1..10).map { index ->
            HypothesisTestSupport.observation(
                eventId = "out-$index",
                season = "2526",
                odds = "1.80",
                pnl = "-10.00",
                won = false,
                marketOutcome = Selection.AWAY,
                closingOdds = closing,
            )
        }
        return HypothesisTestSupport.batch(
            observations = out,
            comparator = HypothesisTestSupport.positiveObservations(count = 10, prefix = "cmp"),
        )
    }

    @Test
    fun `полный сценарий - протокол из реестра, отчёт записан, повторный запуск даёт тот же JSON`() {
        val protocol = HypothesisTestSupport.protocol()
        val registry = FileHypothesisRegistry(tempDir.resolve("h1"))
        registry.saveProtocol(protocol)
        val batch = positiveBatch()
        val source = ObservationSource { batch }
        val useCase = EvaluateHypothesisUseCase(registry, source, replicates)

        val evaluation = useCase.evaluate(protocol.id, protocol.version, generatedAt)

        assertEquals(Decision.CONTINUE_RESEARCH, evaluation.decision)
        assertEquals(protocol.id, evaluation.protocolId)
        assertEquals(protocol.version, evaluation.protocolVersion)
        assertEquals(HypothesisJson.protocolHash(protocol), evaluation.protocolHash)
        assertEquals(protocol.familyId, evaluation.familyId)
        assertEquals(protocol.familySize, evaluation.familySize)
        assertEquals(generatedAt, evaluation.generatedAt)
        assertEquals("test-source-v1", evaluation.source.sourceVersion)
        assertEquals(EvaluateHypothesis.inputHash(batch), evaluation.source.inputHash)
        assertEquals(SplitDimension.SEASON, evaluation.splits.dimension)
        assertEquals(5, evaluation.splits.inSample.metrics.nBets)
        assertEquals(10, evaluation.splits.outOfSample.metrics.nBets)
        assertNotNull(evaluation.comparator)
        assertNotNull(evaluation.calibration)
        assertEquals(protocol.comparator.name, evaluation.comparator!!.name)
        assertFalse(evaluation.gateM1Evidence)
        assertTrue(evaluation.gateM1Evidence.not())
        assertTrue(evaluation.notice.contains("не доказательство Gate M1"))
        assertTrue(evaluation.reasons.isNotEmpty())
        assertTrue(evaluation.family.entries.any { it.target && it.hypothesisId == protocol.id })
        assertEquals("0", evaluation.family.rawP.stripTrailingZeros().toPlainString())

        val savedPath = registry.evaluationPath(evaluation)
        assertTrue(Files.isRegularFile(savedPath))
        val saved = HypothesisJson.decodeEvaluation(Files.readString(savedPath))
        assertEquals(evaluation, saved)
        assertEquals(1, registry.listEvaluations().size)
        registry.validateSnapshot()

        val firstJson = HypothesisJson.encodeEvaluation(evaluation)
        assertThrows(IllegalArgumentException::class.java) {
            useCase.evaluate(protocol.id, protocol.version, generatedAt)
        }
        assertEquals(firstJson, Files.readString(savedPath).trimEnd())

        val secondRegistry = FileHypothesisRegistry(tempDir.resolve("h2"))
        secondRegistry.saveProtocol(protocol)
        val repeated = EvaluateHypothesisUseCase(secondRegistry, source, replicates)
            .evaluate(protocol.id, protocol.version, generatedAt)
        assertEquals(evaluation, repeated)
        assertEquals(firstJson, HypothesisJson.encodeEvaluation(repeated))
        assertEquals(
            Files.readString(savedPath),
            Files.readString(secondRegistry.evaluationPath(repeated)),
        )
    }

    @Test
    fun `незарегистрированная гипотеза отвергается до обращения к источнику`() {
        val protocol = HypothesisTestSupport.protocol()
        val registry = FileHypothesisRegistry(tempDir.resolve("h"))
        var sourceCalls = 0
        val useCase = EvaluateHypothesisUseCase(
            registry,
            ObservationSource {
                sourceCalls++
                positiveBatch()
            },
            replicates,
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            useCase.evaluate(protocol.id, protocol.version, generatedAt)
        }
        assertTrue(error.message!!.contains("не зарегистрирован"), error.message)
        assertEquals(0, sourceCalls)
        assertTrue(registry.listEvaluations().isEmpty())
    }

    @Test
    fun `отрицательный результат сохраняется в реестре`() {
        val protocol = HypothesisTestSupport.protocol()
        val registry = FileHypothesisRegistry(tempDir.resolve("h"))
        registry.saveProtocol(protocol)
        val batch = negativeBatch()
        val useCase = EvaluateHypothesisUseCase(registry, ObservationSource { batch }, replicates)

        val evaluation = useCase.evaluate(protocol.id, protocol.version, generatedAt)

        assertEquals(Decision.REJECT_CANDIDATE, evaluation.decision)
        assertTrue(evaluation.reasons.isNotEmpty())
        assertTrue(
            evaluation.reasons.any { it.contains("эффект основной метрики не положителен") },
            evaluation.reasons.toString(),
        )
        assertFalse(evaluation.gateM1Evidence)
        assertTrue(Files.isRegularFile(registry.evaluationPath(evaluation)))
        assertEquals(listOf(evaluation), registry.listEvaluations())
    }

    @Test
    fun `INSUFFICIENT_DATA с пустым OOS сохраняется и не трактуется как подтверждение`() {
        val protocol = HypothesisTestSupport.protocol()
        val registry = FileHypothesisRegistry(tempDir.resolve("h"))
        registry.saveProtocol(protocol)
        val batch = HypothesisTestSupport.batch(
            observations = HypothesisTestSupport.positiveObservations(count = 5, season = "2425", prefix = "in"),
            comparator = emptyList(),
        )
        val useCase = EvaluateHypothesisUseCase(registry, ObservationSource { batch }, replicates)

        val evaluation = useCase.evaluate(protocol.id, protocol.version, generatedAt)

        assertEquals(Decision.INSUFFICIENT_DATA, evaluation.decision)
        assertTrue(evaluation.reasons.any { it.contains("OOS пуст") }, evaluation.reasons.toString())
        assertFalse(evaluation.gateM1Evidence)
        assertTrue(Files.isRegularFile(registry.evaluationPath(evaluation)))
        assertEquals(listOf(evaluation), registry.listEvaluations())
    }

    @Test
    fun `семейная поправка учитывает уже оценённые гипотезы семейства и недостающие как p=1`() {
        val first = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 2)
        val second = HypothesisTestSupport.protocol(id = "h2", familyId = "fam", familySize = 2)
        val registry = FileHypothesisRegistry(tempDir.resolve("h"))
        registry.saveProtocol(first)
        registry.saveProtocol(second)
        val batch = positiveBatch()
        val seen = mutableListOf<String>()
        val useCase = EvaluateHypothesisUseCase(
            registry,
            ObservationSource { protocol ->
                seen += protocol.id
                batch
            },
            replicates,
        )

        val firstEvaluation = useCase.evaluate("h1", HypothesisVersion(1), generatedAt)
        assertEquals(listOf("h1"), seen)
        assertEquals(2, firstEvaluation.family.familySize)
        assertEquals(2, firstEvaluation.family.entries.size)
        val h1Entry = firstEvaluation.family.entries.single { it.hypothesisId == "h1" }
        val h2Entry = firstEvaluation.family.entries.single { it.hypothesisId == "h2" }
        assertTrue(h1Entry.target)
        assertFalse(h1Entry.missing)
        assertFalse(h2Entry.target)
        assertTrue(h2Entry.missing)
        assertNull(h2Entry.rawP)

        val secondEvaluation = useCase.evaluate(
            "h2",
            HypothesisVersion(1),
            generatedAt.plusSeconds(60),
        )
        assertEquals(listOf("h1", "h2"), seen)
        val entries = secondEvaluation.family.entries
        assertEquals(setOf("h1", "h2"), entries.map { it.hypothesisId }.toSet())
        val secondH2 = entries.single { it.hypothesisId == "h2" }
        val secondH1 = entries.single { it.hypothesisId == "h1" }
        assertTrue(secondH2.target)
        assertFalse(secondH2.missing)
        assertFalse(secondH1.target)
        assertFalse(secondH1.missing)
        assertNotNull(secondH1.rawP)
        // Holm по полному family_size=2: оба p=0 => скорректированные 0.
        assertEquals(0, BigDecimal.ZERO.compareTo(secondH1.adjustedP))
        assertEquals(0, BigDecimal.ZERO.compareTo(secondH2.adjustedP))
        assertEquals(2, registry.listEvaluations().size)
    }

    @Test
    fun `невалидный реестр отклоняется до оценки и записи`() {
        val protocol = HypothesisTestSupport.protocol()
        val evaluation = HypothesisTestSupport.evaluation(protocol = protocol)
        val saved = mutableListOf<HypothesisEvaluation>()
        val registry = object : HypothesisRegistry {
            override fun saveProtocol(protocol: HypothesisProtocol): Path = error("не ожидается")

            override fun saveEvaluation(evaluation: HypothesisEvaluation): Path {
                saved += evaluation
                return Path.of("unused")
            }

            override fun findProtocol(
                hypothesisId: String,
                version: HypothesisVersion,
            ): HypothesisProtocol? = null

            override fun listProtocols(): List<HypothesisProtocol> = emptyList()

            override fun listEvaluations(): List<HypothesisEvaluation> = listOf(evaluation)
        }
        var sourceCalls = 0
        val useCase = EvaluateHypothesisUseCase(
            registry,
            ObservationSource {
                sourceCalls++
                positiveBatch()
            },
            replicates,
        )

        val errors = assertThrows(IllegalArgumentException::class.java) {
            useCase.evaluate(protocol.id, protocol.version, generatedAt)
        }
        assertTrue(errors.message!!.contains("невалиден"), errors.message)
        assertEquals(0, sourceCalls)
        assertTrue(saved.isEmpty())
    }
}

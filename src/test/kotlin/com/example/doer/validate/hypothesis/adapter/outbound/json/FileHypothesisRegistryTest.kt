package com.example.doer.validate.hypothesis.adapter.outbound.json

import com.example.doer.validate.hypothesis.HypothesisTestSupport
import com.example.doer.validate.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.hypothesis.domain.HypothesisRegistrySnapshot
import com.example.doer.validate.hypothesis.domain.HypothesisRegistryValidator
import com.example.doer.validate.hypothesis.domain.HypothesisVersion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class FileHypothesisRegistryTest {

    @TempDir
    lateinit var tempDir: Path

    private fun registry(root: Path = tempDir.resolve("hypotheses")) =
        FileHypothesisRegistry(root)

    @Test
    fun `протокол пишется по пути family-id hypothesis-id protocol-vN`() {
        val registry = registry()
        val protocol = HypothesisTestSupport.protocol(id = "line-drop-away", familyId = "line-movement")
        val path = registry.saveProtocol(protocol)

        val expected = tempDir.resolve("hypotheses")
            .resolve("line-movement")
            .resolve("line-drop-away")
            .resolve("protocol-v1.json")
        assertEquals(expected, path)
        assertTrue(Files.isRegularFile(path))
        assertEquals(protocol, HypothesisJson.decodeProtocol(Files.readString(path)))
        assertEquals(protocol, registry.findProtocol("line-drop-away", HypothesisVersion(1)))
        assertNull(registry.findProtocol("line-drop-away", HypothesisVersion(2)))
        assertEquals(listOf(protocol), registry.listProtocols())
        assertEquals(1, registry.snapshot().protocols.size)
        registry.validateSnapshot()
    }

    @Test
    fun `повторная запись того же протокола - ошибка, файл не перезаписывается`() {
        val registry = registry()
        val protocol = HypothesisTestSupport.protocol()
        val path = registry.saveProtocol(protocol)
        val original = Files.readString(path)
        val modified = protocol.copy(rule = protocol.rule.copy(description = "подменённое описание"))

        assertThrows(IllegalArgumentException::class.java) {
            registry.saveProtocol(modified)
        }
        assertEquals(original, Files.readString(path))
        assertEquals(protocol, HypothesisJson.decodeProtocol(Files.readString(path)))
        assertEquals(1, registry.listProtocols().size)
    }

    @Test
    fun `оценка пишется как eval-run-id и не перезаписывается`() {
        val registry = registry()
        val protocol = HypothesisTestSupport.protocol()
        registry.saveProtocol(protocol)
        val evaluation = HypothesisTestSupport.evaluation(protocol = protocol)
        val path = registry.saveEvaluation(evaluation)

        val expectedName = "eval-20261226T120000Z-${evaluation.protocolHash.take(12)}.json"
        assertEquals(
            tempDir.resolve("hypotheses")
                .resolve(protocol.familyId)
                .resolve(protocol.id)
                .resolve(expectedName),
            path,
        )
        assertEquals(expectedName, FileHypothesisRegistry.evaluationFileNameFor(evaluation))
        assertTrue(Files.isRegularFile(path))
        assertEquals(evaluation, HypothesisJson.decodeEvaluation(Files.readString(path)))
        assertEquals(listOf(evaluation), registry.listEvaluations())

        val contentBefore = Files.readString(path)
        assertThrows(IllegalArgumentException::class.java) {
            registry.saveEvaluation(evaluation)
        }
        assertEquals(contentBefore, Files.readString(path))
        assertEquals(1, registry.listEvaluations().size)
    }

    @Test
    fun `повторная оценка с другим временем добавляет новый файл, прежний сохраняется`() {
        val registry = registry()
        val protocol = HypothesisTestSupport.protocol()
        registry.saveProtocol(protocol)
        val first = HypothesisTestSupport.evaluation(protocol = protocol)
        val second = HypothesisTestSupport.evaluation(
            protocol = protocol,
            generatedAt = Instant.parse("2026-12-26T13:00:00Z"),
            decision = com.example.doer.validate.hypothesis.domain.Decision.REJECT_CANDIDATE,
            rawP = "0.010000000000",
        )
        val firstPath = registry.saveEvaluation(first)
        val secondPath = registry.saveEvaluation(second)

        assertTrue(firstPath != secondPath)
        assertTrue(Files.isRegularFile(firstPath))
        assertTrue(Files.isRegularFile(secondPath))
        assertEquals(listOf(first, second), registry.listEvaluations())
        registry.validateSnapshot()
    }

    @Test
    fun `family_size меньше числа протоколов семейства - ошибка, второй файл не создаётся`() {
        val registry = registry()
        val first = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 1)
        val second = HypothesisTestSupport.protocol(id = "h2", familyId = "fam", familySize = 1)
        registry.saveProtocol(first)

        val error = assertThrows(IllegalArgumentException::class.java) {
            registry.saveProtocol(second)
        }
        assertTrue(error.message!!.contains("family_size=1 меньше числа протоколов 2"), error.message)
        assertEquals(1, registry.listProtocols().size)
        assertNull(registry.findProtocol("h2", HypothesisVersion(1)))
    }

    @Test
    fun `оценка с чужим protocol_hash отвергается и файл не создаётся`() {
        val registry = registry()
        val protocol = HypothesisTestSupport.protocol()
        registry.saveProtocol(protocol)
        val forged = HypothesisTestSupport.evaluation(protocol = protocol)
            .copy(protocolHash = "0".repeat(64))

        val error = assertThrows(IllegalArgumentException::class.java) {
            registry.saveEvaluation(forged)
        }
        assertTrue(error.message!!.contains("protocol_hash"), error.message)
        assertTrue(registry.listEvaluations().isEmpty())
        assertTrue(Files.notExists(registry.evaluationPath(forged)))
    }

    @Test
    fun `оценка без зарегистрированного протокола отвергается и файл не создаётся`() {
        val registry = registry()
        val protocol = HypothesisTestSupport.protocol()
        val evaluation = HypothesisTestSupport.evaluation(protocol = protocol)

        val error = assertThrows(IllegalArgumentException::class.java) {
            registry.saveEvaluation(evaluation)
        }
        assertTrue(error.message!!.contains("незарегистрированный протокол"), error.message)
        assertTrue(registry.listEvaluations().isEmpty())
        assertTrue(Files.notExists(registry.evaluationPath(evaluation)))
    }

    @Test
    fun `список протоколов упорядочен по семейству, гипотезе и версии`() {
        val registry = registry()
        val b = HypothesisTestSupport.protocol(id = "b", familyId = "fam2", familySize = 1)
        val a1 = HypothesisTestSupport.protocol(id = "a", version = 1, familyId = "fam1", familySize = 1)
        val a2 = HypothesisTestSupport.protocol(id = "a", version = 2, familyId = "fam3", familySize = 1)
        registry.saveProtocol(b)
        registry.saveProtocol(a2)
        registry.saveProtocol(a1)

        assertEquals(listOf(a1, b, a2), registry.listProtocols())
        assertEquals(a1, registry.findProtocol("a", HypothesisVersion(1)))
        assertEquals(a2, registry.findProtocol("a", HypothesisVersion(2)))
    }

    @Test
    fun `валидатор реестра ловит дубли и незарегистрированные результаты`() {
        val protocol = HypothesisTestSupport.protocol()
        val evaluation = HypothesisTestSupport.evaluation(protocol = protocol)
        val errors = HypothesisRegistryValidator.validate(
            HypothesisRegistrySnapshot(
                protocols = listOf(protocol, protocol),
                evaluations = listOf(evaluation),
            ),
        )
        assertTrue(errors.any { it.contains("дубликат протокола") }, errors.toString())
        assertNotNull(errors.firstOrNull { it.contains("дубликат") })
    }
}

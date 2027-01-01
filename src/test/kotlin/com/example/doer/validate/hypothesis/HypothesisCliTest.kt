package com.example.doer.validate.hypothesis

import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.FileHypothesisRegistry
import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.HypothesisJson
import com.example.doer.validate.internal.hypothesis.domain.Decision
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.ObservationBatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class HypothesisCliTest {

    @TempDir
    lateinit var tempDir: Path

    private data class CliRun(val code: Int, val out: String, val err: String)

    private fun cli(batch: ObservationBatch = positiveBatch()) =
        HypothesisCli(source = { batch }, defaultRegistryRoot = tempDir.resolve("unused-default"))

    private fun HypothesisCli.run(vararg args: String): CliRun {
        val outBytes = ByteArrayOutputStream()
        val errBytes = ByteArrayOutputStream()
        val code = PrintStream(outBytes, true, StandardCharsets.UTF_8).use { out ->
            PrintStream(errBytes, true, StandardCharsets.UTF_8).use { err ->
                execute(args.toList().toTypedArray(), out, err)
            }
        }
        return CliRun(
            code = code,
            out = outBytes.toString(StandardCharsets.UTF_8),
            err = errBytes.toString(StandardCharsets.UTF_8),
        )
    }

    private fun positiveBatch(): ObservationBatch = HypothesisTestSupport.batch(
        observations = HypothesisTestSupport.positiveObservations(count = 5, season = "2425", prefix = "in") +
            HypothesisTestSupport.positiveObservations(count = 10, season = "2526", prefix = "out"),
        comparator = HypothesisTestSupport.positiveObservations(count = 10, prefix = "cmp"),
    )

    private fun writeProtocol(name: String, protocol: HypothesisProtocol): Path {
        val path = tempDir.resolve(name)
        Files.writeString(path, HypothesisJson.encodeProtocol(protocol) + "\n", StandardCharsets.UTF_8)
        return path
    }

    @Test
    fun `register - list - evaluate - out-dir и повторный list`() {
        val registryRoot = tempDir.resolve("registry")
        val protocol = HypothesisTestSupport.protocol()
        val protocolFile = writeProtocol("protocol.json", protocol)
        val outDir = tempDir.resolve("out")
        val cli = cli()

        val registered = cli.run(
            "register",
            "--protocol", protocolFile.toString(),
            "--registry", registryRoot.toString(),
        )
        assertEquals(0, registered.code, registered.err)
        assertTrue(registered.out.contains("зарегистрирован протокол line-drop-away v1"), registered.out)
        assertTrue(registered.out.contains("family_size=1"), registered.out)
        assertTrue(registered.err.isEmpty(), registered.err)
        val protocolSaved = registryRoot
            .resolve("line-movement")
            .resolve("line-drop-away")
            .resolve("protocol-v1.json")
        assertTrue(Files.isRegularFile(protocolSaved))

        val beforeEvaluation = cli.run("list", "--registry", registryRoot.toString())
        assertEquals(0, beforeEvaluation.code, beforeEvaluation.err)
        assertTrue(beforeEvaluation.out.contains("семейство line-movement (family_size=1, протоколов=1)"), beforeEvaluation.out)
        assertTrue(beforeEvaluation.out.contains("line-drop-away v1 — НЕ ОЦЕНЁН"), beforeEvaluation.out)

        val evaluated = cli.run(
            "evaluate",
            "--hypothesis-id", "line-drop-away",
            "--registry", registryRoot.toString(),
            "--generated-at", "2026-12-26T12:00:00Z",
            "--replicates", "200",
            "--out-dir", outDir.toString(),
        )
        assertEquals(0, evaluated.code, evaluated.err)
        assertTrue(evaluated.out.contains("оценка line-drop-away v1: CONTINUE_RESEARCH"), evaluated.out)
        assertTrue(evaluated.out.contains("отчёт в реестре:"), evaluated.out)
        assertTrue(evaluated.out.contains("экспорт отчёта:"), evaluated.out)

        val registry = FileHypothesisRegistry(registryRoot)
        val evaluation = registry.listEvaluations().single()
        assertEquals(Decision.CONTINUE_RESEARCH, evaluation.decision)
        assertFalse(evaluation.gateM1Evidence)
        val registryReport = registry.evaluationPath(evaluation)
        val exportedReport = outDir.resolve(FileHypothesisRegistry.evaluationFileNameFor(evaluation))
        assertTrue(Files.isRegularFile(registryReport))
        assertTrue(Files.isRegularFile(exportedReport))
        assertEquals(Files.readString(registryReport), Files.readString(exportedReport))
        assertEquals(evaluation, HypothesisJson.decodeEvaluation(Files.readString(exportedReport)))
        assertEquals(HypothesisJson.encodeEvaluation(evaluation) + "\n", Files.readString(registryReport))

        val afterEvaluation = cli.run("list", "--registry", registryRoot.toString())
        assertEquals(0, afterEvaluation.code, afterEvaluation.err)
        assertTrue(afterEvaluation.out.contains("line-drop-away v1 — CONTINUE_RESEARCH"), afterEvaluation.out)
    }

    @Test
    fun `evaluate без зарегистрированного протокола - ненулевой код и файл отчёта не создаётся`() {
        val registryRoot = tempDir.resolve("empty-registry")
        val run = cli().run(
            "evaluate",
            "--hypothesis-id", "line-drop-away",
            "--registry", registryRoot.toString(),
            "--generated-at", "2026-12-26T12:00:00Z",
        )
        assertEquals(1, run.code)
        assertTrue(run.err.contains("не зарегистрирован"), run.err)
        assertTrue(run.out.isEmpty(), run.out)
        assertTrue(Files.notExists(registryRoot) || evalFiles(registryRoot).isEmpty())
    }

    @Test
    fun `evaluate без --version берёт последнюю зарегистрированную версию`() {
        val registryRoot = tempDir.resolve("registry")
        val v1 = HypothesisTestSupport.protocol(version = 1, familyId = "fam-v1", familySize = 1)
        val v2 = HypothesisTestSupport.protocol(version = 2, familyId = "fam-v2", familySize = 1)
        val fileV1 = writeProtocol("v1.json", v1)
        val fileV2 = writeProtocol("v2.json", v2)
        val cli = cli()
        assertEquals(0, cli.run("register", "--protocol", fileV1.toString(), "--registry", registryRoot.toString()).code)
        assertEquals(0, cli.run("register", "--protocol", fileV2.toString(), "--registry", registryRoot.toString()).code)

        val run = cli.run(
            "evaluate",
            "--hypothesis-id", "line-drop-away",
            "--registry", registryRoot.toString(),
            "--generated-at", "2026-12-26T12:00:00Z",
            "--replicates", "200",
        )
        assertEquals(0, run.code, run.err)
        assertTrue(run.out.contains("оценка line-drop-away v2: CONTINUE_RESEARCH"), run.out)
        val saved = FileHypothesisRegistry(registryRoot).listEvaluations().single()
        assertEquals(2, saved.protocolVersion.value)
        assertEquals("fam-v2", saved.familyId)
        assertTrue(Files.isRegularFile(registryRoot.resolve("fam-v2").resolve("line-drop-away").resolve(FileHypothesisRegistry.evaluationFileNameFor(saved))))
    }

    @Test
    fun `повторный evaluate с тем же seed и входом воспроизводим, а тот же файл не перезаписывается`() {
        val batch = positiveBatch()
        val protocol = HypothesisTestSupport.protocol()
        val protocolFile = writeProtocol("protocol.json", protocol)
        val registryA = tempDir.resolve("registry-a")
        val registryB = tempDir.resolve("registry-b")
        val cli = cli(batch)
        assertEquals(0, cli.run("register", "--protocol", protocolFile.toString(), "--registry", registryA.toString()).code)
        assertEquals(0, cli.run("register", "--protocol", protocolFile.toString(), "--registry", registryB.toString()).code)

        val argsA = arrayOf(
            "evaluate",
            "--hypothesis-id", protocol.id,
            "--registry", registryA.toString(),
            "--generated-at", "2026-12-26T12:00:00Z",
            "--replicates", "200",
        )
        val argsB = argsA.copyOf().also { it[4] = registryB.toString() }
        val runA = cli.run(*argsA)
        assertEquals(0, runA.code, runA.err)
        val runB = cli.run(*argsB)
        assertEquals(0, runB.code, runB.err)

        val evaluationA = FileHypothesisRegistry(registryA).listEvaluations().single()
        val evaluationB = FileHypothesisRegistry(registryB).listEvaluations().single()
        assertEquals(evaluationA, evaluationB)
        assertEquals(
            HypothesisJson.encodeEvaluation(evaluationA) + "\n",
            Files.readString(FileHypothesisRegistry(registryA).evaluationPath(evaluationA)),
        )
        assertEquals(
            Files.readString(FileHypothesisRegistry(registryA).evaluationPath(evaluationA)),
            Files.readString(FileHypothesisRegistry(registryB).evaluationPath(evaluationB)),
        )

        val secondSame = cli.run(*argsA)
        assertEquals(1, secondSame.code)
        assertTrue(secondSame.err.contains("существует") || secondSame.err.contains("перезапись"), secondSame.err)
        assertEquals(1, FileHypothesisRegistry(registryA).listEvaluations().size)
    }

    @Test
    fun `пустой реестр list, ошибки подкоманд и незаполненного протокола`() {
        val cli = cli()
        val emptyList = cli.run("list", "--registry", tempDir.resolve("none").toString())
        assertEquals(0, emptyList.code, emptyList.err)
        assertTrue(emptyList.out.contains("реестр пуст"), emptyList.out)

        val noArgs = cli.run()
        assertEquals(1, noArgs.code)
        assertTrue(noArgs.err.contains("подкоманду"), noArgs.err)

        val unknown = cli.run("magic")
        assertEquals(1, unknown.code)
        assertTrue(unknown.err.contains("неизвестная подкоманда"), unknown.err)

        val missingProtocolFlag = cli.run("register", "--registry", tempDir.resolve("r").toString())
        assertEquals(1, missingProtocolFlag.code)
        assertTrue(missingProtocolFlag.err.contains("--protocol"), missingProtocolFlag.err)

        val incomplete = tempDir.resolve("incomplete.json")
        val json = HypothesisJson.encodeProtocol(HypothesisTestSupport.protocol())
        Files.writeString(incomplete, json.replace("\"seed\": 0,", ""), StandardCharsets.UTF_8)
        val invalidRegister = cli.run(
            "register",
            "--protocol", incomplete.toString(),
            "--registry", tempDir.resolve("r").toString(),
        )
        assertEquals(1, invalidRegister.code)
        assertTrue(invalidRegister.err.isNotEmpty())

        val badDateRegistry = tempDir.resolve("bad-date-registry")
        val validProtocolFile = writeProtocol("valid.json", HypothesisTestSupport.protocol())
        assertEquals(
            0,
            cli.run("register", "--protocol", validProtocolFile.toString(), "--registry", badDateRegistry.toString()).code,
        )
        val badDate = cli.run(
            "evaluate",
            "--hypothesis-id", "line-drop-away",
            "--registry", badDateRegistry.toString(),
            "--generated-at", "not-a-date",
        )
        assertEquals(1, badDate.code)
        assertTrue(badDate.err.contains("даты-времени"), badDate.err)
    }

    private fun evalFiles(root: Path): List<Path> {
        if (!Files.isDirectory(root)) return emptyList()
        return Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.fileName.toString().startsWith("eval-") }.toList()
        }
    }
}

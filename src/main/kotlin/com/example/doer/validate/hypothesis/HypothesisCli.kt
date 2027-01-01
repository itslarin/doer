package com.example.doer.validate.hypothesis

import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.FileHypothesisRegistry
import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.HypothesisJson
import com.example.doer.validate.internal.hypothesis.application.EvaluateHypothesisUseCase
import com.example.doer.validate.internal.hypothesis.application.ObservationSource
import com.example.doer.validate.internal.hypothesis.domain.HypothesisVersion
import java.io.IOException
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * CLI исследовательского слоя гипотез (ADR-0040, REQ-VALIDATE-008..011):
 * `register` — валидирует протокол и пишет `protocol-v<N>.json` в append-only
 * реестр; `evaluate` — требует зарегистрированный протокол, строит наблюдения
 * через [ObservationSource], пишет `eval-*.json` и опционально экспортирует
 * копию в `--out-dir`; `list` — семейства, протоколы и последние решения.
 *
 * CLI не смешивает регистрацию и оценку: `evaluate` без существующего протокола
 * завершается ненулевым кодом и не создаёт файл отчёта.
 */
class HypothesisCli(
    private val source: ObservationSource,
    private val defaultRegistryRoot: Path = Path.of("data", "hypotheses"),
) {
    fun execute(
        args: Array<String>,
        out: PrintStream = System.out,
        err: PrintStream = System.err,
    ): Int = try {
        run(args.toList(), out)
        0
    } catch (error: IllegalArgumentException) {
        err.println("ошибка: ${error.message}")
        1
    } catch (error: IllegalStateException) {
        err.println("ошибка: ${error.message}")
        1
    } catch (error: IOException) {
        err.println("ошибка ввода-вывода: ${error.message}")
        1
    } catch (error: java.time.DateTimeException) {
        err.println("ошибка даты-времени: ${error.message}")
        1
    }

    private fun run(args: List<String>, out: PrintStream) {
        require(args.isNotEmpty()) {
            "укажите подкоманду: register | evaluate | list"
        }
        val command = args.first()
        val values = parseArgs(args.drop(1))
        when (command) {
            "register" -> register(values, out)
            "evaluate" -> evaluate(values, out)
            "list" -> list(values, out)
            else -> throw IllegalArgumentException("неизвестная подкоманда '$command' (register | evaluate | list)")
        }
    }

    private fun register(values: Map<String, List<String>>, out: PrintStream) {
        val registryRoot = registryRoot(values)
        val protocolPath = Path.of(values.required("protocol"))
        val text = Files.readString(protocolPath, StandardCharsets.UTF_8).removePrefix("\uFEFF")
        val protocol = HypothesisJson.decodeProtocol(text)
        val registry = FileHypothesisRegistry(registryRoot)
        val saved = registry.saveProtocol(protocol)
        out.println(
            "зарегистрирован протокол ${protocol.id} v${protocol.version.value} " +
                "(семейство ${protocol.familyId}, family_size=${protocol.familySize}): $saved",
        )
    }

    private fun evaluate(values: Map<String, List<String>>, out: PrintStream) {
        val registryRoot = registryRoot(values)
        val registry = FileHypothesisRegistry(registryRoot)
        val hypothesisId = values.required("hypothesis-id")
        val versionArg = values.single("version")
        val version = if (versionArg != null) {
            HypothesisVersion(versionArg.toInt())
        } else {
            val latest = registry.listProtocols()
                .filter { it.id == hypothesisId }
                .maxByOrNull { it.version.value }
                ?: throw IllegalArgumentException(
                    "протокол $hypothesisId не зарегистрирован в реестре $registryRoot",
                )
            latest.version
        }
        if (registry.findProtocol(hypothesisId, version) == null) {
            throw IllegalArgumentException(
                "протокол $hypothesisId v${version.value} не зарегистрирован в реестре $registryRoot",
            )
        }
        val generatedAt = values.single("generated-at")?.let { Instant.parse(it) }
            ?: Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val replicates = values.single("replicates")?.toInt() ?: DEFAULT_REPLICATES
        val useCase = EvaluateHypothesisUseCase(
            registry = registry,
            source = source,
            replicates = replicates,
        )
        val evaluation = useCase.evaluate(
            hypothesisId = hypothesisId,
            version = version,
            generatedAt = generatedAt,
        )
        val registryFile = registry.evaluationPath(evaluation)
        out.println(
            "оценка ${evaluation.protocolId} v${evaluation.protocolVersion.value}: " +
                "${evaluation.decision} (${evaluation.reasons.first()})",
        )
        out.println("отчёт в реестре: $registryFile")
        val outDirArg = values.single("out-dir")
        if (outDirArg != null) {
            val outDir = Path.of(outDirArg)
            val exportPath = outDir.resolve(FileHypothesisRegistry.evaluationFileNameFor(evaluation))
            FileHypothesisRegistry.writeNewFile(
                exportPath,
                HypothesisJson.encodeEvaluation(evaluation) + "\n",
            )
            out.println("экспорт отчёта: $exportPath")
        }
    }

    private fun list(values: Map<String, List<String>>, out: PrintStream) {
        val registryRoot = registryRoot(values)
        val registry = FileHypothesisRegistry(registryRoot)
        registry.validateSnapshot()
        val protocols = registry.listProtocols()
        val evaluations = registry.listEvaluations()
        val latestByProtocol = evaluations
            .groupBy { it.protocolId to it.protocolVersion.value }
            .mapValues { (_, list) -> list.maxBy { it.generatedAt } }
        if (protocols.isEmpty()) {
            out.println("реестр пуст: $registryRoot")
            return
        }
        protocols.groupBy { it.familyId }.toSortedMap().forEach { (familyId, members) ->
            val familySize = members.first().familySize
            out.println("семейство $familyId (family_size=$familySize, протоколов=${members.size})")
            members.sortedWith(compareBy({ it.id }, { it.version.value })).forEach { protocol ->
                val decision = latestByProtocol[protocol.id to protocol.version.value]?.decision
                    ?: "НЕ ОЦЕНЁН"
                out.println("  ${protocol.id} v${protocol.version.value} — $decision")
            }
        }
    }

    private fun registryRoot(values: Map<String, List<String>>): Path =
        values.single("registry")?.let { Path.of(it) } ?: defaultRegistryRoot

    private fun parseArgs(args: List<String>): Map<String, List<String>> {
        val result = LinkedHashMap<String, MutableList<String>>()
        var index = 0
        while (index < args.size) {
            val key = args[index]
            require(key.startsWith("--")) { "ожидался флаг --key, получено $key" }
            require(index + 1 < args.size) { "нет значения для $key" }
            result.getOrPut(key.removePrefix("--")) { mutableListOf() } += args[index + 1]
            index += 2
        }
        return result
    }

    private fun Map<String, List<String>>.single(key: String): String? {
        val list = this[key] ?: return null
        require(list.size == 1) { "флаг --$key указан несколько раз" }
        return list.single()
    }

    private fun Map<String, List<String>>.required(key: String): String =
        single(key) ?: throw IllegalArgumentException("не передан обязательный флаг --$key")

    private companion object {
        const val DEFAULT_REPLICATES = 10_000
    }
}

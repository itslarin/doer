package com.example.doer.validate.internal.hypothesis.adapter.outbound.json

import com.example.doer.validate.internal.hypothesis.application.HypothesisRegistry
import com.example.doer.validate.internal.hypothesis.domain.HypothesisEvaluation
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRegistrySnapshot
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRegistryValidator
import com.example.doer.validate.internal.hypothesis.domain.HypothesisVersion
import java.nio.charset.StandardCharsets
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * Файловый append-only реестр гипотез (REQ-VALIDATE-008, ADR-0040):
 * `data/hypotheses/<family-id>/<hypothesis-id>/protocol-v<N>.json` и
 * `eval-<run-id>.json` (`run-id` = UTC timestamp + хэш протокола).
 * Существующие файлы не перезаписываются: коллизия имени — ошибка.
 */
class FileHypothesisRegistry(
    private val root: Path,
) : HypothesisRegistry {

    override fun saveProtocol(protocol: HypothesisProtocol): Path {
        val current = snapshot()
        val candidate = HypothesisRegistrySnapshot(
            protocols = current.protocols + protocol,
            evaluations = current.evaluations,
        )
        val errors = HypothesisRegistryValidator.validate(candidate)
        require(errors.isEmpty()) { "реестр гипотез невалиден: ${errors.joinToString("; ")}" }
        val path = protocolPath(protocol)
        writeNew(path, HypothesisJson.encodeProtocol(protocol) + "\n")
        return path
    }

    override fun saveEvaluation(evaluation: HypothesisEvaluation): Path {
        val current = snapshot()
        val candidate = HypothesisRegistrySnapshot(
            protocols = current.protocols,
            evaluations = current.evaluations + evaluation,
        )
        val errors = HypothesisRegistryValidator.validate(candidate).toMutableList()
        val protocol = current.protocols.firstOrNull {
            it.id == evaluation.protocolId && it.version == evaluation.protocolVersion
        }
        if (protocol != null && HypothesisJson.protocolHash(protocol) != evaluation.protocolHash) {
            errors += "результат ${evaluation.protocolId} v${evaluation.protocolVersion.value}: " +
                "protocol_hash=${evaluation.protocolHash} не совпадает с хэшем зарегистрированного протокола " +
                "${HypothesisJson.protocolHash(protocol)}"
        }
        require(errors.isEmpty()) { "реестр гипотез невалиден: ${errors.joinToString("; ")}" }
        val path = evaluationPath(evaluation)
        writeNew(path, HypothesisJson.encodeEvaluation(evaluation) + "\n")
        return path
    }

    override fun findProtocol(hypothesisId: String, version: HypothesisVersion): HypothesisProtocol? =
        listProtocols().firstOrNull { it.id == hypothesisId && it.version == version }

    override fun listProtocols(): List<HypothesisProtocol> {
        if (!Files.isDirectory(root)) return emptyList()
        val files = Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .filter { PROTOCOL_FILE.matches(it.fileName.toString()) }
                .sorted()
                .toList()
        }
        return files.map { path ->
            HypothesisJson.decodeProtocol(Files.readString(path, StandardCharsets.UTF_8))
        }.sortedWith(compareBy({ it.familyId }, { it.id }, { it.version.value }))
    }

    override fun listEvaluations(): List<HypothesisEvaluation> {
        if (!Files.isDirectory(root)) return emptyList()
        val files = Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .filter { it.fileName.toString().startsWith("eval-") && it.fileName.toString().endsWith(".json") }
                .sorted()
                .toList()
        }
        return files.map { path ->
            HypothesisJson.decodeEvaluation(Files.readString(path, StandardCharsets.UTF_8))
        }
    }

    fun protocolPath(protocol: HypothesisProtocol): Path =
        root.resolve(protocol.familyId)
            .resolve(protocol.id)
            .resolve("protocol-v${protocol.version.value}.json")

    fun evaluationPath(evaluation: HypothesisEvaluation): Path =
        root.resolve(evaluation.familyId)
            .resolve(evaluation.protocolId)
            .resolve(evaluationFileName(evaluation))

    fun evaluationFileName(evaluation: HypothesisEvaluation): String =
        evaluationFileNameFor(evaluation)

    private fun writeNew(path: Path, content: String) {
        writeNewFile(path, content)
    }

    companion object {
        private val PROTOCOL_FILE = Regex("^protocol-v[0-9]+\\.json$")

        /** Детерминированное имя отчёта: UTC timestamp + первые 12 символов хэша протокола. */
        fun evaluationFileNameFor(evaluation: HypothesisEvaluation): String {
            val timestamp = evaluation.generatedAt.toString()
                .replace("-", "")
                .replace(":", "")
            return "eval-$timestamp-${evaluation.protocolHash.take(12)}.json"
        }

        /** Запись нового файла без перезаписи (append-only). */
        fun writeNewFile(path: Path, content: String) {
            path.parent?.let { Files.createDirectories(it) }
            try {
                Files.writeString(
                    path,
                    content,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE,
                )
            } catch (_: FileAlreadyExistsException) {
                throw IllegalArgumentException(
                    "файл уже существует (append-only, перезапись запрещена): $path",
                )
            }
        }
    }
}

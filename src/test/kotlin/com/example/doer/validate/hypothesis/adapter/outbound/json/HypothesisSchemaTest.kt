package com.example.doer.validate.hypothesis.adapter.outbound.json

import com.example.doer.validate.hypothesis.HypothesisTestSupport
import com.example.doer.validate.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.hypothesis.domain.HypothesisRegistrySnapshot
import com.example.doer.validate.hypothesis.domain.HypothesisRegistryValidator
import com.example.doer.validate.hypothesis.domain.OosSplit
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path

/**
 * Проверка JSON-схем `hypothesis-protocol-v1` и `hypothesis-evaluation-v1` (REQ-VALIDATE-008..011):
 * эталонные примеры валидны, неполный протокол/пустой OOS/лишние поля/`gate_m1_evidence=true`
 * отвергаются; пересечение OOS и превышение `family_size` дополнительно проверяются доменом.
 */
class HypothesisSchemaTest {

    private fun schema(name: String): String {
        val active = Path.of("openspec/changes/add-hypothesis-evaluation/design/$name")
        if (Files.isRegularFile(active)) return Files.readString(active)
        val archiveRoot = Path.of("openspec/changes/archive")
        require(Files.isDirectory(archiveRoot)) { "схема $name не найдена ни в активном change, ни в архиве" }
        val archived = Files.list(archiveRoot).use { stream ->
            stream
                .filter { Files.isDirectory(it) && it.fileName.toString().endsWith("-add-hypothesis-evaluation") }
                .map { it.resolve("design/$name") }
                .filter { Files.isRegularFile(it) }
                .findFirst()
                .orElseThrow { IllegalStateException("схема $name не найдена в архиве") }
        }
        return Files.readString(archived)
    }

    private val protocolSchema by lazy { schema("hypothesis-protocol.schema.json") }
    private val evaluationSchema by lazy { schema("hypothesis-evaluation.schema.json") }

    @Test
    fun `схемы draft 2020-12 и пометка gate_m1_evidence const false`() {
        listOf(protocolSchema, evaluationSchema).forEach { text ->
            assertTrue(text.contains("https://json-schema.org/draft/2020-12/schema"))
            assertTrue(text.contains("\"additionalProperties\": false"))
        }
        assertFalse(JsonPath.read<Boolean>(evaluationSchema, "$.properties.gate_m1_evidence.const"))
        val decisionEnum = JsonPath.read<List<String>>(evaluationSchema, "$.properties.decision.enum")
        assertTrue(
            decisionEnum.containsAll(
                listOf("CONTINUE_RESEARCH", "REJECT_CANDIDATE", "INSUFFICIENT_DATA"),
            ),
        )
        val metrics = JsonPath.read<List<String>>(evaluationSchema, "$.required")
        assertTrue(metrics.containsAll(listOf("decision", "gate_m1_evidence", "notice", "protocol_hash")))
    }

    @Test
    fun `эталонные протокол и отчёт проходят схемы`() {
        val protocolJson = HypothesisJson.encodeProtocol(HypothesisTestSupport.protocol())
        val evaluationJson = HypothesisJson.encodeEvaluation(HypothesisTestSupport.evaluation())
        val protocolErrors = MiniSchemaValidator.validate(protocolSchema, protocolJson)
        assertTrue(protocolErrors.isEmpty(), protocolErrors.toString())
        val evaluationErrors = MiniSchemaValidator.validate(evaluationSchema, evaluationJson)
        assertTrue(evaluationErrors.isEmpty(), evaluationErrors.toString())
    }

    @Test
    fun `записи data-hypotheses проходят схемы, инварианты реестра и RES-02`() {
        val root = Path.of("data", "hypotheses")
        assertTrue(Files.isDirectory(root), "каталог реестра гипотез не найден: $root")
        val files = Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".json") }
                .sorted()
                .toList()
        }
        assertTrue(files.isNotEmpty(), "в реестре нет JSON-записей")
        val protocols = files.filter { it.fileName.toString().startsWith("protocol-v") }.map { path ->
            val text = Files.readString(path)
            val errors = MiniSchemaValidator.validate(protocolSchema, text)
            assertTrue(errors.isEmpty(), "$path: $errors")
            HypothesisJson.decodeProtocol(text)
        }
        val evaluations = files.filter { it.fileName.toString().startsWith("eval-") }.map { path ->
            val text = Files.readString(path)
            val errors = MiniSchemaValidator.validate(evaluationSchema, text)
            assertTrue(errors.isEmpty(), "$path: $errors")
            HypothesisJson.decodeEvaluation(text)
        }
        val errors = HypothesisRegistryValidator.validate(HypothesisRegistrySnapshot(protocols, evaluations))
        assertTrue(errors.isEmpty(), errors.toString())
        for (evaluation in evaluations) {
            val protocol = protocols.single {
                it.id == evaluation.protocolId && it.version == evaluation.protocolVersion
            }
            assertEquals(HypothesisJson.protocolHash(protocol), evaluation.protocolHash)
            assertEquals(false, evaluation.gateM1Evidence)
        }

        val protocol = protocols.single { it.id == "away-open-to-h1-drop-0.03" }
        assertEquals("res-02-line-movement", protocol.familyId)
        assertEquals("true", protocol.dataset.extra["backfill"])
        assertEquals("RES-02", protocol.dataset.extra["backfill_of"])
        val evaluation = evaluations.single { it.protocolId == protocol.id }
        assertEquals("REJECT_CANDIDATE", evaluation.decision.name)
        assertEquals(false, evaluation.gateM1Evidence)
        assertEquals("0.994074833110", evaluation.family.rawP.toPlainString())
        assertEquals("8d746f833333a511bc9df013d3246d03991e8a07743ff24242e164dafb448699", evaluation.source.inputHash)
        assertTrue(evaluation.splits.outOfSample.metrics.nBets == 1200)
        assertTrue(evaluation.splits.outOfSample.metrics.nEvents == 512)
        assertEquals(2148, evaluation.comparator!!.metrics.nBets)
        assertEquals(762, evaluation.comparator!!.metrics.nEvents)
        assertTrue(files.any { it.fileName.toString() == FileHypothesisRegistry.evaluationFileNameFor(evaluation) })
    }

    @Test
    fun `неполный протокол и лишнее поле не проходят схему`() {
        val protocolJson = HypothesisJson.encodeProtocol(HypothesisTestSupport.protocol())
        val incomplete = JsonPath.parse(protocolJson).delete("$.seed").jsonString()
        val missingErrors = MiniSchemaValidator.validate(protocolSchema, incomplete)
        assertTrue(missingErrors.any { it.contains("не хватает") && it.contains("seed") }, missingErrors.toString())
        assertThrows(IllegalStateException::class.java) {
            HypothesisJson.decodeProtocol(incomplete)
        }

        val missingSources = JsonPath.parse(protocolJson).delete("$.sources").jsonString()
        val sourcesErrors = MiniSchemaValidator.validate(protocolSchema, missingSources)
        assertTrue(sourcesErrors.any { it.contains("sources") }, sourcesErrors.toString())

        val withExtra = JsonPath.parse(protocolJson).put("$", "unexpected", "x").jsonString()
        val extraErrors = MiniSchemaValidator.validate(protocolSchema, withExtra)
        assertTrue(extraErrors.any { it.contains("unexpected") }, extraErrors.toString())
    }

    @Test
    fun `пустой OOS и пересечение OOS отвергаются`() {
        val protocolJson = HypothesisJson.encodeProtocol(HypothesisTestSupport.protocol())
        val emptyOos = JsonPath.parse(protocolJson)
            .set("$.split.out_of_sample", emptyList<String>())
            .jsonString()
        val schemaErrors = MiniSchemaValidator.validate(protocolSchema, emptyOos)
        assertTrue(schemaErrors.any { it.contains("out_of_sample") }, schemaErrors.toString())
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisJson.decodeProtocol(emptyOos)
        }

        assertThrows(IllegalArgumentException::class.java) {
            OosSplit(
                dimension = HypothesisTestSupport.protocol().split.dimension,
                inSample = listOf("2425"),
                outOfSample = listOf("2425"),
            )
        }
        val overlap = JsonPath.parse(protocolJson)
            .set("$.split.out_of_sample", listOf("2425"))
            .jsonString()
        val decodeError = assertThrows(IllegalArgumentException::class.java) {
            HypothesisJson.decodeProtocol(overlap)
        }
        assertTrue(decodeError.message!!.contains("пересекаются"), decodeError.message)
    }

    @Test
    fun `family_size меньше числа протоколов семейства отвергается валидатором`() {
        val first = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 1)
        val second = HypothesisTestSupport.protocol(id = "h2", familyId = "fam", familySize = 1)
        val errors = HypothesisRegistryValidator.validate(
            HypothesisRegistrySnapshot(listOf(first, second), emptyList()),
        )
        assertTrue(errors.any { it.contains("family_size=1 меньше числа протоколов 2") }, errors.toString())
    }

    @Test
    fun `отчёт с gate_m1_evidence=true и неверным решением не проходит схему`() {
        val evaluationJson = HypothesisJson.encodeEvaluation(HypothesisTestSupport.evaluation())
        val forgedEvidence = evaluationJson.replace(
            "\"gate_m1_evidence\": false",
            "\"gate_m1_evidence\": true",
        )
        val evidenceErrors = MiniSchemaValidator.validate(evaluationSchema, forgedEvidence)
        assertTrue(evidenceErrors.any { it.contains("gate_m1_evidence") }, evidenceErrors.toString())

        val unknownDecision = JsonPath.parse(evaluationJson)
            .set("$.decision", "ACCEPT")
            .jsonString()
        val decisionErrors = MiniSchemaValidator.validate(evaluationSchema, unknownDecision)
        assertTrue(decisionErrors.any { it.contains("decision") }, decisionErrors.toString())

        val missingProtocolHash = JsonPath.parse(evaluationJson).delete("$.protocol_hash").jsonString()
        val errors = MiniSchemaValidator.validate(evaluationSchema, missingProtocolHash)
        assertTrue(errors.any { it.contains("protocol_hash") }, errors.toString())

        val tooManyProtocols = HypothesisTestSupport.protocol(familySize = 1)
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisTestSupport.evaluation(protocol = tooManyProtocols).copy(familySize = 2)
        }
    }

    /**
     * Минимальный валидатор подмножества JSON Schema draft 2020-12, используемого в контрактах
     * (`$ref`, `anyOf`, `type`, `required`, `properties`, `additionalProperties`, `items`,
     * `minItems`, `uniqueItems`, `enum`, `const`, `pattern`, `minLength`, `minimum`).
     * Новых зависимостей не требует (`pom.xml` не меняется).
     */
    private object MiniSchemaValidator {
        fun validate(schemaText: String, jsonText: String): List<String> {
            val schema = JsonPath.read<Any>(schemaText, "$") as Map<String, Any?>
            val json = JsonPath.read<Any>(jsonText, "$")
            val errors = mutableListOf<String>()
            check(schema, json, schema, "$", errors)
            return errors
        }

        private fun check(
            schema: Map<String, Any?>,
            value: Any?,
            root: Map<String, Any?>,
            path: String,
            errors: MutableList<String>,
        ) {
            val ref = schema["\$ref"] as? String
            if (ref != null) {
                val resolved = resolve(ref, root)
                check(resolved, value, root, path, errors)
                return
            }
            val anyOf = schema["anyOf"] as? List<*>
            if (anyOf != null) {
                val matched = anyOf.any { branch ->
                    @Suppress("UNCHECKED_CAST")
                    val subErrors = mutableListOf<String>()
                    check(branch as Map<String, Any?>, value, root, path, subErrors)
                    subErrors.isEmpty()
                }
                if (!matched) errors += "$path: не подходит ни под одну ветвь anyOf"
                return
            }
            val typeError = typeError(schema["type"], value)
            if (typeError != null) {
                errors += "$path: $typeError"
                return
            }
            if (schema.containsKey("const") && schema["const"] != value) {
                errors += "$path: значение $value ≠ const ${schema["const"]}"
            }
            val enum = schema["enum"] as? List<*>
            if (enum != null && enum.none { it == value }) {
                errors += "$path: значение $value не входит в enum $enum"
            }
            when (value) {
                is String -> checkString(schema, value, path, errors)
                is Number -> {
                    val minimum = schema["minimum"]
                    if (minimum is Number && BigDecimal(value.toString()) < BigDecimal(minimum.toString())) {
                        errors += "$path: $value < minimum $minimum"
                    }
                }

                is List<*> -> checkArray(schema, value, root, path, errors)
                is Map<*, *> -> checkObject(schema, value, root, path, errors)
            }
        }

        private fun checkString(
            schema: Map<String, Any?>,
            value: String,
            path: String,
            errors: MutableList<String>,
        ) {
            val minLength = schema["minLength"] as? Number
            if (minLength != null && value.length < minLength.toInt()) {
                errors += "$path: длина строки меньше minLength=$minLength"
            }
            val pattern = schema["pattern"] as? String
            if (pattern != null && !Regex(pattern).matches(value)) {
                errors += "$path: '$value' не соответствует pattern $pattern"
            }
        }

        private fun checkArray(
            schema: Map<String, Any?>,
            value: List<*>,
            root: Map<String, Any?>,
            path: String,
            errors: MutableList<String>,
        ) {
            val minItems = schema["minItems"] as? Number
            if (minItems != null && value.size < minItems.toInt()) {
                errors += "$path: элементов ${value.size} меньше minItems=$minItems"
            }
            if (schema["uniqueItems"] == true && value.map { it.toString() }.distinct().size != value.size) {
                errors += "$path: элементы массива не уникальны"
            }
            @Suppress("UNCHECKED_CAST")
            val items = schema["items"] as? Map<String, Any?>
            if (items != null) {
                value.forEachIndexed { index, item ->
                    check(items, item, root, "$path[$index]", errors)
                }
            }
        }

        private fun checkObject(
            schema: Map<String, Any?>,
            value: Map<*, *>,
            root: Map<String, Any?>,
            path: String,
            errors: MutableList<String>,
        ) {
            val required = (schema["required"] as? List<*>)?.map { it.toString() }.orEmpty()
            val missing = required.filter { it !in value.keys }
            if (missing.isNotEmpty()) {
                errors += "$path: не хватает обязательных полей $missing"
            }
            @Suppress("UNCHECKED_CAST")
            val properties = (schema["properties"] as? Map<String, Any?>).orEmpty()
            val additional = schema["additionalProperties"]
            for (key in value.keys) {
                val name = key.toString()
                val propertySchema = properties[name]
                when {
                    propertySchema != null -> {
                        @Suppress("UNCHECKED_CAST")
                        check(propertySchema as Map<String, Any?>, value[key], root, "$path.$name", errors)
                    }

                    additional == false -> errors += "$path: лишнее поле $name"
                    additional is Map<*, *> -> {
                        @Suppress("UNCHECKED_CAST")
                        check(additional as Map<String, Any?>, value[key], root, "$path.$name", errors)
                    }
                }
            }
        }

        private fun typeError(type: Any?, value: Any?): String? {
            if (type == null) return null
            val types = when (type) {
                is String -> listOf(type)
                is List<*> -> type.map { it.toString() }
                else -> error("некорректный type в схеме: $type")
            }
            fun matches(expected: String): Boolean = when (expected) {
                "object" -> value is Map<*, *>
                "array" -> value is List<*>
                "string" -> value is String
                "boolean" -> value is Boolean
                "integer" -> value is Number && BigDecimal(value.toString()).stripTrailingZeros().scale() <= 0
                "number" -> value is Number
                "null" -> value == null
                else -> error("неизвестный type в схеме: $expected")
            }
            return if (types.any(::matches)) null else "тип значения не соответствует $types"
        }

        @Suppress("UNCHECKED_CAST")
        private fun resolve(ref: String, root: Map<String, Any?>): Map<String, Any?> {
            require(ref.startsWith("#/")) { "поддерживаются только локальные \$ref: $ref" }
            var current: Any? = root
            for (part in ref.removePrefix("#/").split('/')) {
                current = (current as Map<String, Any?>)[part]
                    ?: error("неразрешимый \$ref: $ref")
            }
            return current as Map<String, Any?>
        }
    }
}

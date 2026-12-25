package com.example.doer.strategy

import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Collectors

class BaselineStrategyConfigJsonTest {
    private fun schema(): String {
        val active = Path.of("openspec/changes/add-strategy/design/strategy-config.schema.json")
        if (Files.exists(active)) return Files.readString(active)
        val archive = Path.of("openspec/changes/archive")
        val dirs = Files.list(archive).use { it.collect(Collectors.toList()) }
        val archived = dirs.firstOrNull { it.fileName.toString().endsWith("-add-strategy") }
            ?: error("архив change add-strategy не найден")
        return Files.readString(archived.resolve("design/strategy-config.schema.json"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun readObject(json: String, path: String): Map<String, Any?> =
        JsonPath.read<Any>(json, path) as Map<String, Any?>

    private fun schemaKeys(schemaText: String, path: String): Set<String> =
        readObject(schemaText, path).keys

    private fun schemaList(schemaText: String, path: String): List<String> =
        JsonPath.read<Any>(schemaText, path) as List<String>

    private fun config() = BaselineStrategyConfig(
        accountId = com.example.doer.shared.AccountId("acc-1"),
        descriptor = StrategyDescriptor("baseline-elo-form", "v1", producesEvidence = true),
        params = BaselineStrategyParams(
            eloInitialRating = java.math.BigDecimal("1500"),
            eloKFactor = java.math.BigDecimal("20"),
            eloHomeAdvantage = java.math.BigDecimal("60"),
            formWindow = 5,
            formWeight = java.math.BigDecimal("50"),
            restDaysCap = 7,
            restWeight = java.math.BigDecimal("10"),
            drawProbability = java.math.BigDecimal("0.25"),
            minEdge = java.math.BigDecimal("0.02"),
            quoteBookmaker = com.example.doer.shared.BookmakerId("MARKET_AVG"),
        ),
    )

    @Test
    fun `конфигурация детерминирована, переживает round-trip и соответствует схеме`() {
        val config = config()
        val json = BaselineStrategyConfigJson.encode(config)
        assertEquals(json, BaselineStrategyConfigJson.encode(config))
        val decoded = BaselineStrategyConfigJson.decode(json)
        assertEquals(config, decoded)
        assertEquals(json, BaselineStrategyConfigJson.encode(decoded))
        assertFalse(json.contains("produces_evidence"))

        val schemaText = schema()
        val actual = readObject(json, "$")
        assertEquals(schemaKeys(schemaText, "$.properties"), actual.keys)
        assertTrue(actual.keys.containsAll(schemaList(schemaText, "$.required")))
        assertEquals(
            schemaKeys(schemaText, "$.properties.descriptor.properties"),
            readObject(json, "$.descriptor").keys,
        )
        assertEquals(
            schemaKeys(schemaText, "$.properties.params.properties"),
            readObject(json, "$.params").keys,
        )
        assertFalse(schemaText.contains("produces_evidence"))
    }

    @Test
    fun `кодек отклоняет недостающие и лишние поля`() {
        val json = BaselineStrategyConfigJson.encode(config())
        assertThrows(IllegalArgumentException::class.java) {
            BaselineStrategyConfigJson.decode(json.replace("\"min_edge\": \"0.02\",", ""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BaselineStrategyConfigJson.decode(json.replace("\"schema_version\"", "\"extra\": \"x\",\n  \"schema_version\""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BaselineStrategyConfigJson.decode(json.replace("\"params\": {", "\"extra\": \"x\",\n  \"params\": {"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BaselineStrategyConfigJson.decode(json.replace("strategy-config-v1", "v2"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BaselineStrategyConfigJson.decode(json.replace("baseline-elo-form", "stub"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BaselineStrategyConfigJson.decode(json.replace("\"0.25\"", "\"1.25\""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BaselineStrategyConfigJson.decode(json.replace("\"form_window\": 5", "\"form_window\": \"abc\""))
        }
    }
}

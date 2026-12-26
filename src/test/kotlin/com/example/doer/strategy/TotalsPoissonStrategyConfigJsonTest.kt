package com.example.doer.strategy

import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Collectors

class TotalsPoissonStrategyConfigJsonTest {
    private fun schema(): String {
        val active = Path.of("openspec/changes/add-totals-poisson-strategy/design/totals-poisson-config.schema.json")
        if (Files.exists(active)) return Files.readString(active)
        val archive = Path.of("openspec/changes/archive")
        val dirs = Files.list(archive).use { it.collect(Collectors.toList()) }
        val archived = dirs.firstOrNull { it.fileName.toString().endsWith("-add-totals-poisson-strategy") }
            ?: error("архив change add-totals-poisson-strategy не найден")
        return Files.readString(archived.resolve("design/totals-poisson-config.schema.json"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun readObject(json: String, path: String): Map<String, Any?> =
        JsonPath.read<Any>(json, path) as Map<String, Any?>

    private fun schemaKeys(schemaText: String, path: String): Set<String> =
        readObject(schemaText, path).keys

    private fun schemaList(schemaText: String, path: String): List<String> =
        JsonPath.read<Any>(schemaText, path) as List<String>

    private fun config() = TotalsPoissonStrategyConfig(
        accountId = AccountId("acc-1"),
        descriptor = StrategyDescriptor(
            TotalsPoissonStrategyConfig.TOTALS_NAME,
            "v1",
            producesEvidence = true,
        ),
        params = TotalsPoissonStrategyParams(
            windowMatches = 10,
            smoothingMatches = BigDecimal("5"),
            homeFactor = BigDecimal("1.10"),
            minEdge = BigDecimal("0.05"),
            quoteBookmaker = BookmakerId("MARKET_AVG"),
        ),
    )

    @Test
    fun `конфигурация totals детерминирована, переживает round-trip и соответствует схеме`() {
        val config = config()
        val json = TotalsPoissonStrategyConfigJson.encode(config)
        assertEquals(json, TotalsPoissonStrategyConfigJson.encode(config))
        val decoded = TotalsPoissonStrategyConfigJson.decode(json)
        assertEquals(config, decoded)
        assertEquals(json, TotalsPoissonStrategyConfigJson.encode(decoded))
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
    fun `кодек totals отклоняет недостающие лишние поля и невалидные значения`() {
        val json = TotalsPoissonStrategyConfigJson.encode(config())
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(json.replace("\"min_edge\": \"0.05\",", ""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(
                json.replace("\"schema_version\"", "\"extra\": \"x\",\n  \"schema_version\""),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(json.replace("\"params\": {", "\"extra\": \"x\",\n  \"params\": {"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(json.replace("strategy-config-v1", "v2"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(json.replace("totals-poisson-ou25", "baseline-elo-form"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(json.replace("\"smoothing_matches\": \"5\"", "\"smoothing_matches\": \"0\""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(json.replace("\"window_matches\": 10", "\"window_matches\": 0"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TotalsPoissonStrategyConfigJson.decode(json.replace("\"window_matches\": 10", "\"window_matches\": \"abc\""))
        }
    }

    @Test
    fun `диспетчер выбирает кодек по имени стратегии и отклоняет неизвестную`() {
        val baseline = BaselineStrategyConfig(
            accountId = AccountId("acc-1"),
            descriptor = StrategyDescriptor("baseline-elo-form", "v-base", producesEvidence = true),
            params = BaselineStrategyParams(
                eloInitialRating = BigDecimal("1500"),
                eloKFactor = BigDecimal("20"),
                eloHomeAdvantage = BigDecimal("60"),
                formWindow = 5,
                formWeight = BigDecimal("50"),
                restDaysCap = 7,
                restWeight = BigDecimal("10"),
                drawProbability = BigDecimal("0.25"),
                minEdge = BigDecimal("0.02"),
                quoteBookmaker = BookmakerId("MARKET_AVG"),
            ),
        )
        val baselineJson = StrategyConfigJson.encode(baseline)
        assertEquals(baseline, StrategyConfigJson.decode(baselineJson))
        assertEquals(baselineJson, BaselineStrategyConfigJson.encode(baseline))

        val totals = config()
        val totalsJson = StrategyConfigJson.encode(totals)
        assertEquals(totals, StrategyConfigJson.decode(totalsJson))
        assertEquals(totalsJson, TotalsPoissonStrategyConfigJson.encode(totals))

        assertThrows(IllegalArgumentException::class.java) {
            StrategyConfigJson.decode(totalsJson.replace("totals-poisson-ou25", "unknown-strategy"))
        }
    }
}

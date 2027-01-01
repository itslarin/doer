package com.example.doer.strategy.basketball.internal.adapter.outbound.json

import com.example.doer.strategy.basketball.BasketballStrategyConfig

import com.example.doer.shared.BookmakerId
import tools.jackson.databind.json.JsonMapper

/**
 * JSON-кодек `basketball-strategy-config-v1` (`REQ-STRATEGY-014`,
 * `openspec/schemas/basketball-strategy-config.schema.json`): только явные поля, без
 * дефолтов и без `produces_evidence`.
 */
object BasketballStrategyConfigJson {
    private val mapper = JsonMapper()

    fun encode(config: BasketballStrategyConfig): String {
        require(config.params.isEmpty()) {
            "в basketball-strategy-config-v1 для ${config.name} params должны быть пустыми"
        }
        val root = linkedMapOf(
            "descriptor" to linkedMapOf(
                "name" to config.name,
                "version" to config.version,
            ),
            "quote_bookmaker" to config.quoteBookmaker.value,
            "params" to emptyMap<String, String>(),
        )
        return mapper.writeValueAsString(root)
    }

    @Suppress("UNCHECKED_CAST")
    fun decode(json: String): BasketballStrategyConfig {
        val root = try {
            mapper.readValue(json, Map::class.java) as Map<String, Any?>
        } catch (error: RuntimeException) {
            throw IllegalArgumentException("невалидный JSON BasketballStrategyConfig: ${error.message}", error)
        }
        requireExactKeys(root, setOf("descriptor", "quote_bookmaker", "params"), "BasketballStrategyConfig")
        val descriptor = requireObject(root["descriptor"], "descriptor")
        requireExactKeys(descriptor, setOf("name", "version"), "descriptor")
        val name = requireString(descriptor["name"], "descriptor.name")
        require(name == BasketballStrategyConfig.STUB_NAME) {
            "неизвестная баскетбольная стратегия: $name"
        }
        val version = requireString(descriptor["version"], "descriptor.version")
        val quoteBookmaker = requireString(root["quote_bookmaker"], "quote_bookmaker")
        val params = requireObject(root["params"], "params")
        require(params.isEmpty()) { "для $name params должны быть пустым объектом" }
        return BasketballStrategyConfig(
            name = name,
            version = version,
            quoteBookmaker = BookmakerId(quoteBookmaker),
            params = emptyMap(),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun requireObject(value: Any?, field: String): Map<String, Any?> {
        require(value is Map<*, *>) { "поле $field должно быть объектом" }
        return value as Map<String, Any?>
    }

    private fun requireExactKeys(value: Map<String, Any?>, keys: Set<String>, field: String) {
        require(value.keys == keys) {
            "поле $field должно содержать ровно $keys, получено ${value.keys}"
        }
    }

    private fun requireString(value: Any?, field: String): String {
        require(value is String && value.isNotBlank()) { "поле $field должно быть непустой строкой" }
        return value
    }
}

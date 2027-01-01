package com.example.doer.strategy.basketball.internal.adapter.outbound.json

import com.example.doer.strategy.basketball.BasketballTotalsPaceConfig

import tools.jackson.databind.json.JsonMapper
import java.math.BigDecimal

/** JSON-кодек `basketball-totals-strategy-config-v1` (`REQ-STRATEGY-017`). */
object BasketballTotalsPaceConfigJson {
    private val mapper = JsonMapper()
    private val PARAM_KEYS = setOf(
        "window_matches",
        "shrinkage_matches",
        "home_factor",
        "sigma",
        "min_edge",
        "min_consensus_bookmakers",
    )

    fun encode(config: BasketballTotalsPaceConfig): String {
        val root = linkedMapOf(
            "descriptor" to linkedMapOf(
                "name" to config.name,
                "version" to config.version,
            ),
            "params" to linkedMapOf(
                "window_matches" to config.windowMatches,
                "shrinkage_matches" to config.shrinkageMatches,
                "home_factor" to config.homeFactor.toPlainString(),
                "sigma" to config.sigma.toPlainString(),
                "min_edge" to config.minEdge.toPlainString(),
                "min_consensus_bookmakers" to config.minConsensusBookmakers,
            ),
        )
        return mapper.writeValueAsString(root)
    }

    @Suppress("UNCHECKED_CAST")
    fun decode(json: String): BasketballTotalsPaceConfig {
        val root = try {
            mapper.readValue(json, Map::class.java) as Map<String, Any?>
        } catch (error: RuntimeException) {
            throw IllegalArgumentException("невалидный JSON BasketballTotalsPaceConfig: ${error.message}", error)
        }
        requireExactKeys(root, setOf("descriptor", "params"), "BasketballTotalsPaceConfig")
        val descriptor = requireObject(root["descriptor"], "descriptor")
        requireExactKeys(descriptor, setOf("name", "version"), "descriptor")
        val name = requireString(descriptor["name"], "descriptor.name")
        require(name == BasketballTotalsPaceConfig.NAME) {
            "неизвестная баскетбольная стратегия: $name"
        }
        val version = requireString(descriptor["version"], "descriptor.version")
        val params = requireObject(root["params"], "params")
        require(params.keys == PARAM_KEYS) {
            "params должны содержать ровно $PARAM_KEYS, получено ${params.keys}"
        }
        return BasketballTotalsPaceConfig(
            version = version,
            windowMatches = requireInt(params["window_matches"], "window_matches"),
            shrinkageMatches = requireInt(params["shrinkage_matches"], "shrinkage_matches"),
            homeFactor = requireDecimal(params["home_factor"], "home_factor"),
            sigma = requireDecimal(params["sigma"], "sigma"),
            minEdge = requireDecimal(params["min_edge"], "min_edge"),
            minConsensusBookmakers = requireInt(params["min_consensus_bookmakers"], "min_consensus_bookmakers"),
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

    private fun requireInt(value: Any?, field: String): Int {
        require(value is Number && value.toDouble() == value.toLong().toDouble()) {
            "поле $field должно быть целым числом"
        }
        return value.toInt()
    }

    private fun requireDecimal(value: Any?, field: String): BigDecimal {
        val text = requireString(value, field)
        return runCatching { BigDecimal(text) }.getOrElse {
            throw IllegalArgumentException("поле $field должно быть decimal-строкой: $text")
        }
    }
}

package com.example.doer.strategy.basketball

import com.example.doer.strategy.basketball.internal.adapter.outbound.json.BasketballStrategyConfigJson
import com.example.doer.strategy.basketball.internal.adapter.outbound.json.BasketballTotalsPaceConfigJson

import tools.jackson.databind.json.JsonMapper

/** Диспетчеризация конфигурации баскетбольной стратегии по `descriptor.name`. */
object BasketballStrategyConfigs {
    private val mapper = JsonMapper()

    @Suppress("UNCHECKED_CAST")
    fun decode(json: String): BasketballStrategySpec {
        val root = try {
            mapper.readValue(json, Map::class.java) as Map<String, Any?>
        } catch (error: RuntimeException) {
            throw IllegalArgumentException("невалидный JSON конфигурации стратегии: ${error.message}", error)
        }
        val descriptor = root["descriptor"] as? Map<*, *>
            ?: throw IllegalArgumentException("конфигурация стратегии без descriptor")
        val name = descriptor["name"] as? String
            ?: throw IllegalArgumentException("descriptor.name должен быть строкой")
        return when (name) {
            BasketballStrategyConfig.STUB_NAME -> BasketballStrategyConfigJson.decode(json)
            BasketballTotalsPaceConfig.NAME -> BasketballTotalsPaceConfigJson.decode(json)
            else -> throw IllegalArgumentException("неизвестная баскетбольная стратегия: $name")
        }
    }

    fun encode(spec: BasketballStrategySpec): String = when (spec) {
        is BasketballStrategyConfig -> BasketballStrategyConfigJson.encode(spec)
        is BasketballTotalsPaceConfig -> BasketballTotalsPaceConfigJson.encode(spec)
    }
}

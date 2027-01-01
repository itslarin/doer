package com.example.doer.strategy.soccer

import com.example.doer.strategy.soccer.internal.adapter.outbound.json.BaselineStrategyConfigJson
import com.example.doer.strategy.soccer.internal.adapter.outbound.json.TotalsPoissonStrategyConfigJson

import com.example.doer.strategy.internal.jsonStr
import com.example.doer.strategy.internal.jsonObj

import com.example.doer.strategy.internal.StrategyJson

/**
 * Диспетчер конфигураций `strategy-config-v1` по `descriptor.name`
 * (`REQ-STRATEGY-012`, `ADR-0030`): неизвестная стратегия отклоняется до
 * загрузки архива.
 */
object StrategyConfigJson {
    fun decode(json: String): StrategyConfig {
        val root = StrategyJson.parseObject(json)
        val name = root.jsonObj("descriptor").jsonStr("name")
        return when (name) {
            BaselineStrategyConfig.BASELINE_NAME -> BaselineStrategyConfigJson.decode(json)
            TotalsPoissonStrategyConfig.TOTALS_NAME -> TotalsPoissonStrategyConfigJson.decode(json)
            else -> throw IllegalArgumentException("неизвестная стратегия: $name")
        }
    }

    fun encode(config: StrategyConfig): String = when (config) {
        is BaselineStrategyConfig -> BaselineStrategyConfigJson.encode(config)
        is TotalsPoissonStrategyConfig -> TotalsPoissonStrategyConfigJson.encode(config)
    }
}

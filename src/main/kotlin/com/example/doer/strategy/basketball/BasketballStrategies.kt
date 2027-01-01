package com.example.doer.strategy.basketball

import com.example.doer.strategy.basketball.internal.application.BasketballTotalsPaceStrategy
import com.example.doer.strategy.basketball.internal.application.StubBasketballStrategy

/**
 * Публичная фабрика баскетбольных стратегий (`ADR-0047`, `ADR-0050`).
 * Реализации — в `strategy.basketball.internal.application`.
 */
object BasketballStrategies {
    fun create(
        config: BasketballStrategySpec,
        featureSourceFor: (BasketballTotalsPaceConfig) -> BasketballFeatureSource,
    ): BasketballStrategyPort = when (config) {
        is BasketballStrategyConfig -> StubBasketballStrategy(config)
        is BasketballTotalsPaceConfig -> BasketballTotalsPaceStrategy(featureSourceFor(config), config)
    }
}

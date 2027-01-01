package com.example.doer.strategy.soccer

import com.example.doer.strategy.StrategyPort
import com.example.doer.strategy.soccer.internal.application.BaselineStrategy
import com.example.doer.strategy.soccer.internal.application.TotalsPoissonStrategy

/**
 * Публичная фабрика футбольных стратегий (`ADR-0030`, `ADR-0051`).
 * Реализации — в `strategy.soccer.internal.application`.
 */
object SoccerStrategies {
    fun create(
        config: StrategyConfig,
        baselineFeatures: (BaselineStrategyParams) -> FeatureSource,
        totalsFeatures: (TotalsPoissonStrategyParams) -> TotalsFeatureSource,
    ): StrategyPort = when (config) {
        is BaselineStrategyConfig -> BaselineStrategy(baselineFeatures(config.params), config)
        is TotalsPoissonStrategyConfig -> TotalsPoissonStrategy(totalsFeatures(config.params), config)
    }
}

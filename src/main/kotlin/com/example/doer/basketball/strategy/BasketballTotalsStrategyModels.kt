package com.example.doer.basketball.strategy

import com.example.doer.shared.BookmakerId
import java.math.BigDecimal

/**
 * Явная конфигурация `basketball-totals-pace-ou`
 * (`basketball-totals-strategy-config-v1`, `REQ-BASKETBALL-STRATEGY-005`,
 * `openspec/schemas/basketball-totals-strategy-config.schema.json`): без дефолтов и
 * `produces_evidence`.
 */
data class BasketballTotalsPaceConfig(
    override val version: String,
    val windowMatches: Int,
    val shrinkageMatches: Int,
    val homeFactor: BigDecimal,
    val sigma: BigDecimal,
    val minEdge: BigDecimal,
    val minConsensusBookmakers: Int,
) : BasketballStrategySpec {
    override val name: String get() = NAME

    init {
        require(version.isNotBlank()) { "descriptor.version не может быть пустой" }
        require(windowMatches >= 1) { "window_matches должен быть >= 1" }
        require(shrinkageMatches >= 0) { "shrinkage_matches не может быть отрицательным" }
        require(homeFactor > BigDecimal.ZERO) { "home_factor должен быть > 0" }
        require(sigma > BigDecimal.ZERO) { "sigma должна быть > 0" }
        require(minEdge >= BigDecimal.ZERO && minEdge < BigDecimal.ONE) {
            "min_edge должен быть в [0,1)"
        }
        require(minConsensusBookmakers >= 1) { "min_consensus_bookmakers должен быть >= 1" }
    }

    companion object {
        const val NAME = "basketball-totals-pace-ou"
        const val SCHEMA_VERSION = "basketball-totals-strategy-config-v1"
        val CONSENSUS_SOURCE: BookmakerId = BookmakerId("MARKET_AVG")
    }
}

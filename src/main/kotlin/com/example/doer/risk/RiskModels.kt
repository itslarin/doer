package com.example.doer.risk

import com.example.doer.ledger.PortfolioSnapshot
import com.example.doer.shared.AccountId
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.MarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId
import java.math.BigDecimal

/**
 * Контракт `RiskConstitution` (REQ-RISK-001, ADR-0027, openspec/schemas/risk-constitution.schema.json).
 * Только количественные потолки и множества допустимых площадок/рынков; значения —
 * параметры cold-конфигурации (`Q-0014`), в коде не зашиваются.
 */
data class RiskConstitution(
    val accountId: AccountId,
    val version: String,
    val maxStakeFractionOfAvailable: BigDecimal,
    val maxEventExposureFraction: BigDecimal,
    val maxDrawdownFraction: BigDecimal,
    val maxConcurrentOrders: Int,
    val allowedVenues: Set<VenueId>,
    val allowedMarkets: Set<MarketKey>,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(version.isNotBlank()) { "version не может быть пустой" }
        require(maxStakeFractionOfAvailable > BigDecimal.ZERO && maxStakeFractionOfAvailable <= BigDecimal.ONE) {
            "maxStakeFractionOfAvailable должен быть в (0,1]"
        }
        require(maxEventExposureFraction >= BigDecimal.ZERO && maxEventExposureFraction <= BigDecimal.ONE) {
            "maxEventExposureFraction должен быть в [0,1]"
        }
        require(maxDrawdownFraction >= BigDecimal.ZERO && maxDrawdownFraction <= BigDecimal.ONE) {
            "maxDrawdownFraction должен быть в [0,1]"
        }
        require(maxConcurrentOrders >= 1) { "maxConcurrentOrders должен быть ≥ 1" }
        require(allowedVenues.isNotEmpty()) { "allowedVenues не может быть пустым" }
        require(allowedVenues.all { it.value.isNotBlank() }) { "allowedVenues содержит пустую площадку" }
        require(allowedMarkets.isNotEmpty()) { "allowedMarkets не может быть пустым" }
    }
}

/**
 * Проекции счёта для единого risk-контроля (REQ-RISK-002, ADR-0027).
 * Строится в транзакции под локом якоря из данных только этого счёта.
 */
data class RiskContext(
    val accountId: AccountId,
    /** Единый пул счёта: Bankroll − суммарный Reserved (ADR-0025). */
    val available: Money,
    val portfolio: PortfolioSnapshot,
    val exposureByFixture: Map<FixtureId, Exposure> = emptyMap(),
    val openOrders: Int = 0,
) {
    init {
        require(openOrders >= 0) { "openOrders не может быть отрицательным" }
    }
}

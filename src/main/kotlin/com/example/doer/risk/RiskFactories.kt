package com.example.doer.risk

import com.example.doer.risk.internal.application.AccountRiskControl
import com.example.doer.risk.internal.application.MinimalRiskControl
import com.example.doer.shared.ClockPort
import java.math.BigDecimal

/**
 * Публичные фабрики risk-контроля (ADR-0027). Реализации — в `risk.internal.application`.
 */
fun minimalRiskControl(
    version: String = "minimal-v1",
    maxStakeFractionOfAvailable: BigDecimal = BigDecimal("0.05"),
): RiskPort = MinimalRiskControl(version, maxStakeFractionOfAvailable)

fun accountRiskControl(
    conventions: RiskConstitutionStore,
    clock: ClockPort,
): RiskPort = AccountRiskControl(conventions, clock)

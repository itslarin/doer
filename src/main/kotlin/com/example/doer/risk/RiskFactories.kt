package com.example.doer.risk

import com.example.doer.risk.internal.application.AccountRiskGate
import com.example.doer.risk.internal.application.MinimalRiskGate
import com.example.doer.shared.ClockPort
import java.math.BigDecimal

/**
 * Публичные фабрики risk-гейта (ADR-0027). Реализации — в `risk.internal.application`.
 */
fun minimalRiskGate(
    version: String = "minimal-v1",
    maxStakeFractionOfAvailable: BigDecimal = BigDecimal("0.05"),
): RiskPort = MinimalRiskGate(version, maxStakeFractionOfAvailable)

fun accountRiskGate(
    conventions: RiskConstitutionStore,
    clock: ClockPort,
): RiskPort = AccountRiskGate(conventions, clock)

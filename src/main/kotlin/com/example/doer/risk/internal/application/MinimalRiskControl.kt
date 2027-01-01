package com.example.doer.risk.internal.application

import com.example.doer.risk.RiskPort
import com.example.doer.risk.RiskContext

import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.Money
import com.example.doer.shared.RiskReject
import java.math.BigDecimal

/**
 * Минимальная конституция тонкого скелета (ADR-0027): единый количественный risk-контроль
 * для всех режимов (ADR-0001). Проверяет положительность ставки, допустимость
 * коэффициента, потолок ставки от `available` и достаточность `available` счёта.
 *
 * Заглушка скелета: окончательная per-account конституция — `AccountRiskControl`
 * (REQ-RISK-001/002, ADR-0027); используется в тестах/валидации до перевода.
 */
class MinimalRiskControl(
    private val version: String = "minimal-v1",
    private val maxStakeFractionOfAvailable: BigDecimal = BigDecimal("0.05"),
) : RiskPort {
    init {
        require(version.isNotBlank()) { "версия конституции обязательна" }
        require(maxStakeFractionOfAvailable > BigDecimal.ZERO) { "потолок ставки должен быть положительным" }
        require(maxStakeFractionOfAvailable <= BigDecimal.ONE) { "потолок ставки не может превышать available" }
    }

    override fun constitutionVersion(accountId: AccountId): String = version

    override fun decide(
        intent: BundleIntent,
        context: RiskContext,
    ): BundleDecision {
        require(context.accountId == intent.accountId) {
            "RiskContext счёта ${context.accountId.value} не подходит для намерения счёта ${intent.accountId.value}"
        }
        if (intent.legs.any { !it.stake.isPositive }) {
            return BundleDecision.Rejected(RiskReject.STAKE_CAP, "ставка должна быть положительной")
        }
        intent.legs.firstOrNull { it.minOdds <= BigDecimal.ONE }?.let { leg ->
            return BundleDecision.Rejected(
                RiskReject.MIN_ODDS_UNMET,
                "minOdds должен быть > 1.0: ${leg.minOdds}",
            )
        }
        val totalStake = intent.legs.fold(Money.ZERO) { acc, leg -> acc + leg.stake }
        if (totalStake > context.available) {
            return BundleDecision.Rejected(
                RiskReject.INSUFFICIENT_AVAILABLE,
                "ставка ${totalStake.units.toPlainString()} больше available " +
                    context.available.units.toPlainString(),
            )
        }
        val cap = Money(context.available.units.multiply(maxStakeFractionOfAvailable))
        if (totalStake > cap) {
            return BundleDecision.Rejected(
                RiskReject.STAKE_CAP,
                "ставка ${totalStake.units.toPlainString()} больше потолка ${cap.units.toPlainString()}",
            )
        }
        return BundleDecision.Accepted(intent)
    }
}

package com.example.doer.risk

import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.Money
import com.example.doer.shared.RiskReject
import com.example.doer.shared.VenueId
import java.math.BigDecimal

/**
 * Минимальная конституция тонкого скелета (ADR-0015): единый количественный гейт
 * для всех режимов (ADR-0001). Проверяет положительность ставки, допустимость
 * площадки, потолок ставки от `available` и достаточность `available` счёта.
 *
 * Числа — параметры скелета, а не значения конституции счёта: окончательные лимиты
 * ждут Q-0014 и холодной конфигурации. Версия конституции одинакова для счетов
 * скелета; per-account конфигурация и сертификат — зона Gate 1 CAP-RISK.
 */
class MinimalRiskGate(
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
        available: Map<VenueId, Money>,
    ): BundleDecision {
        val venueIds = intent.legs.map { it.venueId }.distinct()
        venueIds.firstOrNull { it !in available }?.let { venue ->
            return BundleDecision.Rejected(
                RiskReject.VENUE_NOT_ALLOWED,
                "площадка $venue не задана в available счёта ${intent.accountId.value}",
            )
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
        val totalAvailable = venueIds.fold(Money.ZERO) { acc, venue -> acc + available.getValue(venue) }
        if (totalStake > totalAvailable) {
            return BundleDecision.Rejected(
                RiskReject.INSUFFICIENT_AVAILABLE,
                "ставка $totalStake больше available $totalAvailable",
            )
        }
        val cap = Money(totalAvailable.units.multiply(maxStakeFractionOfAvailable))
        if (totalStake > cap) {
            return BundleDecision.Rejected(
                RiskReject.STAKE_CAP,
                "ставка $totalStake больше потолка $cap",
            )
        }
        return BundleDecision.Accepted(intent)
    }
}

package com.example.doer.risk.internal.application

import com.example.doer.risk.RiskConstitutionStore
import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.RiskPort
import com.example.doer.risk.RiskContext
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.ClockPort
import com.example.doer.shared.Money
import com.example.doer.shared.RiskReject
import java.math.BigDecimal

/**
 * Единый risk-контроль счёта поверх его `RiskConstitution` (REQ-RISK-001/002, ADR-0027).
 * Чистые проверки без побочных эффектов: все данные — в [RiskContext] и активной
 * конституции счёта на момент [ClockPort.now]; конституции другого счёта не видны.
 *
 * Порядок проверок: конституция → ставка/коэффициент → площадки/рынки → число
 * открытых ордеров → просадка → достаточность Available → потолок ставки от
 * Available → экспозиция события (`Exposure.gross`, `Q-0015`).
 */
class AccountRiskControl(
    private val conventions: RiskConstitutionStore,
    private val clock: ClockPort,
) : RiskPort {

    override fun constitutionVersion(accountId: AccountId): String =
        activeConstitution(accountId)?.version ?: ""

    override fun decide(intent: BundleIntent, context: RiskContext): BundleDecision {
        require(context.accountId == intent.accountId) {
            "RiskContext счёта ${context.accountId.value} не подходит для намерения счёта ${intent.accountId.value}"
        }
        val constitution = activeConstitution(intent.accountId)
            ?: return BundleDecision.Rejected(
                RiskReject.CONSTITUTION_INCOMPLETE,
                "у счёта ${intent.accountId.value} нет активной RiskConstitution",
            )

        if (intent.legs.any { !it.stake.isPositive }) {
            return BundleDecision.Rejected(RiskReject.STAKE_CAP, "ставка должна быть положительной")
        }
        intent.legs.firstOrNull { it.minOdds <= BigDecimal.ONE }?.let { leg ->
            return BundleDecision.Rejected(
                RiskReject.MIN_ODDS_UNMET,
                "minOdds должен быть > 1.0: ${leg.minOdds}",
            )
        }
        intent.legs.firstOrNull { it.venueId !in constitution.allowedVenues }?.let { leg ->
            return BundleDecision.Rejected(
                RiskReject.VENUE_NOT_ALLOWED,
                "площадка ${leg.venueId.value} не разрешена конституцией счёта ${intent.accountId.value}",
            )
        }
        intent.legs.firstOrNull { leg ->
            constitution.allowedMarkets.none { allowed -> leg.market.matchesAllowed(allowed) }
        }?.let { leg ->
            return BundleDecision.Rejected(
                RiskReject.MARKET_NOT_ALLOWED,
                "рынок ${leg.market.value} не разрешён конституцией счёта ${intent.accountId.value}",
            )
        }
        if (context.openOrders >= constitution.maxConcurrentOrders) {
            return BundleDecision.Rejected(
                RiskReject.CONCURRENT_ORDERS,
                "открытых ордеров ${context.openOrders} при лимите ${constitution.maxConcurrentOrders}",
            )
        }
        if (context.portfolio.drawdown >= constitution.maxDrawdownFraction) {
            return BundleDecision.Rejected(
                RiskReject.DRAWDOWN_CAP,
                "просадка ${context.portfolio.drawdown.toPlainString()} ≥ потолка " +
                    constitution.maxDrawdownFraction.toPlainString(),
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
        val stakeCap = context.available.units.multiply(constitution.maxStakeFractionOfAvailable)
        if (totalStake.units > stakeCap) {
            return BundleDecision.Rejected(
                RiskReject.STAKE_CAP,
                "ставка ${totalStake.units.toPlainString()} больше потолка ${stakeCap.toPlainString()}",
            )
        }
        val stakeByFixture = intent.legs.groupBy { it.fixtureId }.mapValues { (_, legs) ->
            legs.fold(BigDecimal.ZERO) { acc, leg -> acc + leg.stake.units }
        }
        val eventLimit = context.portfolio.bankroll.units.multiply(constitution.maxEventExposureFraction)
        for ((fixtureId, addedStake) in stakeByFixture) {
            val existing = context.exposureByFixture[fixtureId]?.gross ?: Money.ZERO
            if (existing.units.add(addedStake) > eventLimit) {
                return BundleDecision.Rejected(
                    RiskReject.EVENT_EXPOSURE,
                    "экспозиция события ${fixtureId.value} ${existing.units.add(addedStake).toPlainString()} " +
                        "превышает потолок $eventLimit",
                )
            }
        }
        return BundleDecision.Accepted(intent)
    }

    private fun activeConstitution(accountId: AccountId): RiskConstitution? =
        conventions.activeAt(accountId, clock.now())
}

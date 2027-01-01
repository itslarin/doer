package com.example.doer.exec.internal.application

import com.example.doer.exec.ReservationDecision
import com.example.doer.ledger.LedgerPort
import com.example.doer.risk.RiskContext
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountStatus
import com.example.doer.shared.AccountStatusReader
import com.example.doer.shared.AlwaysActiveAccountStatus
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.ClockPort
import com.example.doer.shared.OrderId
import com.example.doer.shared.RiskReject
import com.example.doer.shared.VenueLedgerEvent
/**
 * Реализация CAP-EXEC check-and-reserve `Available` (ADR-0025, Q-0022).
 * Публичный фасад — `com.example.doer.exec.OrderReservationService`.
 */
class OrderReservationServiceImpl(
    private val ledger: LedgerPort,
    private val risk: RiskPort,
    private val clock: ClockPort,
    private val accountStatuses: AccountStatusReader = AlwaysActiveAccountStatus,
) {
    fun checkAndReserve(bundle: BundleIntent, orderId: OrderId): ReservationDecision {
        require(bundle.legs.size == 1) {
            "MVP-0: check-and-reserve поддерживает только ставку с одним исходом (одна нога)"
        }
        val leg = bundle.legs.single()
        return ledger.inAccountTransaction(bundle.accountId) { transaction ->
            if (accountStatuses.statusAt(bundle.accountId, clock.now()) == AccountStatus.STOPPED) {
                return@inAccountTransaction ReservationDecision.Rejected(
                    RiskReject.ACCOUNT_STOPPED,
                    "счёт ${bundle.accountId.value} остановлен",
                )
            }
            val available = transaction.available(leg.venueId)
            val context = RiskContext(
                accountId = bundle.accountId,
                available = available,
                portfolio = transaction.portfolio(),
                exposureByFixture = bundle.legs.map { it.fixtureId }.distinct()
                    .associateWith { transaction.exposure(it) },
                openOrders = transaction.openOrders().size,
            )
            when (val decision = risk.decide(bundle, context)) {
                is BundleDecision.Rejected ->
                    ReservationDecision.Rejected(decision.code, decision.detail)
                is BundleDecision.Accepted -> {
                    if (leg.stake > available) {
                        ReservationDecision.Rejected(
                            RiskReject.INSUFFICIENT_AVAILABLE,
                            "ставка ${leg.stake.units} больше available ${available.units} счёта ${bundle.accountId.value}",
                        )
                    } else {
                        transaction.append(
                            VenueLedgerEvent.FundsReserved(
                                occurredAt = clock.now(),
                                accountId = bundle.accountId,
                                venueId = leg.venueId,
                                orderId = orderId,
                                amount = leg.stake,
                            ),
                        )
                        ReservationDecision.Reserved(orderId, bundle, leg.stake)
                    }
                }
            }
        }
    }
}

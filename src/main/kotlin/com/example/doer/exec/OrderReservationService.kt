package com.example.doer.exec

import com.example.doer.exec.internal.application.OrderReservationServiceImpl
import com.example.doer.ledger.LedgerPort
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountStatusReader
import com.example.doer.shared.AlwaysActiveAccountStatus
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.ClockPort
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.RiskReject

sealed interface ReservationDecision {
    data class Reserved(
        val orderId: OrderId,
        val bundle: BundleIntent,
        val amount: Money,
    ) : ReservationDecision

    data class Rejected(
        val code: RiskReject,
        val detail: String? = null,
    ) : ReservationDecision
}

/**
 * Публичный API CAP-EXEC: check-and-reserve `Available` (ADR-0025, Q-0022).
 * Реализация — в `exec.internal.application`.
 */
class OrderReservationService(
    ledger: LedgerPort,
    risk: RiskPort,
    clock: ClockPort,
    accountStatuses: AccountStatusReader = AlwaysActiveAccountStatus,
) {
    private val delegate = OrderReservationServiceImpl(ledger, risk, clock, accountStatuses)

    fun checkAndReserve(bundle: BundleIntent, orderId: OrderId): ReservationDecision =
        delegate.checkAndReserve(bundle, orderId)
}

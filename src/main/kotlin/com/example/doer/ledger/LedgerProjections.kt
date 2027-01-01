package com.example.doer.ledger

import com.example.doer.ledger.internal.domain.LedgerFold
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import java.math.BigDecimal

/**
 * Публичный доступ к проекциям свёртки Ledger для других модулей (`ADR-0028`):
 * отчёт счёта считает банкролл и просадку по тем же правилам `LedgerFold`, не
 * обращаясь к внутренним типам модуля `ledger`.
 */
object LedgerProjections {
    fun bankroll(events: Iterable<LedgerEvent>): Money = LedgerFold.fold(events).bankroll()

    fun drawdown(events: Iterable<LedgerEvent>): BigDecimal =
        LedgerFold.fold(events).portfolio().drawdown
}

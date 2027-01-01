package com.example.doer.ledger

import com.example.doer.ledger.internal.adapter.outbound.memory.InMemoryLedger

/**
 * Публичная фабрика ledger для paper/replay-прогонов (`ADR-0030`).
 * Реализация in-memory адаптера — в `ledger.internal`.
 */
fun inMemoryLedger(): LedgerPort = InMemoryLedger()

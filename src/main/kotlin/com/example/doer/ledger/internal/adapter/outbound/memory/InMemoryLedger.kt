package com.example.doer.ledger.internal.adapter.outbound.memory

import com.example.doer.ledger.LedgerPort
import com.example.doer.ledger.OpenOrder
import com.example.doer.ledger.PortfolioSnapshot
import com.example.doer.ledger.LedgerTransaction

import com.example.doer.ledger.internal.domain.LedgerFold
import com.example.doer.ledger.internal.domain.LedgerState
import com.example.doer.shared.AccountId
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId

/**
 * In-memory ledger для воспроизводимого paper/replay-прогона архива
 * (`ADR-0030`): та же свёртка `LedgerFold`, без БД. Не для live-сборки.
 * Свёртка состояния кэшируется на счёт и сбрасывается при `append`.
 */
class InMemoryLedger : LedgerPort {
    private val streams = LinkedHashMap<AccountId, MutableList<LedgerEvent>>()
    private val states = HashMap<AccountId, LedgerState>()

    @Synchronized
    override fun append(event: LedgerEvent) {
        streams.getOrPut(event.accountId) { mutableListOf() } += event
        states.remove(event.accountId)
    }

    @Synchronized
    override fun <T> inAccountTransaction(
        accountId: AccountId,
        block: (LedgerTransaction) -> T,
    ): T {
        val state = state(accountId)
        val view = object : LedgerTransaction {
            override fun bankroll(): Money = state.bankroll()
            override fun available(venueId: VenueId): Money = state.available(venueId)
            override fun reserved(venueId: VenueId): Money = state.reserved(venueId)
            override fun exposure(fixtureId: FixtureId): Exposure = state.exposure(fixtureId)
            override fun portfolio(): PortfolioSnapshot = state.portfolio()
            override fun openOrders(): List<OpenOrder> = state.openOrders()

            override fun append(event: LedgerEvent) {
                require(event.accountId == accountId) {
                    "событие счёта ${event.accountId.value} нельзя записать в транзакцию счёта ${accountId.value}"
                }
                this@InMemoryLedger.append(event)
            }
        }
        return block(view)
    }

    override fun events(accountId: AccountId): Sequence<LedgerEvent> =
        synchronized(this) { (streams[accountId] ?: emptyList()).toList().asSequence() }

    private fun state(accountId: AccountId): LedgerState =
        states.getOrPut(accountId) {
            LedgerFold.fold(streams[accountId] ?: emptyList())
        }

    override fun bankroll(accountId: AccountId): Money = synchronized(this) {
        state(accountId).bankroll()
    }

    override fun available(accountId: AccountId, venueId: VenueId): Money = synchronized(this) {
        state(accountId).available(venueId)
    }

    override fun reserved(accountId: AccountId, venueId: VenueId): Money = synchronized(this) {
        state(accountId).reserved(venueId)
    }

    override fun exposure(accountId: AccountId, fixtureId: FixtureId): Exposure = synchronized(this) {
        state(accountId).exposure(fixtureId)
    }

    override fun portfolio(accountId: AccountId): PortfolioSnapshot = synchronized(this) {
        state(accountId).portfolio()
    }
}

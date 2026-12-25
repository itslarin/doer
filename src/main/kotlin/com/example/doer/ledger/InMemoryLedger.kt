package com.example.doer.ledger

import com.example.doer.ledger.domain.LedgerFold
import com.example.doer.shared.AccountId
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId

/**
 * In-memory ledger для воспроизводимого paper/replay-прогона архива
 * (`ADR-0030`): та же свёртка `LedgerFold`, без БД. Не для live-сборки.
 */
class InMemoryLedger : LedgerPort {
    private val streams = LinkedHashMap<AccountId, MutableList<LedgerEvent>>()

    @Synchronized
    override fun append(event: LedgerEvent) {
        streams.getOrPut(event.accountId) { mutableListOf() } += event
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

    private fun state(accountId: AccountId) = LedgerFold.fold(events(accountId).toList())

    override fun bankroll(accountId: AccountId): Money = state(accountId).bankroll()

    override fun available(accountId: AccountId, venueId: VenueId): Money =
        state(accountId).available(venueId)

    override fun reserved(accountId: AccountId, venueId: VenueId): Money =
        state(accountId).reserved(venueId)

    override fun exposure(accountId: AccountId, fixtureId: FixtureId): Exposure =
        state(accountId).exposure(fixtureId)

    override fun portfolio(accountId: AccountId): PortfolioSnapshot = state(accountId).portfolio()
}

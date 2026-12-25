package com.example.doer.ledger

import com.example.doer.ledger.domain.LedgerFold
import com.example.doer.shared.AccountId
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId

/** In-memory ledger для unit-тестов тонкого скелета (та же свёртка `LedgerFold`). */
class InMemoryLedgerPort : LedgerPort {
    private val streams = LinkedHashMap<AccountId, MutableList<LedgerEvent>>()

    override fun append(event: LedgerEvent) {
        streams.getOrPut(event.accountId) { mutableListOf() } += event
    }

    override fun events(accountId: AccountId): Sequence<LedgerEvent> =
        (streams[accountId] ?: emptyList()).asSequence()

    private fun state(accountId: AccountId) = LedgerFold.fold(events(accountId).toList())

    override fun bankroll(accountId: AccountId): Money = state(accountId).bankroll()

    override fun available(accountId: AccountId, venueId: VenueId): Money =
        state(accountId).available(venueId)

    override fun reserved(accountId: AccountId, venueId: VenueId): Money =
        state(accountId).reserved(venueId)

    override fun exposure(accountId: AccountId, fixtureId: FixtureId): Exposure =
        state(accountId).exposure(fixtureId)

    override fun portfolio(accountId: AccountId): PortfolioSnapshot =
        state(accountId).portfolio()
}

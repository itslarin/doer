package com.example.doer.basketball.validate

import com.example.doer.basketball.domain.BasketballBetOutcome
import com.example.doer.basketball.domain.BasketballMarketKey
import com.example.doer.basketball.domain.BasketballSettlement
import com.example.doer.basketball.feed.BasketballFeedStore
import com.example.doer.basketball.feed.BasketballQuote
import com.example.doer.basketball.strategy.BasketballStrategyPort
import com.example.doer.exec.OrderReservationService
import com.example.doer.exec.ReservationDecision
import com.example.doer.exec.VenuePort
import com.example.doer.ledger.LedgerPort
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.BundleId
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Ids
import com.example.doer.shared.LegIntent
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.OrderRequest
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.VenueLedgerEvent
import com.example.doer.staking.StakingContext
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/**
 * Paper-replay баскетбольного среза `MVP-0b` (`REQ-BASKETBALL-VALIDATE-002`):
 * идёт тем же денежным путём, что и футбольный (`StakingPolicy` → единый
 * `RiskPort`/`AccountRiskGate` → `OrderReservationService` → paper-площадка →
 * `LedgerPort`), но со своими спортивными ключами/расчётом. Решение — на
 * `kickoff` по PIT-закрытию, расчёт — на `kickoff + settlementOffsetHours`.
 */
class BasketballReplayRunner(
    private val store: BasketballFeedStore,
    private val strategy: BasketballStrategyPort,
    private val stakingPolicies: StakingPolicyRegistry,
    private val risk: RiskPort,
    private val venue: VenuePort,
    private val ledger: LedgerPort,
    private val clock: ReplayClock,
    private val accountId: AccountId,
    private val quoteBookmaker: BookmakerId,
    private val settlementOffsetHours: Int,
) {
    init {
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
    }

    private sealed interface Step {
        val at: Instant
        val fixtureId: FixtureId
        val kindOrder: Int

        data class Decide(override val at: Instant, override val fixtureId: FixtureId) : Step {
            override val kindOrder: Int = 0
        }

        data class Settle(override val at: Instant, override val fixtureId: FixtureId) : Step {
            override val kindOrder: Int = 1
        }
    }

    private data class Ticket(
        val orderId: OrderId,
        val fixtureId: FixtureId,
        val season: String,
        val market: BasketballMarketKey,
        val selection: com.example.doer.shared.Selection,
        val bookmakerId: BookmakerId,
        val stake: Money,
        val odds: BigDecimal,
        val placedAt: Instant,
        var outcome: BasketballBetOutcome = BasketballBetOutcome.PENDING,
        var payout: Money = Money.ZERO,
        var profit: Money = Money.ZERO,
        val strategyProbability: BigDecimal? = null,
    )

    private val reservations = OrderReservationService(ledger, risk, clock)

    fun replay(seasons: List<String>): BasketballReplayResult {
        require(seasons.isNotEmpty() && seasons.all { it.isNotBlank() }) { "seasons не может быть пустым" }
        val openingBankroll = ledger.bankroll(accountId)
        val fixtures = store.fixtures(seasons.toSet())
        val steps = fixtures.flatMap { fixture ->
            listOf(
                Step.Decide(fixture.kickoff, fixture.fixtureId),
                Step.Settle(
                    fixture.kickoff.plusSeconds(settlementOffsetHours.toLong() * 3600L),
                    fixture.fixtureId,
                ),
            )
        }.sortedWith(compareBy({ it.at }, { it.fixtureId.value }, { it.kindOrder }))

        val tickets = mutableListOf<Ticket>()
        for (step in steps) {
            clock.advanceTo(step.at)
            when (step) {
                is Step.Decide -> decide(step, tickets, openingBankroll)
                is Step.Settle -> settle(step, tickets)
            }
        }
        val closingBankroll = ledger.bankroll(accountId)
        val bets = tickets.map { ticket ->
            BasketballReplayBet(
                orderId = ticket.orderId.value,
                fixtureId = ticket.fixtureId,
                season = ticket.season,
                market = ticket.market,
                selection = ticket.selection,
                bookmakerId = ticket.bookmakerId,
                stake = ticket.stake,
                odds = ticket.odds,
                placedAt = ticket.placedAt,
                outcome = ticket.outcome,
                payout = ticket.payout,
                profit = ticket.profit,
                strategyProbability = ticket.strategyProbability,
            )
        }.sortedWith(compareBy({ it.placedAt }, { it.fixtureId.value }, { it.orderId }))
        val settled = bets.filter { it.outcome != BasketballBetOutcome.PENDING }
        val turnover = settled.fold(Money.ZERO) { acc, bet -> acc + bet.stake }
        val pnl = settled.fold(Money.ZERO) { acc, bet -> acc + bet.profit }
        val roi = if (turnover.isPositive) {
            pnl.units.divide(turnover.units, ROI_SCALE, RoundingMode.HALF_UP)
        } else {
            null
        }
        val summary = BasketballReplaySummary(
            fixturesTotal = fixtures.size,
            betsPlaced = bets.size,
            betsSettled = settled.size,
            openPositions = bets.count { it.outcome == BasketballBetOutcome.PENDING },
            won = bets.count { it.outcome == BasketballBetOutcome.WON },
            lost = bets.count { it.outcome == BasketballBetOutcome.LOST },
            push = bets.count { it.outcome == BasketballBetOutcome.PUSH },
            pending = bets.count { it.outcome == BasketballBetOutcome.PENDING },
            turnover = turnover,
            pnl = pnl,
            roi = roi,
            openingBankroll = openingBankroll,
            closingBankroll = closingBankroll,
        )
        return BasketballReplayResult(summary, bets)
    }

    private fun decide(step: Step.Decide, tickets: MutableList<Ticket>, openingBankroll: Money) {
        val quotes = store.quotes(step.fixtureId, step.at)
        if (quotes.isEmpty()) return
        val assessment = strategy.assess(step.fixtureId, quotes, step.at) ?: return
        val marketQuotes = quotes.filter {
            it.bookmakerId == quoteBookmaker &&
                it.market == assessment.market &&
                !it.asOf.isAfter(step.at)
        }
        if (marketQuotes.map { it.selection }.toSet() != assessment.market.selections) return
        val quote = marketQuotes
            .filter { it.selection == assessment.selection }
            .maxByOrNull { it.asOf }
            ?: return
        val portfolio = ledger.portfolio(accountId)
        val available = ledger.available(accountId, venue.venueId)
        val context = StakingContext(
            accountId = accountId,
            available = available,
            losingStreak = portfolio.losingStreak,
            drawdown = portfolio.drawdown,
            initialBankroll = openingBankroll,
        )
        val policy = when (val resolution = stakingPolicies.resolve(accountId)) {
            is StakingPolicyResolution.Configured -> resolution.binding.policy
            StakingPolicyResolution.NotConfigured -> return
        }
        val stake = policy.size(assessment.toCommonAssessment(), context)
        if (!stake.isPositive) return

        val leg = LegIntent(
            venueId = venue.venueId,
            fixtureId = step.fixtureId,
            market = assessment.market.toMarketKey(),
            selection = assessment.selection,
            stake = stake,
            minOdds = quote.odds,
        )
        val bundle = BundleIntent(
            bundleId = BundleId(Ids.newId().toString()),
            accountId = accountId,
            legs = listOf(leg),
        )
        val orderId = OrderId(Ids.newId().toString())
        val reservation = reservations.checkAndReserve(bundle, orderId)
        if (reservation !is ReservationDecision.Reserved) return

        val handle = venue.place(OrderRequest(accountId, venue.venueId, leg, bundle.bundleId, orderId))
        val view = venue.view(handle)
        ledger.append(
            VenueLedgerEvent.OrderPlaced(
                occurredAt = step.at,
                accountId = accountId,
                venueId = venue.venueId,
                orderId = handle.orderId,
                bundleId = bundle.bundleId,
                leg = leg,
            ),
        )
        view.fills.forEachIndexed { index, fill ->
            val isFinalFullFill = view.state == com.example.doer.shared.OrderState.MATCHED && index == view.fills.lastIndex
            if (isFinalFullFill) {
                ledger.append(
                    VenueLedgerEvent.OrderFilled(
                        step.at, accountId, venue.venueId, handle.orderId, fill.amount, fill.odds,
                    ),
                )
            } else {
                ledger.append(
                    VenueLedgerEvent.OrderPartiallyFilled(
                        step.at, accountId, venue.venueId, handle.orderId, fill.amount, fill.odds,
                    ),
                )
            }
        }
        if (view.filled.isPositive) {
            val fills = view.fills
            val odds = if (fills.isEmpty()) quote.odds else fills.last().odds
            val season = store.season(step.fixtureId) ?: return
            tickets += Ticket(
                orderId = handle.orderId,
                fixtureId = step.fixtureId,
                season = season,
                market = assessment.market,
                selection = assessment.selection,
                bookmakerId = quoteBookmaker,
                stake = view.filled,
                odds = odds,
                placedAt = step.at,
                strategyProbability = assessment.fairProb,
            )
        }
        when (view.state) {
            com.example.doer.shared.OrderState.CANCELLED -> ledger.append(
                VenueLedgerEvent.OrderCancelled(step.at, accountId, venue.venueId, handle.orderId),
            )
            com.example.doer.shared.OrderState.EXPIRED -> ledger.append(
                VenueLedgerEvent.OrderExpired(step.at, accountId, venue.venueId, handle.orderId),
            )
            else -> Unit
        }
    }

    private fun settle(step: Step.Settle, tickets: MutableList<Ticket>) {
        val open = tickets.filter { it.fixtureId == step.fixtureId && it.outcome == BasketballBetOutcome.PENDING }
        if (open.isEmpty()) return
        val result = store.result(step.fixtureId, step.at, settlementOffsetHours) ?: return
        for (ticket in open) {
            val settled = BasketballSettlement.settle(
                key = ticket.market,
                selection = ticket.selection,
                result = result,
                stake = ticket.stake,
                odds = ticket.odds,
            )
            if (settled.outcome == BasketballBetOutcome.PENDING) continue
            ledger.append(
                VenueLedgerEvent.PositionSettled(
                    occurredAt = step.at,
                    accountId = accountId,
                    venueId = venue.venueId,
                    orderId = ticket.orderId,
                    payout = settled.payout,
                    profit = settled.profit,
                ),
            )
            ticket.outcome = settled.outcome
            ticket.payout = settled.payout
            ticket.profit = settled.profit
        }
    }

    private companion object {
        const val ROI_SCALE = 6
    }
}
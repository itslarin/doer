package com.example.doer.feed.soccer.internal.application

import com.example.doer.exec.OrderReservationService
import com.example.doer.exec.ReservationDecision
import com.example.doer.exec.VenuePort
import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.feed.soccer.ClvSkeleton
import com.example.doer.feed.soccer.internal.application.HistoryPort
import com.example.doer.feed.soccer.ReplayBet
import com.example.doer.feed.soccer.ReplayReport
import com.example.doer.ledger.LedgerPort
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.BundleId
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Ids
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.soccer.MatchResult
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.OrderRequest
import com.example.doer.shared.OrderState
import com.example.doer.shared.soccer.Quote
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import com.example.doer.shared.soccer.selections
import com.example.doer.shared.VenueLedgerEvent
import com.example.doer.staking.StakingContext
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import com.example.doer.strategy.StrategyPort
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/**
 * Прогон завершённого сезона через `ClockPort` тем же кодом решений, что и live
 * (ADR-0024): feed PIT → strategy → staking → единый risk-контроль → paper venue → ledger.
 *
 * Тонкий скелет пакетный и одноплощадочный. Решение по матчу принимается в момент
 * `kickoff − prematchLookbackHours` (PREMATCH-снимок, CLOSING ещё не виден — REQ-FEED-005),
 * расчёт — в момент `kickoff + settlementOffsetHours` (Q-0029). События обоих типов
 * по всем матчам сезона сливаются в хронологический порядок, часы двигаются только
 * вперёд ([ReplayClock]). Аккаунт должен быть провижинен (genesis уже в Ledger).
 *
 * Заглушки стратегии/сайзинга/конституции дают отчёт-наблюдение, а не доказательство
 * (`StrategyDescriptor.producesEvidence=false`); отчёт помечает это явно.
 */
class ReplayRunner(
    private val history: HistoryPort,
    private val strategy: StrategyPort,
    private val stakingPolicies: StakingPolicyRegistry,
    private val risk: RiskPort,
    private val venue: VenuePort,
    private val ledger: LedgerPort,
    private val clock: ReplayClock,
    private val accountId: AccountId,
    private val quoteBookmaker: BookmakerId = BookmakerId("MARKET_AVG"),
    private val prematchLookbackHours: Int = 72,
    private val settlementOffsetHours: Int = 48,
    accountStatuses: com.example.doer.shared.AccountStatusReader =
        com.example.doer.shared.AlwaysActiveAccountStatus,
) {
    private val reservations = OrderReservationService(ledger, risk, clock, accountStatuses)

    init {
        require(prematchLookbackHours >= 0) { "prematchLookbackHours не может быть отрицательным" }
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
    }

    private sealed interface Step {
        val at: Instant
        val fixtureId: FixtureId
    }

    private data class Decide(
        override val at: Instant,
        override val fixtureId: FixtureId,
    ) : Step

    private data class Settle(
        override val at: Instant,
        override val fixtureId: FixtureId,
    ) : Step

    private data class OpenBet(
        val orderId: OrderId,
        val fixtureId: FixtureId,
        val market: Market,
        val selection: Selection,
        val stake: Money,
        val odds: BigDecimal,
        val placedAt: Instant,
        val season: String,
        val leagueCode: String?,
        val strategyProbability: BigDecimal?,
    )

    private data class Settled(
        val outcome: BetOutcome,
        val payout: Money,
        val profit: Money,
    )

    fun replay(season: String, leagueCode: String? = null): ReplayReport {
        val openingBankroll = ledger.bankroll(accountId)
        val fixtureIds = history.fixtures(season, leagueCode)
        val steps = buildSteps(fixtureIds)
        val openBets = mutableListOf<OpenBet>()
        val settledBets = mutableListOf<ReplayBet>()

        for (step in steps) {
            clock.advanceTo(step.at)
            when (step) {
                is Decide -> decide(step, openBets, season, leagueCode, openingBankroll)
                is Settle -> settle(step, openBets, settledBets)
            }
        }

        val closingBankroll = ledger.bankroll(accountId)
        val bets = settledBets.sortedWith(compareBy({ it.placedAt }, { it.fixtureId.value }))
        val settled = bets.filter { it.outcome != BetOutcome.PENDING }
        val turnover = settled.fold(Money.ZERO) { acc, bet -> acc + bet.stake }
        val pnl = settled.fold(Money.ZERO) { acc, bet -> acc + bet.profit }
        val openPositions = bets.count { it.outcome == BetOutcome.PENDING }
        val roi = if (turnover.isPositive) {
            pnl.units.divide(turnover.units, 6, RoundingMode.HALF_UP)
        } else {
            null
        }
        val clvCovered = bets.count { it.clvReferenceAvailable }
        val clvShare = if (bets.isEmpty()) {
            BigDecimal.ZERO
        } else {
            BigDecimal.valueOf(clvCovered.toLong())
                .divide(BigDecimal.valueOf(bets.size.toLong()), 6, RoundingMode.HALF_UP)
        }
        val descriptor = strategy.descriptor
        val notice = if (descriptor.producesEvidence) {
            "стратегия декларирует producesEvidence=true"
        } else {
            "стратегия-заглушка, не доказательство (producesEvidence=false)"
        }

        return ReplayReport(
            season = season,
            leagueCode = leagueCode,
            strategy = descriptor,
            producesEvidence = descriptor.producesEvidence,
            notice = notice,
            fixturesTotal = fixtureIds.size,
            betsPlaced = bets.size,
            betsSettled = settled.size,
            openPositions = openPositions,
            turnover = turnover,
            pnl = pnl,
            roi = roi,
            openingBankroll = openingBankroll,
            closingBankroll = closingBankroll,
            bets = bets,
            clv = ClvSkeleton(
                betsTotal = bets.size,
                betsWithReference = clvCovered,
                referenceShare = clvShare,
            ),
        )
    }

    private fun buildSteps(fixtureIds: List<FixtureId>): List<Step> =
        fixtureIds.flatMap { fixtureId ->
            val kickoff = history.kickoff(fixtureId) ?: return@flatMap emptyList()
            val decisionAt = kickoff.minusSeconds(prematchLookbackHours.toLong() * 3600L)
            val settleAt = kickoff.plusSeconds(settlementOffsetHours.toLong() * 3600L)
            listOf<Step>(Decide(decisionAt, fixtureId), Settle(settleAt, fixtureId))
        }.sortedWith(compareBy({ it.at }, { it.fixtureId.value }))

    private fun decide(
        step: Decide,
        openBets: MutableList<OpenBet>,
        season: String,
        leagueCode: String?,
        openingBankroll: Money,
    ) {
        val quotes = history.quotes(step.fixtureId, step.at)
        if (quotes.isEmpty()) return
        val assessment = strategy.assess(step.fixtureId, quotes, step.at) ?: return
        val market = marketOf(assessment.selection)
        val quote = quotes
            .filter {
                it.bookmakerId == quoteBookmaker &&
                    it.market == market &&
                    it.selection == assessment.selection
            }
            .maxWithOrNull(compareBy<Quote>({ it.asOf }, { it.snapshot.ordinal }))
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
        val stake = policy.size(assessment, context)
        if (!stake.isPositive) return

        val leg = LegIntent(
            venueId = venue.venueId,
            fixtureId = step.fixtureId,
            market = market.toMarketKey(),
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

        val handle = venue.place(
            OrderRequest(accountId, venue.venueId, leg, bundle.bundleId, orderId),
        )
        val view = venue.view(handle)
        ledger.append(
            VenueLedgerEvent.OrderPlaced(
                step.at, accountId, venue.venueId, handle.orderId, bundle.bundleId, leg,
            ),
        )
        view.fills.forEachIndexed { index, fill ->
            val isFinalFullFill =
                view.state == OrderState.MATCHED && index == view.fills.lastIndex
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
            if (fill.amount.isPositive) {
                openBets += OpenBet(
                    orderId = handle.orderId,
                    fixtureId = step.fixtureId,
                    market = market,
                    selection = assessment.selection,
                    stake = fill.amount,
                    odds = fill.odds,
                    placedAt = step.at,
                    season = season,
                    leagueCode = history.leagueCode(step.fixtureId) ?: leagueCode,
                    strategyProbability = assessment.fairProb,
                )
            }
        }
        when (view.state) {
            OrderState.CANCELLED -> ledger.append(
                VenueLedgerEvent.OrderCancelled(step.at, accountId, venue.venueId, handle.orderId),
            )
            OrderState.EXPIRED -> ledger.append(
                VenueLedgerEvent.OrderExpired(step.at, accountId, venue.venueId, handle.orderId),
            )
            else -> Unit
        }
    }

    private fun settle(
        step: Settle,
        openBets: MutableList<OpenBet>,
        settledBets: MutableList<ReplayBet>,
    ) {
        val fixtureBets = openBets.filter { it.fixtureId == step.fixtureId }
        if (fixtureBets.isEmpty()) return
        val result = history.result(step.fixtureId, step.at, settlementOffsetHours)
        val quotes = history.quotes(step.fixtureId, step.at)

        for (bet in fixtureBets) {
            val marketClosing = quotes
                .filter {
                    it.bookmakerId == CLOSING_BOOKMAKER &&
                        it.snapshot == Snapshot.CLOSING &&
                        it.market == bet.market
                }
                .groupBy { it.selection }
                .mapValues { (_, list) -> list.maxByOrNull { it.asOf }!!.odds }
            val closingMarketOdds = if (marketClosing.keys == bet.market.selections) marketClosing else null
            val closingOdds = closingMarketOdds?.get(bet.selection)
            val settled = settleOne(step.at, bet, result)
            val marketOutcome = if (result != null && result.status == ResultStatus.FINISHED) {
                outcomeOf(bet.market, result)
            } else {
                null
            }
            settledBets += ReplayBet(
                fixtureId = bet.fixtureId,
                market = bet.market,
                selection = bet.selection,
                stake = bet.stake,
                odds = bet.odds,
                placedAt = bet.placedAt,
                outcome = settled.outcome,
                payout = settled.payout,
                profit = settled.profit,
                closingReferenceOdds = closingOdds,
                closingMarketOdds = closingMarketOdds,
                season = bet.season,
                leagueCode = bet.leagueCode,
                strategyProbability = bet.strategyProbability,
                marketOutcome = marketOutcome,
            )
        }
        openBets.removeAll { it.fixtureId == step.fixtureId }
    }

    private fun settleOne(at: Instant, bet: OpenBet, result: MatchResult?): Settled {
        if (result == null || result.status == ResultStatus.PENDING) {
            return Settled(BetOutcome.PENDING, Money.ZERO, Money.ZERO)
        }
        if (result.status == ResultStatus.VOID) {
            ledger.append(
                VenueLedgerEvent.PositionVoided(
                    at, accountId, venue.venueId, bet.orderId, bet.stake,
                ),
            )
            return Settled(BetOutcome.VOID, bet.stake, Money.ZERO)
        }
        val winner = outcomeOf(bet.market, result)
        if (winner == null) {
            return Settled(BetOutcome.PENDING, Money.ZERO, Money.ZERO)
        }
        val won = winner == bet.selection
        val payout = if (won) Money(bet.stake.units.multiply(bet.odds)) else Money.ZERO
        val profit = payout - bet.stake
        ledger.append(
            VenueLedgerEvent.PositionSettled(
                at, accountId, venue.venueId, bet.orderId, payout, profit,
            ),
        )
        return Settled(if (won) BetOutcome.WON else BetOutcome.LOST, payout, profit)
    }

    private fun marketOf(selection: Selection): Market = when (selection) {
        Selection.HOME, Selection.DRAW, Selection.AWAY -> Market.X1X2
        Selection.OVER, Selection.UNDER -> Market.OU_2_5
    }

    private fun outcomeOf(market: Market, result: MatchResult): Selection? = when (market) {
        Market.X1X2 -> result.outcome1x2
        Market.OU_2_5 -> result.outcomeOu25
    }

    private companion object {
        val CLOSING_BOOKMAKER = BookmakerId("PINNACLE")
    }
}
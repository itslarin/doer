package com.example.doer.ledger.internal.domain

import com.example.doer.shared.Exposure
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class LedgerFoldTest {
    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")
    private val venue = VenueId("PAPER")
    private val fixture = FixtureId("f-1")
    private val now: Instant = Instant.parse("2026-12-25T10:00:00Z")

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, actual.units.compareTo(BigDecimal(expected)),
            "ожидалось $expected, получено ${actual.units}")
    }

    private fun opened(amount: String) = LedgerEvent.EnvelopeOpened(now, account, Money.of(amount))

    private fun leg(fixtureId: FixtureId = fixture, stake: String = "100") = LegIntent(
        venueId = venue,
        fixtureId = fixtureId,
        market = Market.X1X2.toMarketKey(),
        selection = Selection.HOME,
        stake = Money.of(stake),
        minOdds = BigDecimal("2.0"),
    )

    private fun placed(order: String, fixtureId: FixtureId = fixture) = VenueLedgerEvent.OrderPlaced(
        now, account, venue, OrderId(order), BundleId("b-$order"), leg(fixtureId),
    )

    private fun reserved(order: String, amount: String) = VenueLedgerEvent.FundsReserved(
        now, account, venue, OrderId(order), Money.of(amount),
    )

    private fun released(order: String, amount: String) = VenueLedgerEvent.FundsReleased(
        now, account, venue, OrderId(order), Money.of(amount),
    )

    private fun filled(order: String, amount: String, odds: String = "2.0") =
        VenueLedgerEvent.OrderFilled(now, account, venue, OrderId(order), Money.of(amount), BigDecimal(odds))

    private fun settled(order: String, payout: String, profit: String) =
        VenueLedgerEvent.PositionSettled(
            now, account, venue, OrderId(order), Money.of(payout), Money.of(profit),
        )

    @Test
    fun `genesis задаёт банкролл, повторный genesis не складывается молча`() {
        val state = LedgerFold.fold(listOf(opened("300000")))
        assertMoney("300000", state.bankroll())
        assertMoney("300000", state.available(venue))
        assertMoney("0", state.reserved(venue))
    }

    @Test
    fun `резерв уменьшает available, но не bankroll`() {
        val state = LedgerFold.fold(listOf(opened("1000"), reserved("o-1", "1000")))
        assertMoney("1000", state.bankroll())
        assertMoney("1000", state.reserved(venue))
        assertMoney("0", state.available(venue))
    }

    @Test
    fun `fill переводит резерв в позицию и создаёт экспозицию по событию`() {
        val events = listOf(
            opened("1000"),
            reserved("o-1", "100"),
            placed("o-1"),
            filled("o-1", "100"),
        )
        val state = LedgerFold.fold(events)
        assertMoney("900", state.bankroll())
        assertMoney("0", state.reserved(venue))
        assertMoney("900", state.available(venue))
        val exposure = state.exposure(fixture)
        assertMoney("100", exposure.gross)
        assertMoney("100", exposure.net)
    }

    @Test
    fun `частичные исполнения инкрементальны и освобождают резерв частями`() {
        val events = listOf(
            opened("1000"),
            reserved("o-1", "100"),
            placed("o-1"),
            VenueLedgerEvent.OrderPartiallyFilled(now, account, venue, OrderId("o-1"), Money.of("40"), BigDecimal("2.0")),
            VenueLedgerEvent.OrderPartiallyFilled(now, account, venue, OrderId("o-1"), Money.of("60"), BigDecimal("2.0")),
        )
        val state = LedgerFold.fold(events)
        assertMoney("900", state.bankroll())
        assertMoney("0", state.reserved(venue))
        assertMoney("100", state.exposure(fixture).gross)
    }

    @Test
    fun `расчёт возвращает payout и закрывает экспозицию, проигрыш увеличивает серию`() {
        val events = listOf(
            opened("1000"),
            reserved("o-1", "100"),
            placed("o-1"),
            filled("o-1", "100"),
            settled("o-1", "0", "-100"),
        )
        val state = LedgerFold.fold(events)
        assertMoney("900", state.bankroll())
        assertMoney("0", state.exposure(fixture).gross)
        val portfolio = state.portfolio()
        assertMoney("1000", portfolio.peak)
        assertEquals(BigDecimal("0.1").compareTo(portfolio.drawdown), 0)
        assertEquals(1, portfolio.losingStreak)

        val won = LedgerFold.fold(events + settled("o-2", "200", "100"))
        assertMoney("1100", won.bankroll())
        assertEquals(0, won.portfolio().losingStreak)
    }

    @Test
    fun `void возвращает ставку, отмена освобождает остаток резерва`() {
        val cancelled = LedgerFold.fold(
            listOf(opened("1000"), reserved("o-1", "100"), VenueLedgerEvent.OrderCancelled(now, account, venue, OrderId("o-1"))),
        )
        assertMoney("1000", cancelled.available(venue))
        assertMoney("0", cancelled.reserved(venue))

        val voided = LedgerFold.fold(
            listOf(
                opened("1000"),
                reserved("o-2", "50"),
                filled("o-2", "50"),
                VenueLedgerEvent.PositionVoided(now, account, venue, OrderId("o-2"), Money.of("50")),
            ),
        )
        assertMoney("1000", voided.bankroll())
        assertMoney("0", voided.exposure(fixture).gross)
    }

    @Test
    fun `openOrders содержит незавершённые ордера и снимает терминальные`() {
        val unmatched = LedgerFold.fold(listOf(opened("1000"), reserved("o-1", "100"), placed("o-1")))
        assertEquals(
            listOf(com.example.doer.ledger.OpenOrder(OrderId("o-1"), venue, Money.of("100"), Money.ZERO)),
            unmatched.openOrders(),
        )

        val partiallyFilled = LedgerFold.fold(
            listOf(
                opened("1000"), reserved("o-1", "100"), placed("o-1"),
                VenueLedgerEvent.OrderPartiallyFilled(now, account, venue, OrderId("o-1"), Money.of("40"), BigDecimal("2.0")),
            ),
        )
        assertEquals(
            listOf(com.example.doer.ledger.OpenOrder(OrderId("o-1"), venue, Money.of("60"), Money.of("40"))),
            partiallyFilled.openOrders(),
        )

        val filled = LedgerFold.fold(listOf(opened("1000"), reserved("o-1", "100"), placed("o-1"), filled("o-1", "100")))
        assertEquals(emptyList<com.example.doer.ledger.OpenOrder>(), filled.openOrders())

        val cancelled = LedgerFold.fold(
            listOf(
                opened("1000"), reserved("o-1", "100"), placed("o-1"),
                VenueLedgerEvent.OrderCancelled(now, account, venue, OrderId("o-1")),
            ),
        )
        assertEquals(emptyList<com.example.doer.ledger.OpenOrder>(), cancelled.openOrders())

        val settled = LedgerFold.fold(listOf(opened("1000"), reserved("o-1", "100"), placed("o-1"), filled("o-1", "100"), settled("o-1", "0", "-100")))
        assertEquals(emptyList<com.example.doer.ledger.OpenOrder>(), settled.openOrders())
    }

    @Test
    fun `fee, withdrawal и перетоки между площадками`() {
        val state = LedgerFold.fold(
            listOf(
                opened("1000"),
                VenueLedgerEvent.Fee(now, account, venue, null, Money.of("10")),
                VenueLedgerEvent.Withdrawal(now, account, venue, Money.of("40")),
                VenueLedgerEvent.FundsAllocated(now, account, venue, Money.of("500")),
                VenueLedgerEvent.FundsReturned(now, account, venue, Money.of("200")),
            ),
        )
        assertMoney("950", state.bankroll())
        assertMoney("950", state.available(venue))
    }

    @Test
    fun `экспозиция считается только по своему событию`() {
        val otherFixture = FixtureId("f-2")
        val events = listOf(
            opened("1000"),
            placed("o-1", fixture),
            filled("o-1", "100"),
            placed("o-2", otherFixture),
            filled("o-2", "50"),
        )
        val state = LedgerFold.fold(events)
        assertMoney("100", state.exposure(fixture).gross)
        assertMoney("50", state.exposure(otherFixture).gross)
        assertMoney("0", state.exposure(FixtureId("f-3")).gross)
    }

    @Test
    fun `частичный fill и ORDER_FILLED складываются как инкременты`() {
        val events = listOf(
            opened("1000"),
            reserved("o-1", "100"),
            placed("o-1"),
            VenueLedgerEvent.OrderPartiallyFilled(
                now, account, venue, OrderId("o-1"), Money.of("40"), BigDecimal("2.0"),
            ),
            filled("o-1", "60"),
        )
        val state = LedgerFold.fold(events)
        assertMoney("900", state.bankroll())
        assertMoney("0", state.reserved(venue))
        assertMoney("900", state.available(venue))
        assertMoney("100", state.exposure(fixture).gross)
        assertMoney("100", state.exposure(fixture).net)
    }

    @Test
    fun `ORDER_FILLED освобождает избыточный остаток резерва`() {
        val state = LedgerFold.fold(
            listOf(
                opened("1000"),
                reserved("o-1", "120"),
                placed("o-1"),
                filled("o-1", "100"),
            ),
        )
        assertMoney("900", state.bankroll())
        assertMoney("0", state.reserved(venue))
        assertMoney("900", state.available(venue))
        assertMoney("100", state.exposure(fixture).gross)
    }

    @Test
    fun `отмена после частичного исполнения освобождает остаток резерва`() {
        val cancelled = LedgerFold.fold(
            listOf(
                opened("1000"),
                reserved("o-1", "100"),
                placed("o-1"),
                VenueLedgerEvent.OrderPartiallyFilled(
                    now, account, venue, OrderId("o-1"), Money.of("40"), BigDecimal("2.0"),
                ),
                VenueLedgerEvent.OrderCancelled(now, account, venue, OrderId("o-1")),
            ),
        )
        assertMoney("960", cancelled.bankroll())
        assertMoney("0", cancelled.reserved(venue))
        assertMoney("960", cancelled.available(venue))
        assertMoney("40", cancelled.exposure(fixture).gross)
    }

    @Test
    fun `истечение ордера освобождает остаток резерва`() {
        val expired = LedgerFold.fold(
            listOf(
                opened("1000"),
                reserved("o-1", "100"),
                placed("o-1"),
                VenueLedgerEvent.OrderExpired(now, account, venue, OrderId("o-1")),
            ),
        )
        assertMoney("1000", expired.bankroll())
        assertMoney("0", expired.reserved(venue))
        assertMoney("1000", expired.available(venue))
        assertMoney("0", expired.exposure(fixture).gross)
    }

    @Test
    fun `available по площадкам - единый пул счёта, перетоки его не меняют`() {
        val venue2 = VenueId("OTHER")
        val state = LedgerFold.fold(
            listOf(
                opened("1000"),
                reserved("o-1", "100"),
                VenueLedgerEvent.FundsAllocated(now, account, venue2, Money.of("500")),
                VenueLedgerEvent.FundsReturned(now, account, venue2, Money.of("200")),
            ),
        )
        assertMoney("1000", state.bankroll())
        assertMoney("100", state.reserved(venue))
        assertMoney("0", state.reserved(venue2))
        assertMoney("900", state.available(venue))
        assertMoney("900", state.available(venue2))
    }

    @Test
    fun `Exposure net равен gross по открытым matched-позициям события`() {
        val state = LedgerFold.fold(
            listOf(
                opened("1000"),
                placed("o-1", fixture),
                filled("o-1", "100"),
                placed("o-2", fixture),
                filled("o-2", "50"),
            ),
        )
        val exposure = state.exposure(fixture)
        assertMoney("150", exposure.gross)
        assertMoney("150", exposure.net)
    }
}
package com.example.doer.exec.internal.adapter.outbound.paper

import com.example.doer.exec.ZeroFeeModel
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderRequest
import com.example.doer.shared.OrderState
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class PaperVenueAdapterTest {
    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")
    private val venue = VenueId("PAPER")
    private val now = Instant.parse("2024-08-07T14:00:00Z")
    private val clock = ReplayClock(now)
    private val paper = PaperVenueAdapter(venue, clock)

    private fun request(stake: String = "100", odds: String = "2.00", fixture: String = "f-1") = OrderRequest(
        accountId = account,
        venueId = venue,
        leg = LegIntent(
            venueId = venue,
            fixtureId = FixtureId(fixture),
            market = Market.X1X2.toMarketKey(),
            selection = Selection.HOME,
            stake = Money.of(stake),
            minOdds = BigDecimal(odds),
        ),
        bundleId = BundleId("b-1"),
        orderId = com.example.doer.shared.OrderId(com.example.doer.shared.Ids.newId().toString()),
    )

    @Test
    fun `бумажная заявка исполняется целиком по лимитной цене в момент часов`() {
        val handle = paper.place(request(stake = "100", odds = "2.00"))
        val view = paper.view(handle)

        assertEquals(OrderState.MATCHED, view.state)
        assertEquals(0, Money.of("100").units.compareTo(view.filled.units))
        assertEquals(1, view.fills.size)
        assertEquals(now, view.fills.single().at)
        assertEquals(0, BigDecimal("2.00").compareTo(view.fills.single().odds))
        assertEquals(handle, view.handle)
    }

    @Test
    fun `ордера имеют разные идентификаторы и привязаны к счету через запрос`() {
        val first = paper.place(request())
        val second = paper.place(request(fixture = "f-2"))
        assertNotEquals(first, second)
        assertEquals(OrderState.MATCHED, paper.view(second).state)
        assertThrows(NoSuchElementException::class.java) {
            paper.view(com.example.doer.shared.OrderHandle(com.example.doer.shared.OrderId("missing")))
        }
    }

    @Test
    fun `отмена сматченной заявки не меняет исполнение, комиссии нулевые, reportedBalance - заглушка`() {
        val handle = paper.place(request())
        paper.cancel(handle)
        val view = paper.view(handle)
        assertEquals(OrderState.MATCHED, view.state)
        assertTrue(view.isTerminal)

        assertEquals(ZeroFeeModel, paper.fees(account))
        assertEquals(0, Money.ZERO.units.compareTo(paper.reportedBalance(account).units))
    }
}
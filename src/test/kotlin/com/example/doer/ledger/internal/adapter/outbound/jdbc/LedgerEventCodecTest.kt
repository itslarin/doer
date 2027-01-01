package com.example.doer.ledger.internal.adapter.outbound.jdbc

import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LegIntent
import com.example.doer.shared.MarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class LedgerEventCodecTest {
    private val at = Instant.parse("2026-12-27T10:00:00Z")
    private val account = AccountId("acc-1")
    private val venue = VenueId("PAPER")

    private fun event(market: MarketKey) = VenueLedgerEvent.OrderPlaced(
        occurredAt = at,
        accountId = account,
        venueId = venue,
        orderId = OrderId("o-1"),
        bundleId = BundleId("b-1"),
        leg = LegIntent(venue, FixtureId("f-1"), market, Selection.HOME, Money.of("100"), BigDecimal("2.0")),
    )

    @Test
    fun `round-trip MarketKey футбола и баскетбола в payload`() {
        listOf(MarketKey("soccer:1x2:ft"), MarketKey("basketball:totals:ft:220.5")).forEach { key ->
            val row = LedgerEventCodec.encode(event(key))
            assertTrue(row.payload.contains("\"market\":\"${key.value}\""))
            val decoded = LedgerEventCodec.decode(
                row.eventType, at, account, row.venueId, row.orderId, row.bundleId, row.payload,
            ) as VenueLedgerEvent.OrderPlaced
            assertEquals(key, decoded.leg.market)
            assertEquals(event(key), decoded)
        }
    }

    @Test
    fun `старый enum, wildcard и невалидный ключ отклоняются`() {
        listOf("1X2", "OU_2_5", "basketball:spread:ft:*", "bad").forEach { raw ->
            val payload = """{"leg":{"venueId":"PAPER","fixtureId":"f-1","market":"$raw","selection":"HOME","stake":"100","minOdds":"2.0"}}"""
            assertThrows(IllegalArgumentException::class.java) {
                LedgerEventCodec.decode("ORDER_PLACED", at, account, "PAPER", "o-1", "b-1", payload)
            }
        }
    }
}

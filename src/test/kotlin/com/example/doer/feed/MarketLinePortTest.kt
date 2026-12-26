package com.example.doer.feed

import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

class MarketLinePortTest {

    private val fixture = FixtureId("1549671")

    @Test
    fun `MarketLine проверяет полноту исходов и линию по рынку`() {
        val x1x2 = MarketLine(
            fixtureId = fixture,
            bookmakerId = BookmakerId("BET365"),
            market = LineMarket.X1X2,
            at = Instant.parse("2018-08-04T00:55:00Z"),
            odds = mapOf(
                Selection.HOME to BigDecimal("2.25"),
                Selection.DRAW to BigDecimal("3.20"),
                Selection.AWAY to BigDecimal("3.30"),
            ),
        )
        assertEquals(LineMarket.X1X2, x1x2.market)

        assertThrows(IllegalArgumentException::class.java) {
            x1x2.copy(line = BigDecimal("2.5"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            x1x2.copy(odds = mapOf(Selection.HOME to BigDecimal("2.25"), Selection.DRAW to BigDecimal("3.20")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            x1x2.copy(odds = x1x2.odds + (Selection.HOME to BigDecimal("1.0")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MarketLine(
                fixtureId = fixture,
                bookmakerId = BookmakerId("BET365"),
                market = LineMarket.AH,
                at = Instant.parse("2018-08-04T00:55:00Z"),
                odds = mapOf(Selection.HOME to BigDecimal("1.9"), Selection.AWAY to BigDecimal("1.9")),
            )
        }
    }

    @Test
    fun `LineQuery и LineHistoryQuery проверяют PIT-параметры и фильтр линии`() {
        val asOf = Instant.parse("2018-08-04T00:55:00Z")
        assertThrows(IllegalArgumentException::class.java) {
            LineQuery(fixtureId = fixture, market = LineMarket.X1X2, asOf = asOf, line = BigDecimal("2.5"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LineQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                asOf = asOf,
                maxAge = Duration.ofSeconds(-1),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            LineHistoryQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                from = asOf,
                to = asOf.minusSeconds(1),
            )
        }
        val query = LineQuery(
            fixtureId = fixture,
            market = LineMarket.OU,
            asOf = asOf,
            line = BigDecimal("2.5"),
            maxAge = Duration.ofMinutes(5),
        )
        assertEquals(BigDecimal("2.5"), query.line)
        assertNull(query.bookmakerId)
    }
}

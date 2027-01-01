package com.example.doer.shared.basketball

import com.example.doer.catalog.basketball.BasketballCatalog
import com.example.doer.catalog.basketball.BasketballEventResolution
import com.example.doer.catalog.basketball.BasketballTeamResolution
import com.example.doer.shared.FixtureId
import com.example.doer.shared.MarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate

class BasketballDomainTest {
    private val fixture = FixtureId("nba-2025-26-61300815")

    @Test
    fun `ключи маппятся в канонический MarketKey и разбираются обратно`() {
        val ml = BasketballMarketKey(BasketballMarketType.ML, Period.FT, null)
        val spread = BasketballMarketKey(BasketballMarketType.SPREAD, Period.FT, BigDecimal("-3.50"))
        val totals = BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("220.5"))
        assertEquals("basketball:ml:ft", ml.toMarketKey().value)
        assertEquals("basketball:spread:ft:-3.5", spread.toMarketKey().value)
        assertEquals("basketball:totals:ft:220.5", totals.toMarketKey().value)
        assertEquals(ml, BasketballMarketKey.fromMarketKey(MarketKey("basketball:ml:ft")))
        assertEquals(spread, BasketballMarketKey.fromMarketKey(MarketKey("basketball:spread:ft:-3.5")))
        assertEquals(totals, BasketballMarketKey.fromMarketKey(MarketKey("basketball:totals:ft:220.5")))
        assertEquals("basketball:spread:ft:-3", BasketballMarketKey(BasketballMarketType.SPREAD, Period.FT, BigDecimal("-3.0")).toMarketKey().value)
    }

    @Test
    fun `невалидные линии, исходы и периоды отклоняются`() {
        assertThrows(IllegalArgumentException::class.java) { BasketballMarketKey(BasketballMarketType.ML, Period.FT, BigDecimal("1.5")) }
        assertThrows(IllegalArgumentException::class.java) { BasketballMarketKey(BasketballMarketType.SPREAD, Period.FT, null) }
        assertThrows(IllegalArgumentException::class.java) { BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("220.25")) }
        assertThrows(IllegalArgumentException::class.java) { BasketballMarketKey.fromMarketKey(MarketKey("basketball:spread:ft:220.25")) }
        assertThrows(IllegalArgumentException::class.java) { BasketballMarketKey.fromMarketKey(MarketKey("football:1x2:ft")) }
        val ml = BasketballMarketKey(BasketballMarketType.ML)
        assertTrue(ml.allows(Selection.HOME))
        assertTrue(!ml.allows(Selection.DRAW))
        assertTrue(!ml.allows(Selection.OVER))
    }

    @Test
    fun `овертайм входит во все три FT-рынка`() {
        val result = BasketballResult(fixture, ResultStatus.FINISHED, 112, 108, overtime = true)
        val ml = BasketballSettlement.outcomeFor(BasketballMarketKey(BasketballMarketType.ML), result)
        val spread = BasketballSettlement.outcomeFor(
            BasketballMarketKey(BasketballMarketType.SPREAD, Period.FT, BigDecimal("-2.5")), result,
        )
        val totals = BasketballSettlement.outcomeFor(
            BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("219.5")), result,
        )
        assertEquals(BasketballMarketOutcome.Winner(Selection.HOME), ml)
        assertEquals(BasketballMarketOutcome.Winner(Selection.HOME), spread)
        assertEquals(BasketballMarketOutcome.Winner(Selection.OVER), totals)
    }

    @Test
    fun `push на целой линии возвращает ставку и не является VOID`() {
        val result = BasketballResult(fixture, ResultStatus.FINISHED, 112, 108)
        val totalsKey = BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("220"))
        val push = BasketballSettlement.settle(totalsKey, Selection.OVER, result, Money.of("100"), BigDecimal("1.9"))
        assertEquals(BasketballBetOutcome.PUSH, push.outcome)
        assertEquals(Money.of("100"), push.payout)
        assertEquals(Money.ZERO, push.profit)
        assertEquals(BasketballMarketOutcome.Push, push.marketOutcome)

        val spreadKey = BasketballMarketKey(BasketballMarketType.SPREAD, Period.FT, BigDecimal("-4"))
        val spreadPush = BasketballSettlement.settle(spreadKey, Selection.HOME, result.copy(homeScore = 110, awayScore = 106), Money.of("100"), BigDecimal("2.0"))
        assertEquals(BasketballBetOutcome.PUSH, spreadPush.outcome)
        assertEquals(Money.of("100"), spreadPush.payout)
        assertEquals(Money.ZERO, spreadPush.profit)
    }

    @Test
    fun `полуцелая линия не даёт push, а победа и поражение считают payout`() {
        val result = BasketballResult(fixture, ResultStatus.FINISHED, 112, 108)
        val under = BasketballSettlement.settle(
            BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("220.5")),
            Selection.UNDER, result, Money.of("100"), BigDecimal("1.9"),
        )
        assertEquals(BasketballBetOutcome.WON, under.outcome)
        assertEquals(0, BigDecimal("190.0").compareTo(under.payout.units))
        assertEquals(0, BigDecimal("90.0").compareTo(under.profit.units))
        val lost = BasketballSettlement.settle(
            BasketballMarketKey(BasketballMarketType.SPREAD, Period.FT, BigDecimal("-3.5")),
            Selection.AWAY, result, Money.of("100"), BigDecimal("1.9"),
        )
        assertEquals(BasketballBetOutcome.LOST, lost.outcome)
        assertEquals(Money.ZERO, lost.payout)
        assertEquals(Money.of("-100"), lost.profit)
    }

    @Test
    fun `неопределённый результат остаётся PENDING без догадки`() {
        val ml = BasketballMarketKey(BasketballMarketType.ML)
        val tie = BasketballResult(fixture, ResultStatus.FINISHED, 100, 100)
        val missing = BasketballResult(fixture, ResultStatus.FINISHED, null, null)
        val shootout = BasketballResult(fixture, ResultStatus.FINISHED, 112, 108, shootout = true)
        val pending = BasketballResult(fixture, ResultStatus.PENDING, null, null)
        listOf(tie, missing, shootout, pending).forEach { result ->
            val settled = BasketballSettlement.settle(ml, Selection.HOME, result, Money.of("100"), BigDecimal("2.0"))
            assertEquals(BasketballBetOutcome.PENDING, settled.outcome)
            assertEquals(Money.ZERO, settled.payout)
            assertNull(settled.marketOutcome)
        }
        val unsupported = BasketballMarketKey(BasketballMarketType.SPREAD, Period.FT, BigDecimal("1.5"))
        assertThrows(IllegalArgumentException::class.java) {
            BasketballSettlement.settle(unsupported, Selection.OVER, BasketballResult(fixture, ResultStatus.FINISHED, 1, 1), Money.of("1"), BigDecimal("2"))
        }
    }

    @Test
    fun `каталог NBA знает 30 команд, детерминирован и карантинит неизвестное`() {
        val catalog = BasketballCatalog()
        assertEquals(30, catalog.teams().size)
        assertTrue(catalog.resolveTeam("Boston Celtics") is BasketballTeamResolution.Resolved)
        assertTrue(catalog.resolveTeam("Unknown Team") is BasketballTeamResolution.Unresolved)
        val date = LocalDate.of(2025, 12, 9)
        val resolved = catalog.resolveEvent("61300815", "2025-26", date, "Boston Celtics", "New York Knicks")
        val r = assertInstanceOf(BasketballEventResolution.Resolved::class.java, resolved)
        assertEquals(FixtureId("nba-2025-26-61300815"), r.fixtureId)
        assertEquals(TeamId("nba-boston-celtics"), r.homeTeamId)
        // идемпотентность
        assertEquals(r, catalog.resolveEvent("61300815", "2025-26", date, "Boston Celtics", "New York Knicks"))
        // та же идентичность с другим event_id — конфликт
        assertTrue(catalog.resolveEvent("999", "2025-26", date, "Boston Celtics", "New York Knicks") is BasketballEventResolution.Unresolved)
        assertTrue(catalog.resolveEvent("61300815", "2025-26", date, "Boston Celtics", "Miami Heat") is BasketballEventResolution.Unresolved)
    }
}

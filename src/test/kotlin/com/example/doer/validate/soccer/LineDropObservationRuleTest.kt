package com.example.doer.validate.soccer

import com.example.doer.validate.soccer.internal.domain.LineDropObservationRule
import com.example.doer.validate.internal.hypothesis.application.LineMatch
import com.example.doer.feed.LineMarket
import com.example.doer.feed.MarketLine
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import com.example.doer.validate.hypothesis.HypothesisTestSupport
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class LineDropObservationRuleTest {

    private val fixture = FixtureId("1549671")
    private val kickoff = Instant.parse("2026-01-01T12:00:00Z")
    private val openAt = Instant.parse("2026-01-01T10:00:00Z")
    private val h1At = Instant.parse("2026-01-01T11:00:00Z")
    private val afterH1At = Instant.parse("2026-01-01T11:30:00Z")
    private val closeAt = Instant.parse("2026-01-01T11:45:00Z")
    private val rule = LineDropObservationRule()

    private val parameters = mapOf(
        "market" to "X1X2",
        "side" to "away",
        "h1_min" to "1.30",
        "h1_max" to "1.40",
        "drop_min" to "0.03",
        "snapshot_h1_minutes_before_kickoff" to "60",
        "odds_min_exclusive" to "1",
        "overround_min_exclusive" to "0.95",
        "overround_max_exclusive" to "1.15",
        "epsilon" to "1e-9",
        "stake" to "1",
    )

    private fun protocol(params: Map<String, String> = parameters) =
        HypothesisTestSupport.protocol().copy(
            rule = HypothesisRule(
                description = "line drop away",
                parameters = params,
            ),
        )

    private fun line(
        at: Instant,
        home: String,
        draw: String,
        away: String,
        bookmaker: String = "BET365",
    ) = MarketLine(
        fixtureId = fixture,
        bookmakerId = BookmakerId(bookmaker),
        market = LineMarket.X1X2,
        at = at,
        odds = mapOf(
            Selection.HOME to BigDecimal(home),
            Selection.DRAW to BigDecimal(draw),
            Selection.AWAY to BigDecimal(away),
        ),
    )

    private fun lines() = listOf(
        line(openAt, "5.00", "8.00", "1.40"),
        line(h1At, "5.50", "8.00", "1.35"),
        line(afterH1At, "5.50", "8.00", "1.35"),
        line(closeAt, "5.60", "8.00", "1.36"),
        line(openAt, "5.00", "8.00", "1.40", "PINNACLE"),
        line(h1At, "5.50", "8.00", "1.38", "PINNACLE"),
        line(closeAt, "5.60", "8.00", "1.38", "PINNACLE"),
        line(h1At, "3.40", "3.60", "2.10", "SBOBET"),
    ).groupBy { it.bookmakerId }

    private val match = LineMatch(
        fixtureId = fixture,
        kickoff = kickoff,
        season = "2526",
        tournament = "E0",
        league = "E0",
        homeGoals = 1,
        awayGoals = 2,
    )

    @Test
    fun `правило выбирает кандидата по drop и компаратор по диапазону без drop`() {
        val result = rule.evaluate(protocol(), match, lines())

        val candidate = result.observations.single()
        assertEquals(h1At, candidate.line.at)
        assertEquals(Selection.AWAY, candidate.selection)
        assertEquals(0, BigDecimal("1.35").compareTo(candidate.line.odds.getValue(Selection.AWAY)))
        assertEquals(0, BigDecimal("1.36").compareTo(candidate.closingOdds!!.getValue(Selection.AWAY)))
        assertEquals(0, BigDecimal.ONE.compareTo(candidate.stake))

        assertEquals(2, result.comparator.size)
        assertEquals(
            setOf("BET365", "PINNACLE"),
            result.comparator.map { it.line.bookmakerId.value }.toSet(),
        )
        assertEquals(
            h1At,
            result.comparator.single { it.line.bookmakerId.value == "PINNACLE" }.line.at,
        )
    }

    @Test
    fun `h1 берётся не позже cutoff, а невалидная котировка и выход из диапазона отбрасываются`() {
        val withInvalid = lines() + mapOf(
            BookmakerId("OTHER") to listOf(
                line(openAt, "4.50", "4.50", "1.50", "OTHER"),
                line(h1At, "1.01", "3.00", "2.00", "OTHER"),
            ),
        )
        val result = rule.evaluate(protocol(), match, withInvalid)
        assertEquals(1, result.observations.size)
        assertEquals(2, result.comparator.size)
        assertTrue(result.comparator.none { it.line.bookmakerId.value == "OTHER" })
    }

    @Test
    fun `без обязательного параметра правило отказывает явно`() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            rule.evaluate(protocol(parameters - "drop_min"), match, lines())
        }
        assertTrue(error.message!!.contains("drop_min"), error.message)
    }
}

package com.example.doer.strategy.basketball

import com.example.doer.strategy.basketball.internal.application.StubBasketballStrategy
import com.example.doer.strategy.basketball.internal.adapter.outbound.json.BasketballStrategyConfigJson
import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.shared.basketball.Period
import com.example.doer.shared.basketball.BasketballQuote
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class BasketballStrategyTest {
    private val kickoff = Instant.parse("2026-01-10T00:00:00Z")
    private val fixture = FixtureId("nba-2025-26-1")
    private val bookmaker = BookmakerId("Bet365")
    private val validJson = """{"descriptor":{"name":"stub-basketball-home-ml","version":"v0"},"quote_bookmaker":"Bet365","params":{}}"""

    private fun quote(selection: Selection, odds: String, book: BookmakerId = bookmaker) = BasketballQuote(
        bookmakerId = book,
        fixtureId = fixture,
        market = BasketballMarketKey(BasketballMarketType.ML, Period.FT, null),
        selection = selection,
        snapshot = Snapshot.CLOSING,
        odds = BigDecimal(odds),
        kickoff = kickoff,
        asOf = kickoff,
        asOfKnown = true,
    )

    @Test
    fun `конфигурация декодируется детерминированно и не содержит produces_evidence`() {
        val config = BasketballStrategyConfigJson.decode(validJson)
        assertEquals("stub-basketball-home-ml", config.name)
        assertEquals("v0", config.version)
        assertEquals("Bet365", config.quoteBookmaker.value)
        assertTrue(config.params.isEmpty())
        val encoded = BasketballStrategyConfigJson.encode(config)
        assertEquals(config, BasketballStrategyConfigJson.decode(encoded))
        assertFalse(encoded.contains("produces_evidence"))
        assertFalse(encoded.contains("producesEvidence"))
    }

    @Test
    fun `неизвестная или невалидная конфигурация отклоняется`() {
        assertThrows(IllegalArgumentException::class.java) {
            BasketballStrategyConfigJson.decode(validJson.replace("stub-basketball-home-ml", "unknown"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BasketballStrategyConfigJson.decode(validJson.replace("\"params\":{}", "\"params\":{\"edge\":\"1\"}"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BasketballStrategyConfigJson.decode(validJson.replace("\"quote_bookmaker\":\"Bet365\",", ""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BasketballStrategyConfigJson.decode(validJson.replace("\"params\":{}", "\"params\":{},\"produces_evidence\":true"))
        }
    }

    @Test
    fun `заглушка всегда HOME на ML и честно producesEvidence=false`() {
        val strategy = StubBasketballStrategy(BasketballStrategyConfigJson.decode(validJson))
        assertFalse(strategy.descriptor.producesEvidence)
        val assessment = strategy.assess(fixture, listOf(quote(Selection.HOME, "2.0"), quote(Selection.AWAY, "2.0")), kickoff)
        assertNotNull(assessment)
        assertEquals(BasketballMarketKey(BasketballMarketType.ML, Period.FT, null), assessment!!.market)
        assertEquals(Selection.HOME, assessment.selection)
        assertEquals(0, BigDecimal.ONE.compareTo(assessment.fairProb.multiply(BigDecimal("2.0"))))
        assertTrue(assessment.fairProb > BigDecimal.ZERO && assessment.fairProb < BigDecimal.ONE)
    }

    @Test
    fun `без полной 2-way котировки заглушка возвращает null`() {
        val strategy = StubBasketballStrategy(BasketballStrategyConfigJson.decode(validJson))
        assertNull(strategy.assess(fixture, listOf(quote(Selection.HOME, "2.0")), kickoff))
        assertNull(strategy.assess(fixture, listOf(quote(Selection.HOME, "2.0"), quote(Selection.AWAY, "2.0", BookmakerId("other"))), kickoff))
        assertNull(strategy.assess(fixture, listOf(quote(Selection.HOME, "2.0"), quote(Selection.AWAY, "2.0")), kickoff.minusSeconds(1)))
    }
}

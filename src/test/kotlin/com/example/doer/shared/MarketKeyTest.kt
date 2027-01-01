package com.example.doer.shared

import com.example.doer.shared.football.Market
import com.example.doer.shared.football.toMarketKey

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MarketKeyTest {
    @Test
    fun `канонические ключи и wildcard допустимы, конкретный ключ без wildcard`() {
        assertEquals(MarketKey("football:1x2:ft"), Market.X1X2.toMarketKey())
        assertEquals(MarketKey("football:ou:ft:2.5"), Market.OU_2_5.toMarketKey())
        assertEquals("basketball:spread:ft:-3.5", MarketKey("basketball:spread:ft:-3.5").value)
        val allowed = MarketKey("basketball:spread:ft:*")
        assertTrue(allowed.isWildcard)
        assertThrows(IllegalArgumentException::class.java) { MarketKey.concrete(allowed.value) }
        assertThrows(IllegalArgumentException::class.java) { MarketKey("X1X2") }
        assertThrows(IllegalArgumentException::class.java) { MarketKey("football::ft") }
        assertThrows(IllegalArgumentException::class.java) { MarketKey("football:1x2:FT") }
        assertThrows(IllegalArgumentException::class.java) { MarketKey("football:1x2:ft:*") .let { MarketKey.concrete(it.value) } }
    }

    @Test
    fun `структурное сравнение exact и wildcard по params`() {
        val leg = MarketKey("basketball:spread:ft:-3.5")
        assertTrue(leg.matchesAllowed(MarketKey("basketball:spread:ft:-3.5")))
        assertTrue(leg.matchesAllowed(MarketKey("basketball:spread:ft:*")))
        assertFalse(leg.matchesAllowed(MarketKey("basketball:spread:ft:-2.5")))
        assertFalse(leg.matchesAllowed(MarketKey("basketball:totals:ft:*")))
        assertFalse(leg.matchesAllowed(MarketKey("football:spread:ft:*")))
        assertTrue(MarketKey("basketball:ml:ft").matchesAllowed(MarketKey("basketball:ml:ft")))
        assertFalse(MarketKey("basketball:ml:ft").matchesAllowed(MarketKey("basketball:ml:ft:1")))
        assertThrows(IllegalArgumentException::class.java) {
            MarketKey("basketball:spread:ft:*").matchesAllowed(MarketKey("basketball:spread:ft:*"))
        }
    }

    @Test
    fun `канонизация десятичной линии`() {
        assertEquals("-3.5", MarketKey.canonicalDecimal(java.math.BigDecimal("-3.50")))
        assertEquals("-3", MarketKey.canonicalDecimal(java.math.BigDecimal("-3.0")))
        assertEquals("0", MarketKey.canonicalDecimal(java.math.BigDecimal("-0.0")))
        assertEquals("220.5", MarketKey.canonicalDecimal(java.math.BigDecimal("220.500")))
    }
}

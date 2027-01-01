package com.example.doer.feed.internal.adapter.inbound.web

import com.example.doer.feed.LineHistoryQuery
import com.example.doer.feed.LineMarket
import com.example.doer.feed.LineQuery
import com.example.doer.feed.MarketLine
import com.example.doer.feed.MarketLinePort
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.math.BigDecimal
import java.time.Instant

class MarketLineControllerTest {

    private val at = Instant.parse("2018-08-04T00:55:00Z")
    private val fixture = FixtureId("1549671")
    private val line = MarketLine(
        fixtureId = fixture,
        bookmakerId = BookmakerId("BET365"),
        market = LineMarket.X1X2,
        at = at,
        odds = mapOf(
            Selection.HOME to BigDecimal("2.25"),
            Selection.DRAW to BigDecimal("3.20"),
            Selection.AWAY to BigDecimal("3.30"),
        ),
    )
    private var latestQuery: LineQuery? = null
    private var historyQuery: LineHistoryQuery? = null
    private var historyResult: List<MarketLine> = listOf(line)

    private val port = object : MarketLinePort {
        override fun latest(query: LineQuery): List<MarketLine> {
            latestQuery = query
            return listOf(line)
        }

        override fun history(query: LineHistoryQuery): List<MarketLine> {
            historyQuery = query
            return historyResult
        }
    }
    private lateinit var mockMvc: MockMvc

    @BeforeEach
    fun setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(MarketLineController(port)).build()
    }

    @Test
    fun `latest отдаёт JSON с snake_case полями и строковыми decimal`() {
        mockMvc.perform(
            get("/api/lines/latest")
                .param("fixtureId", "1549671")
                .param("market", "X1X2")
                .param("asOf", at.toString())
                .param("bookmakerId", "BET365")
                .param("maxAge", "PT5M"),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.lines[0].fixture_id").value("1549671"))
            .andExpect(jsonPath("$.lines[0].bookmaker_id").value("BET365"))
            .andExpect(jsonPath("$.lines[0].market").value("X1X2"))
            .andExpect(jsonPath("$.lines[0].line").doesNotExist())
            .andExpect(jsonPath("$.lines[0].at").value(at.toString()))
            .andExpect(jsonPath("$.lines[0].odds.AWAY").value("3.30"))

        val query = latestQuery
        assertNotNull(query)
        assertEquals(fixture, query!!.fixtureId)
        assertEquals(LineMarket.X1X2, query.market)
        assertEquals(BookmakerId("BET365"), query.bookmakerId)
        assertEquals(at, query.asOf)
        assertEquals(java.time.Duration.ofMinutes(5), query.maxAge)
    }

    @Test
    fun `history принимает диапазон и возвращает пустой массив как 200`() {
        val from = Instant.parse("2018-08-04T00:00:00Z")
        val to = Instant.parse("2018-08-05T00:00:00Z")
        mockMvc.perform(
            get("/api/lines/history")
                .param("fixtureId", "1549671")
                .param("market", "X1X2")
                .param("from", from.toString())
                .param("to", to.toString())
                .param("bookmakerId", "BET365"),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.lines[0].odds.HOME").value("2.25"))
        val query = historyQuery
        assertNotNull(query)
        assertEquals(from, query!!.from)
        assertEquals(to, query.to)
        assertEquals(LineMarket.X1X2, query.market)

        historyResult = emptyList()
        mockMvc.perform(
            get("/api/lines/history")
                .param("fixtureId", "1549671")
                .param("market", "X1X2")
                .param("from", from.toString())
                .param("to", to.toString()),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.lines").isArray)
            .andExpect(jsonPath("$.lines").isEmpty)
    }

    @Test
    fun `ошибки параметров дают 400 с JSON error`() {
        mockMvc.perform(get("/api/lines/latest").param("market", "X1X2").param("asOf", at.toString()))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").exists())

        mockMvc.perform(
            get("/api/lines/latest")
                .param("fixtureId", "1549671")
                .param("market", "UNKNOWN")
                .param("asOf", at.toString()),
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").exists())

        mockMvc.perform(
            get("/api/lines/latest")
                .param("fixtureId", "1549671")
                .param("market", "X1X2")
                .param("asOf", "not-a-date"),
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").exists())

        mockMvc.perform(
            get("/api/lines/latest")
                .param("fixtureId", "1549671")
                .param("market", "X1X2")
                .param("asOf", at.toString())
                .param("line", "2.5"),
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").exists())
    }
}

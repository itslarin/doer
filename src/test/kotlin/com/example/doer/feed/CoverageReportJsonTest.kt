package com.example.doer.feed

import com.example.doer.shared.BookmakerId
import com.example.doer.shared.Market
import com.example.doer.shared.Snapshot
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path

class CoverageReportJsonTest {
    private val schemaText =
        listOf(
            Path.of("openspec/changes/refine-archive-run/design/coverage-report.schema.json"),
            Path.of("openspec/changes/archive/2026-12-25-refine-archive-run/design/coverage-report.schema.json"),
        ).first { Files.exists(it) }.let { Files.readString(it) }

    private fun report(): CoverageReport = CoverageReport(
        rows = listOf(
            CoverageRow(
                leagueCode = "E0",
                season = "2425",
                market = Market.X1X2,
                bookmaker = BookmakerId("PINNACLE"),
                snapshot = Snapshot.CLOSING,
                matchesTotal = 380,
                matchesWithQuote = 350,
                share = BigDecimal("0.921053"),
                clvEligibleShare = BigDecimal("0.921053"),
            ),
            CoverageRow(
                leagueCode = "E0",
                season = "1819",
                market = Market.X1X2,
                bookmaker = BookmakerId("MARKET_AVG"),
                snapshot = Snapshot.PREMATCH,
                matchesTotal = 380,
                matchesWithQuote = 380,
                share = BigDecimal("1.000000"),
                clvEligibleShare = BigDecimal("0.000000"),
            ),
        ),
        seasonClv = listOf(
            SeasonClvCoverage("2425", 380, 350, BigDecimal("0.921053"), BigDecimal("0.078947")),
            SeasonClvCoverage("1819", 380, 0, BigDecimal("0.000000"), BigDecimal("1.000000")),
        ),
        seasonMarketClv = listOf(
            SeasonMarketClvCoverage("2425", Market.X1X2, 380, 350, BigDecimal("0.921053"), BigDecimal("0.078947")),
            SeasonMarketClvCoverage("1819", Market.X1X2, 380, 0, BigDecimal("0.000000"), BigDecimal("1.000000")),
        ),
    )

    @Test
    fun `encode детерминирован, сортирует массивы и соответствует схеме`() {
        val first = CoverageReportJson.encode(report())
        val second = CoverageReportJson.encode(report())
        assertEquals(first, second)
        assertEquals("coverage-report-v1", JsonPath.read<String>(first, "$.schema_version"))
        assertEquals(
            listOf("1819", "2425"),
            JsonPath.read<List<String>>(first, "$.season_clv[*].season"),
        )
        assertEquals(
            listOf("1819", "2425"),
            JsonPath.read<List<String>>(first, "$.season_market_clv[*].season"),
        )
        val rows = JsonPath.read<List<Map<String, Any>>>(first, "$.rows")
        assertEquals(listOf("1819", "2425"), rows.map { it["season"] })
        assertEquals("0.921053", rows[1]["share"])
        assertEquals("350", rows[1]["matches_with_quote"].toString())

        val schemaKeys = JsonPath.read<Map<String, Any>>(schemaText, "$.properties").keys
        val actualKeys = JsonPath.read<Map<String, Any>>(first, "$").keys
        assertTrue(schemaKeys.containsAll(actualKeys))
        assertTrue(actualKeys.containsAll(listOf("schema_version", "rows", "season_clv", "season_market_clv")))
    }
}

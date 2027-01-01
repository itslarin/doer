package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.application.BuildCoverageReport
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Snapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.LocalDate

class CoverageReportTest {

    @TempDir
    lateinit var tempDir: Path

    private val marketAvg = BookmakerId("MARKET_AVG")
    private val pinnacle = BookmakerId("PINNACLE")

    private fun loadedEnv(): FeedTestSupport.Env {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        FeedTestSupport.registerBbSample(env.registry)
        env.loader.load(
            url = "https://example.test/E0-2425.csv",
            bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        env.loader.load(
            url = "https://example.test/E0-1819.csv",
            bytes = FeedTestSupport.fixtureBytes("E0-1819-sample.csv"),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "1819",
        )
        return env
    }

    private fun assertShare(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual), "ожидалось $expected, получено $actual")
    }

    private fun CoverageReport.row(
        season: String,
        market: Market,
        bookmaker: BookmakerId,
        snapshot: Snapshot,
    ) = rows.single {
        it.season == season && it.market == market && it.bookmaker == bookmaker && it.snapshot == snapshot
    }

    @Test
    fun `отчёт строится по лиге, сезону, рынку, источнику и снимку`() {
        val env = loadedEnv()
        val report = BuildCoverageReport(env.store).build()

        assertEquals(7, report.rows.size)
        assertTrue(report.rows.all { it.leagueCode == "E0" })

        val avgPrematch = report.row("2425", Market.X1X2, marketAvg, Snapshot.PREMATCH)
        assertEquals(3, avgPrematch.matchesTotal)
        assertEquals(3, avgPrematch.matchesWithQuote)
        assertShare("1.0", avgPrematch.share)

        val avgClosing = report.row("2425", Market.X1X2, marketAvg, Snapshot.CLOSING)
        assertEquals(3, avgClosing.matchesWithQuote)
        val ouPrematch = report.row("2425", Market.OU_2_5, marketAvg, Snapshot.PREMATCH)
        assertEquals(3, ouPrematch.matchesWithQuote)
        val ouClosing = report.row("2425", Market.OU_2_5, marketAvg, Snapshot.CLOSING)
        assertEquals(3, ouClosing.matchesWithQuote)

        val bbPrematch = report.row("1819", Market.X1X2, marketAvg, Snapshot.PREMATCH)
        assertEquals(2, bbPrematch.matchesTotal)
        assertEquals(2, bbPrematch.matchesWithQuote)
        assertShare("1.0", bbPrematch.share)
        assertTrue(report.rows.none { it.season == "1819" && it.snapshot == Snapshot.CLOSING })
        assertTrue(report.rows.none { it.season == "1819" && it.bookmaker == pinnacle })
    }

    @Test
    fun `Pinnacle closing - доля покрытия и clv_eligible_share по строке и по сезону`() {
        val env = loadedEnv()
        val report = BuildCoverageReport(env.store).build()

        val psl = report.row("2425", Market.X1X2, pinnacle, Snapshot.CLOSING)
        assertEquals(3, psl.matchesTotal)
        assertEquals(2, psl.matchesWithQuote)
        assertShare("0.666667", psl.share)
        assertShare("0.666667", psl.clvEligibleShare)

        val ouAvg = report.row("2425", Market.OU_2_5, marketAvg, Snapshot.CLOSING)
        assertShare("1.0", ouAvg.share)
        assertShare("0.0", ouAvg.clvEligibleShare)
        assertTrue(ouAvg.clvEligibleShare.compareTo(BigDecimal.ZERO) == 0)

        val x1x2Avg = report.row("2425", Market.X1X2, marketAvg, Snapshot.CLOSING)
        assertShare("0.666667", x1x2Avg.clvEligibleShare)

        val season2425 = report.seasonClv.single { it.season == "2425" }
        assertEquals(3, season2425.matchesTotal)
        assertEquals(2, season2425.matchesClvEligible)
        assertShare("0.666667", season2425.clvEligibleShare)
        assertShare("0.333333", season2425.excludedFromClvShare)

        val season1819 = report.seasonClv.single { it.season == "1819" }
        assertEquals(2, season1819.matchesTotal)
        assertEquals(0, season1819.matchesClvEligible)
        assertShare("0.0", season1819.clvEligibleShare)
        assertShare("1.0", season1819.excludedFromClvShare)

        val x1x2 = report.seasonMarketClv.single { it.season == "2425" && it.market == Market.X1X2 }
        assertEquals(3, x1x2.matchesTotal)
        assertEquals(2, x1x2.matchesClvEligible)
        assertShare("0.666667", x1x2.clvEligibleShare)
        assertShare("0.333333", x1x2.excludedFromClvShare)
        val ou = report.seasonMarketClv.single { it.season == "2425" && it.market == Market.OU_2_5 }
        assertEquals(0, ou.matchesClvEligible)
        assertShare("1.0", ou.excludedFromClvShare)
    }

    @Test
    fun `Pinnacle closing OU 2 5 даёт clvEligibleShare и покрытие по рынку`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 11), "Gamma", "Delta")
        val header = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR," +
            "AvgH,AvgD,AvgA,AvgCH,AvgCD,AvgCA,Avg>2.5,Avg<2.5,AvgC>2.5,AvgC<2.5," +
            "PSCH,PSCD,PSCA,PC>2.5,PC<2.5"
        val avg = "2.00,3.50,4.00,2.10,3.40,3.80,1.90,1.90,1.95,1.85"
        val bytes = FeedTestSupport.csv(
            header,
            "E0,10/08/24,15:00,Alpha,Beta,1,0,H,$avg,2.05,3.50,4.00,2.05,1.85",
            "E0,11/08/24,15:00,Gamma,Delta,1,0,H,$avg,,,,,",
        )
        env.loader.load(
            url = "https://example.test/E0-pc-coverage.csv",
            bytes = bytes,
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        val report = BuildCoverageReport(env.store).build()
        val pinnacleOu = report.row("2425", Market.OU_2_5, pinnacle, Snapshot.CLOSING)
        assertEquals(2, pinnacleOu.matchesTotal)
        assertEquals(1, pinnacleOu.matchesWithQuote)
        assertShare("0.5", pinnacleOu.share)
        assertShare("0.5", pinnacleOu.clvEligibleShare)

        val ou = report.seasonMarketClv.single { it.season == "2425" && it.market == Market.OU_2_5 }
        assertEquals(2, ou.matchesTotal)
        assertEquals(1, ou.matchesClvEligible)
        assertShare("0.5", ou.clvEligibleShare)
        assertShare("0.5", ou.excludedFromClvShare)
    }

    @Test
    fun `матч без Pinnacle closing непригоден для CLV, но остаётся в покрытии ROI`() {
        val env = loadedEnv()
        val report = BuildCoverageReport(env.store).build()
        val ipswich = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Ipswich", "Liverpool")
        assertNotNull(ipswich)

        val quotes = env.store.quotes(ipswich!!, FeedTestSupport.AFTER_ALL)
        assertTrue(quotes.isNotEmpty(), "матч без Pinnacle closing остаётся пригодным для ROI")
        assertFalse(quotes.any { it.clvEligible }, "матч помечен непригодным для CLV")
        assertTrue(quotes.none { it.bookmakerId == pinnacle })

        val avgRows = report.rows.filter {
            it.season == "2425" && it.bookmaker == marketAvg && it.matchesWithQuote == 3
        }
        assertEquals(4, avgRows.size, "строки покрытия ROI включают все 3 матча сезона")
    }
}

package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.application.LoadStatus

import com.example.doer.feed.soccer.internal.application.InPlayHistory
import com.example.doer.feed.soccer.internal.configuration.FeedProperties
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate

class ConservativeAsOfTest {

    @TempDir
    lateinit var tempDir: Path

    private val kickoff: Instant = Instant.parse("2024-08-10T14:00:00Z") // 15:00 Europe/London (BST)

    @Test
    fun `по умолчанию lookback 72, PREMATCH as_of = kickoff - lookback и as_of_known=false`() {
        assertEquals(72, FeedProperties().prematchLookbackHours)
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            "https://example.test/E0.csv",
            FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        val fixture = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!
        val quotes = env.store.quotes(fixture, FeedTestSupport.AFTER_ALL)
        val prematch = quotes.first {
            it.bookmakerId == BookmakerId("MARKET_AVG") && it.market == Market.X1X2 &&
                it.snapshot == Snapshot.PREMATCH && it.selection == Selection.HOME
        }
        assertEquals(kickoff.minusSeconds(72 * 3600), prematch.asOf)
        assertFalse(prematch.asOfKnown)
        assertEquals(72, prematch.lookbackHoursApplied)

        val closing = quotes.first {
            it.bookmakerId == BookmakerId("MARKET_AVG") && it.market == Market.X1X2 &&
                it.snapshot == Snapshot.CLOSING && it.selection == Selection.HOME
        }
        assertEquals(kickoff, closing.asOf)
        assertTrue(closing.asOfKnown)
        assertNull(closing.lookbackHoursApplied)
    }

    @Test
    fun `lookback конфигурируемый - 48ч сдвигает as_of PREMATCH`() {
        val env = FeedTestSupport.env(tempDir, FeedProperties(prematchLookbackHours = 48))
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            "https://example.test/E0.csv",
            FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        val fixture = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!
        val prematch = env.store.quotes(fixture, FeedTestSupport.AFTER_ALL).first {
            it.bookmakerId == BookmakerId("MARKET_AVG") && it.market == Market.OU_2_5 &&
                it.snapshot == Snapshot.PREMATCH && it.selection == Selection.OVER
        }
        assertEquals(kickoff.minusSeconds(48 * 3600), prematch.asOf)
        assertEquals(48, prematch.lookbackHoursApplied)
        assertFalse(prematch.asOfKnown)
    }

    @Test
    fun `reparse из сохранённого сырья с lookback 120 меняет as_of PREMATCH`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            "https://example.test/E0.csv",
            FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        val source = env.store.sources().single()
        val reparsed = env.loader.reparse(
            fileId = source.fileId,
            parserVersion = "feed-csv-v1-lb120",
            lookbackHours = 120,
        )
        assertEquals(LoadStatus.LOADED, reparsed.status)
        assertEquals(3, reparsed.acceptedFixtures)

        val fixture = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!
        val prematch = env.store.quotes(fixture, FeedTestSupport.AFTER_ALL).first {
            it.bookmakerId == BookmakerId("MARKET_AVG") && it.market == Market.X1X2 &&
                it.snapshot == Snapshot.PREMATCH && it.selection == Selection.HOME
        }
        assertEquals(kickoff.minusSeconds(120 * 3600), prematch.asOf)
        assertEquals(120, prematch.lookbackHoursApplied)
    }

    @Test
    fun `внутриигровая история недоступна и не интерполируется`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            "https://example.test/E0.csv",
            FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        val fixture = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!
        val history = env.store.inPlayHistory(fixture, kickoff.plusSeconds(3600))
        assertEquals(InPlayHistory.Unavailable("гранулярность недоступна"), history)
    }
}

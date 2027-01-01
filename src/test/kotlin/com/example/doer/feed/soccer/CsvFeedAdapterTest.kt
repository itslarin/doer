package com.example.doer.feed.soccer

import com.example.doer.feed.QuarantineReason

import com.example.doer.feed.soccer.FeedTestSupport
import com.example.doer.feed.soccer.FeedTestSupport.Env
import com.example.doer.feed.soccer.internal.application.LoadStatus
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class CsvFeedAdapterTest {

    @TempDir
    lateinit var tempDir: Path

    private fun fixtureId(env: Env, date: LocalDate, home: String, away: String): FixtureId =
        env.catalog.resolve("soccer", "E0", date, home, away)
            ?: error("фикстура не зарегистрирована: $home — $away")

    @Test
    fun `AVG схема - 1X2 и OU 2_5, PREMATCH и CLOSING, Pinnacle closing`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)

        val result = env.loader.load(
            url = "https://example.test/E0.csv",
            bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        assertEquals(LoadStatus.LOADED, result.status)
        assertEquals(3, result.acceptedFixtures)
        assertEquals(0, result.quarantined)

        val manUtd = fixtureId(env, LocalDate.of(2024, 8, 10), "Man United", "Fulham")
        val manQuotes = env.store.quotes(manUtd, FeedTestSupport.AFTER_ALL)
        assertEquals(13, manQuotes.size)
        assertTrue(manQuotes.filter { it.market == Market.X1X2 }.all { it.clvEligible })
        assertTrue(manQuotes.filter { it.market == Market.OU_2_5 }.none { it.clvEligible })
        assertEquals(
            setOf(
                Market.X1X2 to Snapshot.PREMATCH,
                Market.X1X2 to Snapshot.CLOSING,
                Market.OU_2_5 to Snapshot.PREMATCH,
                Market.OU_2_5 to Snapshot.CLOSING,
            ),
            manQuotes.filter { it.bookmakerId == BookmakerId("MARKET_AVG") }
                .map { it.market to it.snapshot }.toSet(),
        )
        assertEquals(
            3,
            manQuotes.count {
                it.bookmakerId == BookmakerId("PINNACLE") && it.market == Market.X1X2 &&
                    it.snapshot == Snapshot.CLOSING
            },
        )
        val homePrematch = manQuotes.single {
            it.bookmakerId == BookmakerId("MARKET_AVG") && it.market == Market.X1X2 &&
                it.snapshot == Snapshot.PREMATCH && it.selection == Selection.HOME
        }
        assertEquals(0, BigDecimal("2.00").compareTo(homePrematch.odds))

        val ipswich = fixtureId(env, LocalDate.of(2024, 8, 10), "Ipswich", "Liverpool")
        val ipswichQuotes = env.store.quotes(ipswich, FeedTestSupport.AFTER_ALL)
        assertEquals(10, ipswichQuotes.size)
        assertTrue(ipswichQuotes.none { it.bookmakerId == BookmakerId("PINNACLE") })
        assertTrue(ipswichQuotes.none { it.clvEligible })
    }

    @Test
    fun `BB схема - только PREMATCH, без closing и CLV`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerBbSample(env.registry)

        val result = env.loader.load(
            url = "https://example.test/E0-1819.csv",
            bytes = FeedTestSupport.fixtureBytes("E0-1819-sample.csv"),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "1819",
        )

        assertEquals(LoadStatus.LOADED, result.status)
        assertEquals(2, result.acceptedFixtures)
        assertEquals(0, result.quarantined)

        val arsenal = env.catalog.resolve("soccer", "E0", LocalDate.of(2018, 8, 11), "Arsenal", "Man City")!!
        val quotes = env.store.quotes(arsenal, FeedTestSupport.AFTER_ALL)
        assertEquals(5, quotes.size)
        assertTrue(quotes.all { it.snapshot == Snapshot.PREMATCH })
        assertTrue(quotes.all { it.bookmakerId == BookmakerId("MARKET_AVG") })
        assertTrue(quotes.none { it.clvEligible })
        assertEquals(setOf(Selection.HOME, Selection.DRAW, Selection.AWAY, Selection.OVER, Selection.UNDER), quotes.map { it.selection }.toSet())
    }

    @Test
    fun `пустое Time - 23 - 59 Europe London, признак и летнее-зимнее смещение без переноса даты`() {
        val env = FeedTestSupport.env(tempDir)
        val zone = ZoneId.of("Europe/London")
        val summerDate = LocalDate.of(2024, 8, 10)
        val winterDate = LocalDate.of(2025, 1, 10)
        FeedTestSupport.registerFixture(env.registry, "E0", summerDate, "Summer Home", "Summer Away")
        FeedTestSupport.registerFixture(env.registry, "E0", winterDate, "Winter Home", "Winter Away")
        FeedTestSupport.registerFixture(env.registry, "E0", winterDate, "Timed Home", "Timed Away")

        val header = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR,AvgH,AvgD,AvgA,AvgCH,AvgCD,AvgCA,Avg>2.5,Avg<2.5,AvgC>2.5,AvgC<2.5,PSCH,PSCD,PSCA"
        val odds = "1,0,H,2.00,3.50,4.00,2.10,3.40,3.80,1.90,1.90,1.95,1.85,2.05,3.50,4.00"
        val bytes = FeedTestSupport.csv(
            header,
            "E0,10/08/24,,Summer Home,Summer Away,$odds",
            "E0,10/01/25,,Winter Home,Winter Away,$odds",
            "E0,10/01/25,15:00,Timed Home,Timed Away,$odds",
        )

        val result = env.loader.load(
            url = "https://example.test/E0-time.csv",
            bytes = bytes,
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        assertEquals(LoadStatus.LOADED, result.status)
        assertEquals(3, result.acceptedFixtures)

        fun fixture(league: String, date: LocalDate, home: String, away: String) =
            env.store.activeFixtures().single {
                it.fixtureId == env.catalog.resolve("soccer", league, date, home, away)
            }

        val summerMissing = fixture("E0", summerDate, "Summer Home", "Summer Away")
        assertTrue(summerMissing.kickoffTimeMissing)
        assertEquals(Instant.parse("2024-08-10T22:59:00Z"), summerMissing.kickoff) // BST
        assertEquals(summerDate, ZonedDateTime.ofInstant(summerMissing.kickoff, zone).toLocalDate())

        val winterMissing = fixture("E0", winterDate, "Winter Home", "Winter Away")
        assertTrue(winterMissing.kickoffTimeMissing)
        assertEquals(Instant.parse("2025-01-10T23:59:00Z"), winterMissing.kickoff) // GMT
        assertEquals(winterDate, ZonedDateTime.ofInstant(winterMissing.kickoff, zone).toLocalDate())

        val winterTimed = fixture("E0", winterDate, "Timed Home", "Timed Away")
        assertFalse(winterTimed.kickoffTimeMissing)
        assertEquals(Instant.parse("2025-01-10T15:00:00Z"), winterTimed.kickoff) // GMT
    }

    @Test
    fun `PC 2 5 маппится в Pinnacle closing OU и помечает рынок clvEligible`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        val header = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR," +
            "AvgH,AvgD,AvgA,AvgCH,AvgCD,AvgCA,Avg>2.5,Avg<2.5,AvgC>2.5,AvgC<2.5," +
            "PSCH,PSCD,PSCA,PC>2.5,PC<2.5"
        val row = "E0,10/08/24,15:00,Alpha,Beta,1,0,H," +
            "2.00,3.50,4.00,2.10,3.40,3.80,1.90,1.90,1.95,1.85," +
            "2.05,3.50,4.00,2.05,1.85"
        val result = env.loader.load(
            url = "https://example.test/E0-pc.csv",
            bytes = FeedTestSupport.csv(header, row),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        assertEquals(LoadStatus.LOADED, result.status)
        assertEquals(1, result.acceptedFixtures)
        assertEquals(0, result.quarantined)

        val fixture = fixtureId(env, LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        val kickoff = env.store.kickoff(fixture)!!
        val quotes = env.store.quotes(fixture, FeedTestSupport.AFTER_ALL)
        assertEquals(15, quotes.size)
        val pinnacleOu = quotes.filter {
            it.bookmakerId == BookmakerId("PINNACLE") &&
                it.market == Market.OU_2_5 &&
                it.snapshot == Snapshot.CLOSING
        }
        assertEquals(2, pinnacleOu.size)
        assertEquals(
            mapOf(Selection.OVER to BigDecimal("2.05"), Selection.UNDER to BigDecimal("1.85")),
            pinnacleOu.associate { it.selection to it.odds },
        )
        assertTrue(pinnacleOu.all { it.asOf == kickoff && it.asOfKnown })
        assertTrue(quotes.filter { it.market == Market.OU_2_5 }.all { it.clvEligible })
        assertTrue(quotes.filter { it.market == Market.X1X2 }.all { it.clvEligible })
    }

    @Test
    fun `пустые PC пропускаются, неполная или невалидная пара уходит в карантин`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        val header = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR," +
            "AvgH,AvgD,AvgA,AvgCH,AvgCD,AvgCA,Avg>2.5,Avg<2.5,AvgC>2.5,AvgC<2.5," +
            "PSCH,PSCD,PSCA,PC>2.5,PC<2.5"
        val avg = "2.00,3.50,4.00,2.10,3.40,3.80,1.90,1.90,1.95,1.85"
        val bytes = FeedTestSupport.csv(
            header,
            "E0,10/08/24,15:00,Alpha,Beta,1,0,H,$avg,,,,,",
            "E0,11/08/24,15:00,Gamma,Delta,1,0,H,$avg,,,,2.05,",
            "E0,12/08/24,15:00,Echo,Foxtrot,1,0,H,$avg,,,,0,1.90",
            "E0,13/08/24,15:00,Golf,Hotel,1,0,H,$avg,,,,2.60,1.84",
        )
        val result = env.loader.load(
            url = "https://example.test/E0-pc-invalid.csv",
            bytes = bytes,
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        assertEquals(LoadStatus.LOADED, result.status)
        assertEquals(1, result.acceptedFixtures)
        assertEquals(3, result.quarantined)
        assertEquals(
            setOf(
                QuarantineReason.MISSING_SELECTION,
                QuarantineReason.ODDS_OUT_OF_RANGE,
                QuarantineReason.OVERROUND_IMPLAUSIBLE,
            ),
            env.quarantine.entries().map { it.reason }.toSet(),
        )
        val fixture = fixtureId(env, LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        val quotes = env.store.quotes(fixture, FeedTestSupport.AFTER_ALL)
        assertEquals(10, quotes.size)
        assertTrue(quotes.none { it.bookmakerId == BookmakerId("PINNACLE") })
        assertTrue(quotes.none { it.clvEligible })
    }

    @Test
    fun `BOM и битая строка - BOM читается, битая строка в карантин без тихого исправления`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        val validWithBom = FeedTestSupport.withBom(FeedTestSupport.fixtureBytes("E0-2425-sample.csv"))

        val withBom = env.loader.load(
            url = "https://example.test/E0-bom.csv",
            bytes = validWithBom,
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        assertEquals(LoadStatus.LOADED, withBom.status)
        assertEquals(3, withBom.acceptedFixtures)

        val envBroken = FeedTestSupport.env(tempDir.resolve("broken"))
        FeedTestSupport.registerAvgSample(envBroken.registry)
        val header = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR,AvgH,AvgD,AvgA,AvgCH,AvgCD,AvgCA,Avg>2.5,Avg<2.5,AvgC>2.5,AvgC<2.5,PSCH,PSCD,PSCA"
        val row = "E0,10/08/24,15:00,Man United,Fulham,1,0,H,2.00,3.50,4.00,2.10,3.40,3.80,1.90,1.90,1.95,1.85,2.05,3.50,4.00"
        val truncated = "E0,18/08/24,15:00,Chelsea,Everton"
        val bytes = FeedTestSupport.csv(header, row, truncated).let(FeedTestSupport::withBom)

        val result = envBroken.loader.load(
            url = "https://example.test/E0-broken.csv",
            bytes = bytes,
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        assertEquals(LoadStatus.LOADED, result.status)
        assertEquals(1, result.acceptedFixtures)
        assertEquals(1, result.quarantined)
        val entry = envBroken.quarantine.entries().single()
        assertEquals("row-3", entry.rowRef)
        assertEquals(QuarantineReason.MISSING_SELECTION, entry.reason)
        assertEquals(
            listOf(fixtureId(envBroken, LocalDate.of(2024, 8, 10), "Man United", "Fulham")),
            envBroken.store.fixtures("2425"),
        )
    }
}

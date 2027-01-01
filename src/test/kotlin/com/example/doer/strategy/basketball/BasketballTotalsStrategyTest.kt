package com.example.doer.strategy.basketball

import com.example.doer.strategy.basketball.internal.application.BasketballTotalsPaceStrategy
import com.example.doer.strategy.basketball.internal.domain.BasketballConsensusTotalsSelector
import com.example.doer.strategy.basketball.internal.adapter.outbound.json.BasketballTotalsPaceConfigJson
import com.example.doer.feed.basketball.BasketballTestData
import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.shared.basketball.Period
import com.example.doer.feed.basketball.BasketballArchiveLoader
import com.example.doer.feed.basketball.BasketballFeedFeatureSource
import com.example.doer.feed.basketball.BasketballFeedStore
import com.example.doer.shared.basketball.BasketballQuote
import com.example.doer.validate.basketball.BasketballArchiveRunRequest
import com.example.doer.validate.basketball.BasketballArchiveRunner
import com.example.doer.risk.RiskConstitution
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.MarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import com.example.doer.shared.VenueId
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingDescriptor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class BasketballTotalsStrategyTest {
    private val kickoff = Instant.parse("2026-01-10T00:00:00Z")
    private val fixture = FixtureId("nba-2025-26-1001")
    private val validJson = """{"descriptor":{"name":"basketball-totals-pace-ou","version":"v0"},"params":{"window_matches":10,"shrinkage_matches":5,"home_factor":"1.0","sigma":"20.0","min_edge":"0.05","min_consensus_bookmakers":1}}"""
    private val config = BasketballTotalsPaceConfigJson.decode(validJson)

    private fun quote(
        line: String,
        selection: Selection,
        bookmaker: String,
        odds: String,
        fixtureId: FixtureId = fixture,
        at: Instant = kickoff,
    ) = BasketballQuote(
        bookmakerId = BookmakerId(bookmaker),
        fixtureId = fixtureId,
        market = BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal(line)),
        selection = selection,
        snapshot = Snapshot.CLOSING,
        odds = BigDecimal(odds),
        kickoff = at,
        asOf = at,
        asOfKnown = true,
    )

    private fun quotesForLine(line: String, books: List<Triple<String, String, String>>, fixtureId: FixtureId = fixture, at: Instant = kickoff): List<BasketballQuote> =
        books.flatMap { (book, over, under) ->
            listOf(
                quote(line, Selection.OVER, book, over, fixtureId, at),
                quote(line, Selection.UNDER, book, under, fixtureId, at),
            )
        }

    @Test
    fun `конфигурация тотала явная, без дефолтов и круговая`() {
        assertEquals("basketball-totals-pace-ou", config.name)
        assertEquals(10, config.windowMatches)
        assertEquals(5, config.shrinkageMatches)
        assertEquals(0, BigDecimal("1.0").compareTo(config.homeFactor))
        assertEquals(0, BigDecimal("20.0").compareTo(config.sigma))
        assertEquals(0, BigDecimal("0.05").compareTo(config.minEdge))
        assertEquals(1, config.minConsensusBookmakers)
        val encoded = BasketballTotalsPaceConfigJson.encode(config)
        assertEquals(config, BasketballTotalsPaceConfigJson.decode(encoded))
        assertFalse(encoded.contains("produces_evidence"))
        assertEquals(config, BasketballStrategyConfigs.decode(validJson) as BasketballTotalsPaceConfig)

        listOf(
            validJson.replace("\"window_matches\":10", "\"window_matches\":0"),
            validJson.replace("\"sigma\":\"20.0\"", "\"sigma\":\"0\""),
            validJson.replace("\"min_edge\":\"0.05\"", "\"min_edge\":\"1.0\""),
            validJson.replace("\"min_consensus_bookmakers\":1", "\"min_consensus_bookmakers\":0"),
            validJson.replace("\"params\":{", "\"params\":{\"extra\":1,"),
            validJson.replace("\"params\":{", "\"produces_evidence\":true,\"params\":{"),
            validJson.replace("basketball-totals-pace-ou", "unknown"),
        ).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                BasketballStrategyConfigs.decode(invalid)
            }
        }
    }

    @Test
    fun `консенсус выбирает линию с максимумом книг, средние кэфы и min книг`() {
        val quotes = quotesForLine(
            "220.5",
            listOf(
                Triple("Bet365", "1.90", "1.95"),
                Triple("1xbet", "2.00", "1.90"),
                Triple("888Sport", "1.95", "1.95"),
            ),
        ) + quotesForLine(
            "221.5",
            listOf(Triple("Betano", "1.90", "1.90")),
        )
        val selector = BasketballConsensusTotalsSelector(1)
        val selected = selector.select(fixture, quotes, kickoff)!!
        assertEquals("basketball:totals:ft:220.5", selected.market.toMarketKey().value)
        assertEquals(3, selected.bookmakers.size)
        assertEquals(0, BigDecimal("1.95").compareTo(selected.overOdds))
        assertEquals(0, BigDecimal("1.933333").compareTo(selected.underOdds))

        val strict = BasketballConsensusTotalsSelector(4)
        assertNull(strict.select(fixture, quotes, kickoff))
        assertNull(BasketballConsensusTotalsSelector(1).select(fixture, quotesForLine("220", listOf(Triple("Bet365", "1.9", "1.9"))), kickoff))
        assertNull(BasketballConsensusTotalsSelector(1).select(fixture, quotes, kickoff.minusSeconds(1)))
    }

    @Test
    fun `модель считает нормальную вероятность, выбирает сторону и не ставит ниже min_edge`() {
        val features = BasketballTotalsFeatures(
            fixtureId = fixture,
            leagueAverageTotal = BigDecimal("220"),
            home = BasketballTeamWindow(1, 140, 110),
            away = BasketballTeamWindow(1, 125, 110),
        )
        val featureSource = object : BasketballFeatureSource {
            override fun features(fixtureId: FixtureId, asOf: Instant) = features
        }
        val quotes = quotesForLine(
            "220.5",
            listOf(
                Triple("Bet365", "1.90", "1.95"),
                Triple("1xbet", "2.00", "1.90"),
                Triple("888Sport", "1.95", "1.95"),
            ),
        )
        val strategy = BasketballTotalsPaceStrategy(
            featureSource,
            config.copy(minEdge = BigDecimal("0.01")),
        )
        assertTrue(strategy.descriptor.producesEvidence)
        assertEquals("MARKET_AVG", strategy.priceSource.value)
        val assessment = strategy.assess(fixture, quotes, kickoff)!!
        assertEquals("basketball:totals:ft:220.5", assessment.market.toMarketKey().value)
        assertEquals(Selection.OVER, assessment.selection)
        assertTrue(assessment.fairProb > BigDecimal("0.5") && assessment.fairProb < BigDecimal.ONE)
        assertEquals(
            0,
            assessment.fairProb.multiply(BigDecimal("1.95")).subtract(BigDecimal.ONE).compareTo(assessment.edge),
        )
        val entry = strategy.entryPrice(fixture, assessment.market, assessment.selection, quotes, kickoff)!!
        assertEquals(0, BigDecimal("1.95").compareTo(entry.odds))
        assertEquals("MARKET_AVG", entry.bookmakerId.value)
        val underEntry = strategy.entryPrice(fixture, assessment.market, Selection.UNDER, quotes, kickoff)!!
        assertEquals(0, BigDecimal("1.933333").compareTo(underEntry.odds))
        assertNull(strategy.entryPrice(fixture, assessment.market, Selection.HOME, quotes, kickoff))

        val highEdge = BasketballTotalsPaceStrategy(featureSource, config.copy(minEdge = BigDecimal("0.99")))
        assertNull(highEdge.assess(fixture, quotes, kickoff))
        // целая линия не оценивается
        val integerQuotes = quotesForLine("220", listOf(Triple("Bet365", "1.9", "1.9"), Triple("1xbet", "1.9", "1.9"), Triple("888Sport", "1.9", "1.9")))
        val loose = BasketballTotalsPaceStrategy(featureSource, config.copy(minEdge = BigDecimal.ZERO))
        assertNull(loose.assess(fixture, integerQuotes, kickoff))
        assertNull(loose.entryPrice(fixture, BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("220")), Selection.OVER, integerQuotes, kickoff))
    }

    @Test
    fun `PIT-фичи учитывают offset раскрытия результата и не видят текущий и будущий матч`() {
        val events = BasketballTestData.eventsCsv(
            BasketballTestData.event(eventId = "1001", kickoff = "2026-01-01T00:00:00Z", home = "Boston Celtics", away = "New York Knicks", homeScore = "110", awayScore = "100", result = "home"),
            BasketballTestData.event(eventId = "1002", kickoff = "2026-01-02T00:00:00Z", home = "Miami Heat", away = "Utah Jazz", homeScore = "120", awayScore = "110", result = "home"),
            BasketballTestData.event(eventId = "1003", kickoff = "2026-01-03T06:00:00Z", home = "Boston Celtics", away = "Miami Heat", homeScore = "100", awayScore = "90", result = "home"),
        )
        val loaded = BasketballArchiveLoader().load(events, BasketballTestData.oddsCsv())
        val store = BasketballFeedStore(loaded)
        val current = FixtureId("nba-2025-26-1003")
        val asOf = Instant.parse("2026-01-03T06:00:00Z")
        val source = BasketballFeedFeatureSource(store, settlementOffsetHours = 48, windowMatches = 10)
        val features = source.features(current, asOf)!!
        // 1001 раскрыт (Jan 1 + 48h <= Jan 3 06:00), 1002 ещё нет (Jan 4), 1003 — текущий
        assertEquals(0, BigDecimal("210").compareTo(features.leagueAverageTotal))
        assertEquals(1, features.home.matches)
        assertEquals(110L, features.home.pointsFor)
        assertEquals(100L, features.home.pointsAgainst)
        assertEquals(0, features.away.matches)
        assertNull(source.features(current, asOf.minusSeconds(3600 * 25))) // 1001 еще не раскрыт
    }

    @Test
    fun `реальный архив - стратегия тотала даёт ставки по полуцелым линиям с MARKET_AVG`() {
        val dir = Path.of("data/basketball/odds-api-io-2025-26")
        val account = AccountId("acc-totals")
        val venue = VenueId("PAPER")
        val request = BasketballArchiveRunRequest(
            reportId = "totals-full-test",
            generatedAt = Instant.parse("2026-12-27T00:00:00Z"),
            accountId = account,
            bankroll = Money.of("300000"),
            genesisAt = Instant.parse("2025-12-01T00:00:00Z"),
            seasons = listOf("2025-26"),
            strategyConfig = config,
            stakingPolicy = AccountStakingPolicyConfig(
                account,
                StakingDescriptor("fixed-flat-fraction", "v1"),
                mapOf("fraction_of_available" to "0.005"),
            ),
            constitution = RiskConstitution(
                accountId = account,
                version = "totals-c-v1",
                maxStakeFractionOfAvailable = BigDecimal("0.05"),
                maxEventExposureFraction = BigDecimal("0.10"),
                maxDrawdownFraction = BigDecimal("0.50"),
                maxConcurrentOrders = 20,
                allowedVenues = setOf(venue),
                allowedMarkets = setOf(MarketKey("basketball:totals:ft:*")),
            ),
            settlementOffsetHours = 48,
            bootstrapSeed = 0,
            bootstrapReplicates = 30,
            policyVersion = "policy-v1",
            constitutionVersion = "totals-c-v1",
        )
        val result = BasketballArchiveRunner().run(
            Files.readAllBytes(dir.resolve("events.csv")),
            Files.readAllBytes(dir.resolve("closing_odds.csv")),
            request,
        )
        assertTrue(result.replay.summary.betsPlaced > 0, "модель должна дать paper-ставки")
        assertTrue(result.replay.bets.all { it.market.type == BasketballMarketType.TOTALS })
        assertTrue(result.replay.bets.all { it.market.line!!.remainder(BigDecimal.ONE).abs().compareTo(BigDecimal("0.5")) == 0 })
        assertTrue(result.replay.bets.any { it.bookmakerId.value == "MARKET_AVG" })
        assertEquals("MARKET_AVG", result.report.input.quoteBookmaker.value)
        assertTrue(result.report.input.strategy.producesEvidence)
        assertFalse(result.report.gateM1Evidence)
        assertNull(result.report.certificate)
        assertTrue(result.report.researchOnly)
        assertTrue(result.report.notice.contains("не доказательство"))
    }
}

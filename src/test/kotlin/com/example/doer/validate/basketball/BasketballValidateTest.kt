package com.example.doer.validate.basketball

import com.example.doer.validate.basketball.internal.domain.BasketballConsensusGroupKey
import com.example.doer.validate.basketball.internal.domain.BasketballConsensusClv
import com.example.doer.validate.basketball.internal.domain.BasketballMarginRemoval
import com.example.doer.validate.basketball.internal.domain.BasketballMarginMethod
import com.example.doer.validate.basketball.internal.domain.BasketballRoiScope
import com.example.doer.validate.basketball.internal.domain.BasketballReplayBet
import com.example.doer.validate.basketball.internal.domain.BasketballReplaySummary
import com.example.doer.validate.basketball.internal.domain.BasketballReplayResult
import com.example.doer.validate.basketball.internal.domain.BasketballValidationConfiguration
import com.example.doer.validate.basketball.internal.domain.BasketballStakingPolicyInfo
import com.example.doer.validate.basketball.internal.domain.BasketballValidationInput
import com.example.doer.validate.basketball.internal.application.BasketballReplayRunner
import com.example.doer.validate.basketball.internal.application.BasketballRiskConstitutionStore
import com.example.doer.validate.basketball.internal.application.BasketballValidationBuildInput
import com.example.doer.validate.basketball.internal.application.BasketballValidationReportBuilder
import com.example.doer.validate.basketball.internal.adapter.outbound.json.BasketballValidationReportJson
import com.example.doer.feed.basketball.BasketballTestData
import com.example.doer.shared.basketball.BasketballBetOutcome
import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.shared.basketball.Period
import com.example.doer.feed.basketball.BasketballArchiveLoader
import com.example.doer.feed.basketball.BasketballExclusionReason
import com.example.doer.feed.basketball.BasketballFeedLoadResult
import com.example.doer.feed.basketball.BasketballFeedStore
import com.example.doer.feed.basketball.DatasetProvenance
import com.example.doer.strategy.basketball.internal.adapter.outbound.json.BasketballStrategyConfigJson
import com.example.doer.strategy.basketball.BasketballStrategyDescriptor
import com.example.doer.strategy.basketball.internal.application.StubBasketballStrategy
import com.example.doer.exec.internal.adapter.outbound.paper.PaperVenueAdapter
import com.example.doer.ledger.internal.adapter.outbound.memory.InMemoryLedger
import com.example.doer.risk.internal.application.AccountRiskGate
import com.example.doer.risk.RiskConstitution
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.MarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.internal.application.DefaultStakingPolicyFactory
import com.example.doer.staking.StakingDescriptor
import com.example.doer.staking.StakingPolicyBinding
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import com.jayway.jsonpath.JsonPath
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

class BasketballValidateTest {
    private val account = AccountId("acc-bb")
    private val venue = VenueId("PAPER")
    private val kickoff = Instant.parse("2026-01-10T00:00:00Z")
    private val strategyConfig = BasketballStrategyConfigJson.decode(
        """{"descriptor":{"name":"stub-basketball-home-ml","version":"v0"},"quote_bookmaker":"Bet365","params":{}}""",
    )

    private fun mlOddsRows(
        eventId: String = "1001",
        kickoff: String = "2026-01-10T00:00:00Z",
        home: String = "Boston Celtics",
        away: String = "New York Knicks",
        books: List<String> = listOf("Bet365", "1xbet", "888Sport"),
    ): List<List<String>> = books.map { book ->
        BasketballTestData.odds(eventId = eventId, kickoff = kickoff, home = home, away = away, bookmaker = book)
    }

    private fun twoEventLoaded(): BasketballFeedLoadResult {
        val events = BasketballTestData.eventsCsv(
            BasketballTestData.event(eventId = "1001"),
            BasketballTestData.event(
                eventId = "1002",
                kickoff = "2026-01-11T00:00:00Z",
                home = "Miami Heat",
                away = "Utah Jazz",
            ),
        )
        val odds = mutableListOf<List<String>>()
        odds += mlOddsRows()
        odds += mlOddsRows(books = listOf("Bet365", "1xbet", "888Sport")).map {
            BasketballTestData.odds(eventId = "1001", bookmaker = it[11], market = "Totals", line = "220", priceHome = "", priceAway = "", priceOver = "1.90", priceUnder = "1.90")
        }
        odds += mlOddsRows(eventId = "1002", kickoff = "2026-01-11T00:00:00Z", home = "Miami Heat", away = "Utah Jazz", books = listOf("Bet365", "1xbet"))
        return BasketballArchiveLoader().load(events, BasketballTestData.oddsCsv(*odds.toTypedArray()))
    }

    @Test
    fun `двустороннее снятие маржи и консенсусные группы`() {
        val odds = mapOf(Selection.HOME to BigDecimal("1.90"), Selection.AWAY to BigDecimal("1.95"))
        val proportional = BasketballMarginRemoval.fair(BasketballMarginMethod.PROPORTIONAL, setOf(Selection.HOME, Selection.AWAY), odds)!!
        val shin = BasketballMarginRemoval.fair(BasketballMarginMethod.SHIN, setOf(Selection.HOME, Selection.AWAY), odds)!!
        assertEquals(0, BigDecimal.ONE.compareTo(proportional.values.fold(BigDecimal.ZERO) { a, v -> a + v }))
        assertEquals(0, BigDecimal.ONE.compareTo(shin.values.fold(BigDecimal.ZERO) { a, v -> a + v }))
        assertNull(BasketballMarginRemoval.fair(BasketballMarginMethod.SHIN, setOf(Selection.HOME, Selection.AWAY), mapOf(Selection.HOME to BigDecimal("1.9"))))
        assertNull(BasketballMarginRemoval.fair(BasketballMarginMethod.SHIN, setOf(Selection.HOME, Selection.AWAY), mapOf(Selection.HOME to BigDecimal("1.0"), Selection.AWAY to BigDecimal("2.0"))))

        val loaded = twoEventLoaded()
        val groups = BasketballConsensusClv().groups(loaded.quotes)
        val mlGroup = groups.getValue(BasketballConsensusGroupKey(FixtureId("nba-2025-26-1001"), BasketballMarketKey(BasketballMarketType.ML)))
        assertTrue(mlGroup.eligible)
        assertEquals(3, mlGroup.bookmakers.size)
        val totalsGroup = groups.getValue(
            BasketballConsensusGroupKey(
                FixtureId("nba-2025-26-1001"),
                BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("220")),
            ),
        )
        assertTrue(totalsGroup.eligible)
        val weakMl = groups.getValue(BasketballConsensusGroupKey(FixtureId("nba-2025-26-1002"), BasketballMarketKey(BasketballMarketType.ML)))
        assertFalse(weakMl.eligible)
        assertEquals(2, weakMl.bookmakers.size)
        assertFalse(BasketballConsensusClv().signConsistent(BigDecimal("0.01"), BigDecimal("-0.01")))
        assertTrue(BasketballConsensusClv().signConsistent(BigDecimal.ZERO, BigDecimal.ZERO))
    }

    @Test
    fun `отчёт - PUSH в turnover и ROI, исключение только из CLV, поля Gate M1 и схема`() {
        val loaded = twoEventLoaded()
        val summary = BasketballReplaySummary(
            fixturesTotal = 2, betsPlaced = 3, betsSettled = 3, openPositions = 0,
            won = 1, lost = 1, push = 1, pending = 0,
            turnover = Money.of("300"), pnl = Money.of("20"), roi = BigDecimal("0.0666666667"),
            openingBankroll = Money.of("1000"), closingBankroll = Money.of("1020"),
        )
        val replay = BasketballReplayResult(
            summary = summary,
            bets = listOf(
                BasketballReplayBet(
                    orderId = "o1", fixtureId = FixtureId("nba-2025-26-1001"), season = "2025-26",
                    market = BasketballMarketKey(BasketballMarketType.ML), selection = Selection.HOME,
                    bookmakerId = BookmakerId("Bet365"), stake = Money.of("100"), odds = BigDecimal("2.20"),
                    placedAt = kickoff, outcome = BasketballBetOutcome.WON,
                    payout = Money.of("220"), profit = Money.of("120"),
                ),
                BasketballReplayBet(
                    orderId = "o2", fixtureId = FixtureId("nba-2025-26-1001"), season = "2025-26",
                    market = BasketballMarketKey(BasketballMarketType.TOTALS, Period.FT, BigDecimal("220")),
                    selection = Selection.OVER, bookmakerId = BookmakerId("Bet365"), stake = Money.of("100"),
                    odds = BigDecimal("1.90"), placedAt = kickoff, outcome = BasketballBetOutcome.PUSH,
                    payout = Money.of("100"), profit = Money.ZERO,
                ),
                BasketballReplayBet(
                    orderId = "o3", fixtureId = FixtureId("nba-2025-26-1002"), season = "2025-26",
                    market = BasketballMarketKey(BasketballMarketType.ML), selection = Selection.HOME,
                    bookmakerId = BookmakerId("Bet365"), stake = Money.of("100"), odds = BigDecimal("2.00"),
                    placedAt = kickoff.plusSeconds(86400), outcome = BasketballBetOutcome.LOST,
                    payout = Money.ZERO, profit = Money.of("-100"),
                ),
            ),
        )
        val report = BasketballValidationReportBuilder().build(
            BasketballValidationBuildInput(
                reportId = "report-1",
                generatedAt = Instant.parse("2026-12-27T00:00:00Z"),
                input = BasketballValidationInput(
                    accountId = account,
                    policyVersion = "policy-v1",
                    constitutionVersion = "const-v1",
                    bankroll = BigDecimal("1000"),
                    seasons = listOf("2025-26"),
                    strategy = BasketballStrategyDescriptor("stub-basketball-home-ml", "v0", false),
                    stakingPolicy = BasketballStakingPolicyInfo("fixed-flat-fraction", "v1"),
                    quoteBookmaker = BookmakerId("Bet365"),
                ),
                configuration = BasketballValidationConfiguration(48, 0, 20),
                replay = replay,
                loaded = loaded,
            ),
        )
        assertEquals(1, report.replay.push)
        assertEquals(0, BigDecimal("300").compareTo(report.replay.turnover.units))
        assertEquals(0, BigDecimal("20").compareTo(report.replay.pnl.units))
        assertTrue(report.researchOnly)
        assertFalse(report.gateM1Evidence)
        assertNull(report.certificate)
        assertTrue(report.notice.contains("не доказательство"))
        assertTrue(report.notice.contains("Gate M1"))
        assertTrue(report.clvSignConsistent)
        val mlClv = report.clv.filter { it.market == BasketballMarketType.ML }
        assertEquals(setOf(BasketballMarginMethod.SHIN, BasketballMarginMethod.PROPORTIONAL), mlClv.map { it.method }.toSet())
        assertEquals(1, mlClv.first().summary.nBets)
        assertTrue(mlClv.all { it.coverageLimited })
        val totalsClv = report.clv.filter { it.market == BasketballMarketType.TOTALS }
        assertEquals(2, totalsClv.size)
        assertFalse(totalsClv.first().coverageLimited)
        val mlCoverage = report.coverage.single { it.market == BasketballMarketType.ML }
        assertEquals(2, mlCoverage.betsTotal)
        assertEquals(1, mlCoverage.betsClvEligible)
        assertEquals(1, mlCoverage.betsExcluded)
        assertTrue(mlCoverage.limitedCoverage)
        val excluded = report.exclusions.single()
        assertEquals(BasketballExclusionReason.FEWER_THAN_3_BOOKMAKERS_ON_SAME_LINE, excluded.reason)
        assertEquals(1, excluded.bets)
        val mlAll = report.roi.single {
            it.season == "2025-26" && it.market == BasketballMarketType.ML && it.scope == BasketballRoiScope.ALL_MATCHES
        }
        assertEquals(2, mlAll.nBets)
        val pool = report.roi.single { it.season == null && it.market == null }
        assertTrue(pool.referenceOnly)
        assertEquals(3, pool.nBets)
        val totalsAll = report.roi.single {
            it.season == "2025-26" && it.market == BasketballMarketType.TOTALS && it.scope == BasketballRoiScope.ALL_MATCHES
        }
        assertEquals(1, totalsAll.nBets, "PUSH входит в расчётные позиции ROI")
        assertEquals(0, BigDecimal("100").compareTo(totalsAll.turnover))
        assertEquals(0, BigDecimal.ZERO.compareTo(totalsAll.pnl))

        val json = BasketballValidationReportJson.encode(report)
        assertEquals("basketball-validation-report-v1", JsonPath.read(json, "$.schema_version"))
        assertEquals("RESEARCH_CONSENSUS", JsonPath.read(json, "$.clv_basis"))
        assertEquals(false, JsonPath.read(json, "$.gate_m1_evidence"))
        assertNull(JsonPath.read(json, "$.certificate"))
        assertEquals(1, (JsonPath.read<Any>(json, "$.replay.push") as Number).toInt())
        val schemaText = Files.readString(
            Path.of("openspec/schemas/basketball-validation-report.schema.json"),
        )
        @Suppress("UNCHECKED_CAST")
        val schemaKeys = (JsonPath.read<Any>(schemaText, "$.properties") as Map<String, Any?>).keys
        @Suppress("UNCHECKED_CAST")
        val jsonKeys = (JsonPath.read<Any>(json, "$") as Map<String, Any?>).keys
        assertEquals(schemaKeys, jsonKeys)
    }

    @Test
    fun `расхождение знака Shin и proportional отклоняет вывод о крае в отчёте`() {
        val loaded = BasketballArchiveLoader().load(
            BasketballTestData.eventsCsv(BasketballTestData.event(eventId = "1001")),
            BasketballTestData.oddsCsv(
                BasketballTestData.odds(eventId = "1001", bookmaker = "Bet365", priceHome = "1.50", priceAway = "2.50"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "1xbet", priceHome = "1.50", priceAway = "2.50"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "888Sport", priceHome = "1.50", priceAway = "2.50"),
            ),
        )
        val summary = BasketballReplaySummary(
            fixturesTotal = 1, betsPlaced = 1, betsSettled = 1, openPositions = 0,
            won = 1, lost = 0, push = 0, pending = 0,
            turnover = Money.of("100"), pnl = Money.of("59"), roi = BigDecimal("0.59"),
            openingBankroll = Money.of("1000"), closingBankroll = Money.of("1059"),
        )
        val report = BasketballValidationReportBuilder().build(
            BasketballValidationBuildInput(
                reportId = "report-sign-mismatch",
                generatedAt = Instant.parse("2026-12-27T00:00:00Z"),
                input = BasketballValidationInput(
                    accountId = account,
                    policyVersion = "policy-v1",
                    constitutionVersion = "const-v1",
                    bankroll = BigDecimal("1000"),
                    seasons = listOf("2025-26"),
                    strategy = BasketballStrategyDescriptor("stub-basketball-home-ml", "v0", false),
                    stakingPolicy = BasketballStakingPolicyInfo("fixed-flat-fraction", "v1"),
                    quoteBookmaker = BookmakerId("Bet365"),
                ),
                configuration = BasketballValidationConfiguration(48, 0, 20),
                replay = BasketballReplayResult(
                    summary,
                    listOf(
                        BasketballReplayBet(
                            orderId = "o1", fixtureId = FixtureId("nba-2025-26-1001"), season = "2025-26",
                            market = BasketballMarketKey(BasketballMarketType.ML), selection = Selection.HOME,
                            bookmakerId = BookmakerId("Bet365"), stake = Money.of("100"), odds = BigDecimal("1.59"),
                            placedAt = kickoff, outcome = BasketballBetOutcome.WON,
                            payout = Money.of("159"), profit = Money.of("59"),
                        ),
                    ),
                ),
                loaded = loaded,
            ),
        )
        assertFalse(report.clvSignConsistent)
        assertTrue(report.notice.contains("расхождение знака"))
        assertNull(report.certificate)
    }

    @Test
    fun `paper-прогон идёт единым risk-гейтом, пишет PUSH-совместимые события и не обходит MARKET_NOT_ALLOWED`() {
        val loaded = BasketballArchiveLoader().load(
            BasketballTestData.eventsCsv(BasketballTestData.event(eventId = "1001")),
            BasketballTestData.oddsCsv(*mlOddsRows().toTypedArray()),
        )
        val store = BasketballFeedStore(loaded)
        val strategy = StubBasketballStrategy(strategyConfig)
        val stakingConfig = AccountStakingPolicyConfig(
            accountId = account,
            descriptor = StakingDescriptor("fixed-flat-fraction", "v1"),
            params = mapOf("fraction_of_available" to "0.1"),
        )
        val policy = DefaultStakingPolicyFactory().create(stakingConfig)
        val registry = object : StakingPolicyRegistry {
            override fun resolve(accountId: AccountId): StakingPolicyResolution =
                if (accountId == account) {
                    StakingPolicyResolution.Configured(StakingPolicyBinding(account, stakingConfig.descriptor, policy))
                } else {
                    StakingPolicyResolution.NotConfigured
                }
        }
        val constitution = RiskConstitution(
            accountId = account,
            version = "c-v1",
            maxStakeFractionOfAvailable = BigDecimal("0.2"),
            maxEventExposureFraction = BigDecimal("0.5"),
            maxDrawdownFraction = BigDecimal("0.5"),
            maxConcurrentOrders = 5,
            allowedVenues = setOf(venue),
            allowedMarkets = setOf(MarketKey("basketball:ml:ft")),
        )
        fun ledger() = InMemoryLedger().also {
            it.append(LedgerEvent.EnvelopeOpened(kickoff.minusSeconds(3600), account, Money.of("1000")))
        }
        val clock = ReplayClock(kickoff.minusSeconds(3600))
        val ledger = ledger()
        val risk = AccountRiskGate(BasketballRiskConstitutionStore(constitution), clock)
        val venueAdapter = PaperVenueAdapter(venue, clock)
        val runner = BasketballReplayRunner(
            store = store,
            strategy = strategy,
            stakingPolicies = registry,
            risk = risk,
            venue = venueAdapter,
            ledger = ledger,
            clock = clock,
            accountId = account,
            settlementOffsetHours = 48,
        )
        val result = runner.replay(listOf("2025-26"))
        assertEquals(1, result.summary.betsPlaced)
        assertEquals(1, result.summary.won)
        assertEquals(BasketballBetOutcome.WON, result.bets.single().outcome)
        assertEquals(0, BigDecimal("190").compareTo(result.bets.single().payout.units))
        val events = ledger.events(account).toList()
        assertTrue(events.any { it is VenueLedgerEvent.OrderPlaced && it.leg.market == MarketKey("basketball:ml:ft") })
        assertTrue(events.any { it is VenueLedgerEvent.PositionSettled && it.payout.units.compareTo(BigDecimal("190")) == 0 })
        assertFalse(events.any { it is VenueLedgerEvent.PositionVoided })
        assertEquals(0, BigDecimal("1090").compareTo(ledger.bankroll(account).units))

        // Тот же путь, но рынок не разрешён конституцией: ни резерва, ни ордера, ни ledger-событий
        val blockedClock = ReplayClock(kickoff.minusSeconds(3600))
        val blockedLedger = ledger()
        val blockedRisk = AccountRiskGate(
            BasketballRiskConstitutionStore(constitution.copy(allowedMarkets = setOf(MarketKey("basketball:totals:ft:*")))),
            blockedClock,
        )
        val blockedRunner = BasketballReplayRunner(
            store = store,
            strategy = strategy,
            stakingPolicies = registry,
            risk = blockedRisk,
            venue = PaperVenueAdapter(venue, blockedClock),
            ledger = blockedLedger,
            clock = blockedClock,
            accountId = account,
            settlementOffsetHours = 48,
        )
        val blocked = blockedRunner.replay(listOf("2025-26"))
        assertEquals(0, blocked.summary.betsPlaced)
        assertEquals(1, blockedLedger.events(account).count(), "только genesis; отказанный рынок не пишет резерв/ордер")
        assertTrue(blockedLedger.events(account).all { it is LedgerEvent.EnvelopeOpened })
    }

    @Test
    fun `неизвестная конфигурация стратегии отклоняется до загрузки архива`() {
        val request = BasketballArchiveRunRequest(
            reportId = "r",
            generatedAt = Instant.parse("2026-12-27T00:00:00Z"),
            accountId = account,
            bankroll = Money.of("1000"),
            genesisAt = kickoff.minusSeconds(3600),
            seasons = listOf("2025-26"),
            strategyConfig = strategyConfig.copy(name = "unknown"),
            stakingPolicy = AccountStakingPolicyConfig(
                account,
                StakingDescriptor("fixed-flat-fraction", "v1"),
                mapOf("fraction_of_available" to "0.1"),
            ),
            constitution = RiskConstitution(
                account, "c-v1", BigDecimal("0.2"), BigDecimal("0.5"), BigDecimal("0.5"), 5,
                setOf(venue), setOf(MarketKey("basketball:ml:ft")),
            ),
            settlementOffsetHours = 48, bootstrapSeed = 0, bootstrapReplicates = 10,
            policyVersion = "p-v1", constitutionVersion = "c-v1",
        )
        assertThrows(IllegalArgumentException::class.java) {
            BasketballArchiveRunner().run(ByteArray(0), ByteArray(0), request)
        }
    }

    @Test
    fun `реальный архив - сквозной paper-прогон MVP-0b и исследовательский отчёт`() {
        val dir = Path.of("data/basketball/odds-api-io-2025-26")
        val request = BasketballArchiveRunRequest(
            reportId = "basketball-full-test",
            generatedAt = Instant.parse("2026-12-27T00:00:00Z"),
            accountId = account,
            bankroll = Money.of("300000"),
            genesisAt = Instant.parse("2025-12-01T00:00:00Z"),
            seasons = listOf("2025-26"),
            strategyConfig = strategyConfig,
            stakingPolicy = AccountStakingPolicyConfig(
                account,
                StakingDescriptor("fixed-flat-fraction", "v1"),
                mapOf("fraction_of_available" to "0.005"),
            ),
            constitution = RiskConstitution(
                accountId = account,
                version = "basketball-c-v1",
                maxStakeFractionOfAvailable = BigDecimal("0.05"),
                maxEventExposureFraction = BigDecimal("0.10"),
                maxDrawdownFraction = BigDecimal("0.50"),
                maxConcurrentOrders = 20,
                allowedVenues = setOf(venue),
                allowedMarkets = setOf(
                    MarketKey("basketball:ml:ft"),
                    MarketKey("basketball:spread:ft:*"),
                    MarketKey("basketball:totals:ft:*"),
                ),
            ),
            settlementOffsetHours = 48,
            bootstrapSeed = 0,
            bootstrapReplicates = 30,
            policyVersion = "policy-v1",
            constitutionVersion = "basketball-c-v1",
        )
        val result = BasketballArchiveRunner().run(
            Files.readAllBytes(dir.resolve("events.csv")),
            Files.readAllBytes(dir.resolve("closing_odds.csv")),
            request,
        )
        assertEquals(963, result.loaded.fixtures.size)
        assertTrue(result.replay.summary.betsPlaced > 0, "заглушка должна дать paper-ставки")
        assertTrue(result.replay.summary.betsSettled > 0)
        assertEquals(0, result.report.quarantinedRows - result.loaded.quarantines.size)
        assertFalse(result.report.gateM1Evidence)
        assertNull(result.report.certificate)
        assertTrue(result.report.researchOnly)
        assertTrue(result.report.notice.contains("не доказательство"))
        assertEquals(DatasetProvenance.ODDS_API_IO_ATTRIBUTION, result.report.dataset.attribution)
        val ml = result.report.coverage.first { it.market == BasketballMarketType.ML }
        assertTrue(ml.betsTotal > 900)
        assertTrue(ml.betsClvEligible > 800, "ML консенсус >=3 книг должен покрывать большинство ставок: $ml")
        assertTrue(result.report.clv.any { it.market == BasketballMarketType.ML && it.method == BasketballMarginMethod.SHIN })
        assertTrue(result.report.clv.any { it.market == BasketballMarketType.ML && it.method == BasketballMarginMethod.PROPORTIONAL })
    }
}
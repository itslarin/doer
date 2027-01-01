package com.example.doer.validate.application

import com.example.doer.exec.adapter.outbound.paper.PaperVenueAdapter
import com.example.doer.feed.CoverageReport
import com.example.doer.feed.FeedTestSupport
import com.example.doer.feed.SeasonMarketClvCoverage
import com.example.doer.feed.adapter.inbound.replay.ReplayRunner
import com.example.doer.feed.application.BuildCoverageReport
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.risk.MinimalRiskGate
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Market
import com.example.doer.shared.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.VenueId
import com.example.doer.staking.FlatStakingPolicy
import com.example.doer.staking.fixedStakingRegistry
import com.example.doer.strategy.StubStrategy
import com.example.doer.validate.ValidateFixtures
import com.example.doer.validate.ValidateFixtures.bet
import com.example.doer.validate.ValidateFixtures.report
import com.example.doer.validate.adapter.outbound.json.ValidationReportJson
import com.example.doer.validate.domain.ClvEntry
import com.example.doer.validate.domain.DecisionStatus
import com.example.doer.validate.domain.MarginMethod
import com.example.doer.validate.domain.RefusalCode
import com.example.doer.validate.domain.RoiScope
import com.example.doer.risk.Stratum
import com.example.doer.validate.domain.ValidationConfiguration
import com.example.doer.validate.domain.ValidationInput
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate

class ValidationReportBuilderTest {

    @TempDir
    lateinit var tempDir: Path

    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")

    private fun replayFixture(): Pair<FeedTestSupport.Env, com.example.doer.feed.ReplayReport> {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            url = "https://example.test/E0-2425.csv",
            bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        val ledger = InMemoryLedgerPort()
        ledger.append(LedgerEvent.EnvelopeOpened(Instant.parse("2024-08-01T00:00:00Z"), account, Money.of("300000")))
        val clock = ReplayClock(Instant.parse("2024-08-01T00:00:00Z"))
        val paper = PaperVenueAdapter(VenueId("PAPER"), clock)
        val runner = ReplayRunner(
            history = env.store,
            strategy = StubStrategy(),
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
            risk = MinimalRiskGate(),
            venue = paper,
            ledger = ledger,
            clock = clock,
            accountId = account,
            quoteBookmaker = BookmakerId("MARKET_AVG"),
        )
        return env to runner.replay("2425", "E0")
    }

    private fun input(
        seasons: List<String>,
        strategyVersion: String = "v1",
    ) = ValidationInput(
        accountId = account,
        policyVersion = "policy-v1",
        constitutionVersion = "constitution-v1",
        bankroll = BigDecimal("300000.00"),
        strategyVersion = strategyVersion,
        seasons = seasons,
    )

    @Test
    fun `фикстура с матчем без Pinnacle - исключён из CLV но остался в ROI, отчёт проходит контракт`() {
        val (env, replay) = replayFixture()
        val coverage = BuildCoverageReport(env.store).build()
        val report = ValidationReportBuilder().build(
            ValidationReportBuildInput(
                reportId = "report-1",
                generatedAt = ValidateFixtures.generatedAt,
                configuration = ValidationConfiguration(72, 48, 0, 50),
                input = input(listOf("2425")),
                reports = listOf(replay),
                coverage = coverage,
                sensitivity = ValidateFixtures.sensitivity(),
                sizing = ValidateFixtures.sizing(),
                stress = ValidateFixtures.stress(),
            ),
        )

        assertFalse(report.producesEvidence)
        assertTrue(report.notice.contains("не доказательство"))
        assertEquals(DecisionStatus.REFUSED, report.decision.status)
        assertTrue(report.decision.reasons.any { it.code == RefusalCode.NOT_EVIDENCE })
        assertNull(report.decision.certificate)

        val x1x2 = report.coverage.single { it.season == "2425" && it.market == Market.X1X2 }
        assertEquals(3, x1x2.matchesTotal)
        assertEquals(2, x1x2.matchesClvEligible)
        assertEquals(0, BigDecimal("0.666667").compareTo(x1x2.clvEligibleShare))
        assertEquals(0, BigDecimal("0.333333").compareTo(x1x2.excludedFromClvShare))
        assertTrue(x1x2.limitedCoverage, "неполное покрытие сезона помечается ограниченным")
        val ou = report.coverage.single { it.season == "2425" && it.market == Market.OU_2_5 }
        assertEquals(0, ou.matchesClvEligible)
        assertEquals(0, BigDecimal.ONE.compareTo(ou.excludedFromClvShare))
        assertTrue(ou.limitedCoverage)

        val pool = report.roi.single {
            it.market == null && it.league == null && it.scope == RoiScope.ALL_MATCHES
        }
        assertTrue(pool.referenceOnly)
        assertEquals(2, pool.nBets)
        assertEquals(0, replay.pnl.units.compareTo(pool.pnl))
        assertEquals(0, replay.turnover.units.compareTo(pool.turnover))

        val stratumAll = report.roi.single {
            it.market == Market.X1X2 && it.league == "E0" && it.scope == RoiScope.ALL_MATCHES
        }
        val stratumCovered = report.roi.single {
            it.market == Market.X1X2 && it.league == "E0" && it.scope == RoiScope.CLV_COVERED
        }
        assertEquals(2, stratumAll.nBets)
        assertEquals(1, stratumCovered.nBets)
        assertTrue(
            stratumCovered.turnover < stratumAll.turnover,
            "ставка без Pinnacle исключена из CLV, но осталась в ROI полной выборки",
        )

        val clv = report.clv.filter { it.market == Market.X1X2 && it.league == "E0" }
        assertEquals(setOf(MarginMethod.SHIN, MarginMethod.PROPORTIONAL), clv.map { it.method }.toSet())
        assertTrue(clv.all { it.summary.nBets == 2 })
        assertTrue(clv.all { it.coverageLimited })

        val calibration = report.calibration.single { it.market == Market.X1X2 && it.league == "E0" }
        assertNotNull(calibration)
        assertEquals(1, calibration.nBets)

        val json = ValidationReportJson.encode(report)
        assertEquals(report, ValidationReportJson.decode(json))
        val schema = listOf(
            Path.of("openspec/changes/add-mvp0b-basketball/design/validate-report.schema.json"),
            Path.of("openspec/changes/archive/2026-12-27-add-mvp0b-basketball/design/validate-report.schema.json"),
        ).first { Files.exists(it) }.let(Files::readString)
        val schemaKeys = (JsonPath.read<Any>(schema, "$.properties") as Map<*, *>).keys
        val reportKeys = (JsonPath.read<Any>(json, "$") as Map<*, *>).keys
        assertEquals(schemaKeys, reportKeys)
    }

    @Test
    fun `два сезона - покрытие по сезону и рынку, 25-26 помечен ограниченным`() {
        val season2425 = report("2425", "E0", true, bet(fixtureId = "f1", season = "2425", profit = "10.00"))
        val season2526 = report("2526", "E0", true, bet(fixtureId = "f2", season = "2526", profit = "10.00", marketOutcome = com.example.doer.shared.Selection.HOME))
        val coverage = CoverageReport(
            rows = emptyList(),
            seasonClv = emptyList(),
            seasonMarketClv = listOf(
                SeasonMarketClvCoverage(
                    season = "2425",
                    market = Market.X1X2,
                    matchesTotal = 10,
                    matchesClvEligible = 10,
                    clvEligibleShare = BigDecimal("1.000000"),
                    excludedFromClvShare = BigDecimal("0.000000"),
                ),
                SeasonMarketClvCoverage(
                    season = "2526",
                    market = Market.X1X2,
                    matchesTotal = 10,
                    matchesClvEligible = 4,
                    clvEligibleShare = BigDecimal("0.400000"),
                    excludedFromClvShare = BigDecimal("0.600000"),
                ),
            ),
        )
        val report = ValidationReportBuilder().build(
            ValidationReportBuildInput(
                reportId = "report-two-seasons",
                generatedAt = ValidateFixtures.generatedAt,
                configuration = ValidationConfiguration(72, 48, 0, 50),
                input = input(listOf("2425", "2526")),
                reports = listOf(season2425, season2526),
                coverage = coverage,
                sensitivity = ValidateFixtures.sensitivity(),
                sizing = ValidateFixtures.sizing(),
                stress = ValidateFixtures.stress(),
            ),
        )

        val bySeason = report.coverage.associateBy { it.season }
        assertEquals(2, bySeason.size)
        assertFalse(bySeason.getValue("2425").limitedCoverage)
        assertTrue(bySeason.getValue("2526").limitedCoverage)
        assertEquals(4, bySeason.getValue("2526").matchesClvEligible)
        assertEquals(0, BigDecimal("0.600000").compareTo(bySeason.getValue("2526").excludedFromClvShare))

        val pool = report.roi.single {
            it.market == null && it.league == null && it.scope == RoiScope.ALL_MATCHES
        }
        assertEquals(2, pool.nBets)
        assertEquals(0, BigDecimal("20.00").compareTo(pool.pnl))
        assertEquals(0, BigDecimal("200.00").compareTo(pool.turnover))

        val clv = report.clv.filter { it.market == Market.X1X2 && it.league == "E0" }
        assertEquals(2, clv.size)
        assertTrue(clv.all { it.coverageLimited })

        assertEquals(DecisionStatus.GRANTED, report.decision.status)
        val certificate = report.decision.certificate
        assertNotNull(certificate)
        assertEquals(listOf(Stratum(Market.X1X2.toMarketKey(), "E0")), certificate!!.admittedStrata)
        assertEquals("report-two-seasons", certificate.reportId)
        assertEquals(0, report.roi.first { it.market == null && it.scope == RoiScope.ALL_MATCHES }.roiNet.compareTo(BigDecimal("0.1")))
    }
}
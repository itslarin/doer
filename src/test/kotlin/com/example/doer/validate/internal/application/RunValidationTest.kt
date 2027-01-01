package com.example.doer.validate.internal.application

import com.example.doer.feed.soccer.internal.application.BuildCoverageReport
import com.example.doer.shared.VenueId
import com.example.doer.feed.soccer.internal.application.ReplayRunner
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.exec.internal.adapter.outbound.paper.PaperVenueAdapter
import com.example.doer.shared.LedgerEvent
import com.example.doer.strategy.soccer.internal.application.StubStrategy
import com.example.doer.feed.soccer.FeedTestSupport
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.risk.internal.application.MinimalRiskGate
import com.example.doer.shared.AccountId
import com.example.doer.shared.soccer.Market
import com.example.doer.staking.internal.domain.FlatStakingPolicy
import com.example.doer.staking.fixedStakingRegistry
import com.example.doer.validate.ValidateFixtures
import com.example.doer.validate.ValidateFixtures.bet
import com.example.doer.validate.ValidateFixtures.report
import com.example.doer.validate.internal.adapter.outbound.json.ValidationReportJson
import com.example.doer.validate.internal.domain.ConstitutionThresholds
import com.example.doer.validate.internal.domain.DecisionStatus
import com.example.doer.validate.internal.domain.RefusalCode
import com.example.doer.validate.internal.domain.RoiScope
import com.example.doer.validate.internal.domain.StressScenario
import com.example.doer.validate.internal.domain.ValidationConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Instant

class RunValidationTest {

    @TempDir
    lateinit var tempDir: Path

    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")

    private fun request(
        seasons: List<String> = listOf("2425"),
        configuration: ValidationConfiguration = ValidationConfiguration(
            lookbackHours = 72,
            settlementOffsetHours = 48,
            bootstrapSeed = 0,
            bootstrapReplicates = 50,
        ),
        thresholds: ConstitutionThresholds? = null,
    ) = ValidationRunRequest(
        reportId = "report-1",
        generatedAt = ValidateFixtures.generatedAt,
        seasons = seasons,
        accountId = account,
        policyVersion = "policy-v1",
        constitutionVersion = "constitution-v1",
        bankroll = BigDecimal("300000.00"),
        configuration = configuration,
        thresholds = thresholds,
    )

    @Test
    fun `оркестрация replay - метрики, чувствительность 4 плюс 4 и положительное решение`() {
        val requests = mutableListOf<ReplayRunRequest>()
        val source = ReplayRunSource { request ->
            requests += request
            report(request.season, "E0", true, bet(fixtureId = "f-${request.season}", season = request.season))
        }
        val validation = RunValidation(
            source = source,
            coverage = { ValidateFixtures.fullCoverage() },
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
            risk = MinimalRiskGate(),
        )

        val report = validation.run(request())

        assertEquals(DecisionStatus.GRANTED, report.decision.status)
        assertNotNull(report.decision.certificate)
        assertEquals(listOf("2425"), report.input.seasons)
        assertEquals("v1", report.input.strategyVersion)
        assertEquals(72, report.configuration.lookbackHours)
        assertEquals(48, report.configuration.settlementOffsetHours)

        val grid = requests.filter { !it.excludeMissingTimeFixtures }
            .map { it.lookbackHours to it.settlementOffsetHours }
            .toSet()
        assertEquals(
            setOf(
                24 to 48, 48 to 48, 72 to 48, 120 to 48,
                72 to 24, 72 to 72, 72 to 120,
            ),
            grid,
            "сетки lookback и offset 24/48/72/120 с общей базовой точкой (72, 48)",
        )
        val lookback = report.sensitivity.lookback
        assertEquals(listOf(24, 48, 72, 120), lookback.map { it.hours })
        assertEquals(72, lookback.single { it.baseline }.hours)
        assertEquals(120, lookback.single { it.conservative }.hours)
        val offset = report.sensitivity.settlementOffset
        assertEquals(listOf(24, 48, 72, 120), offset.map { it.hours })
        assertEquals(48, offset.single { it.baseline }.hours)
        assertEquals(120, offset.single { it.conservative }.hours)
        assertTrue(lookback.none { it.leakSuspected })
        assertTrue(offset.none { it.leakSuspected })

        val pool = report.roi.single {
            it.market == null && it.league == null && it.scope == RoiScope.ALL_MATCHES
        }
        assertEquals(1, pool.nBets)
        assertEquals(0, BigDecimal("0.10").compareTo(pool.roiNet))
        assertEquals(1, report.coverage.count { it.season == "2425" && it.market == Market.X1X2 })
        assertEquals(1000, report.sizing.nSimulations)
        assertEquals(0L, report.sizing.seed)
        assertEquals(0, BigDecimal.ONE.compareTo(report.sizing.drawdownThreshold))
        assertTrue(report.sizing.maxRequiredStake > BigDecimal.ZERO)
        assertEquals(
            listOf(StressScenario.ROI_0, StressScenario.ROI_MINUS_2),
            report.stress.map { it.scenario },
        )

        val json = ValidationReportJson.encode(report)
        assertEquals(report, ValidationReportJson.decode(json))
    }

    @Test
    fun `сайзинг и стресс включены в отчёт - превышение порога конституции даёт отказ`() {
        val source = ReplayRunSource { request ->
            report(
                request.season,
                "E0",
                true,
                bet(
                    fixtureId = "f-${request.season}",
                    season = request.season,
                    outcome = com.example.doer.feed.soccer.BetOutcome.LOST,
                    profit = "-100.00",
                ),
            )
        }
        val validation = RunValidation(
            source = source,
            coverage = { ValidateFixtures.fullCoverage() },
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal.ONE)),
            risk = MinimalRiskGate(maxStakeFractionOfAvailable = BigDecimal.ONE),
            sizingSimulations = 20,
        )
        val thresholds = ConstitutionThresholds(
            maxProbRuin = BigDecimal.ZERO,
            drawdownThreshold = BigDecimal("0.10"),
            maxProbDrawdown = BigDecimal("0.10"),
            minCvar = BigDecimal("-0.05"),
        )

        val report = validation.run(
            request(
                configuration = ValidationConfiguration(72, 48, 0, 20),
                thresholds = thresholds,
            ),
        )

        assertEquals(20, report.sizing.nSimulations)
        assertEquals(0, BigDecimal("0.10").compareTo(report.sizing.drawdownThreshold))
        assertTrue(report.sizing.probRuin > BigDecimal.ZERO)
        assertEquals(
            listOf(StressScenario.ROI_0, StressScenario.ROI_MINUS_2),
            report.stress.map { it.scenario },
        )
        assertEquals(DecisionStatus.REFUSED, report.decision.status)
        assertNull(report.decision.certificate)
        val sizingRefusal = report.decision.reasons.firstOrNull {
            it.code == RefusalCode.SIZING_THRESHOLD_EXCEEDED
        }
        assertNotNull(sizingRefusal)
        assertTrue(sizingRefusal!!.detail.contains("P(ruin)"))
        assertTrue(sizingRefusal.detail.contains(report.sizing.probRuin.toPlainString()))
    }

    @Test
    fun `producesEvidence=false - notice не доказательство и отказ без сертификата`() {
        val source = ReplayRunSource { request ->
            report(request.season, "E0", false, bet(fixtureId = "f-${request.season}", season = request.season))
        }
        val validation = RunValidation(
            source = source,
            coverage = { ValidateFixtures.fullCoverage() },
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
            risk = MinimalRiskGate(),
        )

        val report = validation.run(request())

        assertFalse(report.producesEvidence)
        assertTrue(report.notice.contains("не доказательство"))
        assertEquals(DecisionStatus.REFUSED, report.decision.status)
        assertNull(report.decision.certificate)
        assertEquals(listOf(RefusalCode.NOT_EVIDENCE), report.decision.reasons.map { it.code })
    }

    @Test
    fun `сквозной прогон на фикстуре - CSV, PIT replay, чувствительность и отчёт`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            url = "https://example.test/E0-2425.csv",
            bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        val genesisAt = Instant.parse("2024-08-01T00:00:00Z")
        val source = ReplayRunSource { request ->
            val ledger = InMemoryLedgerPort()
            ledger.append(LedgerEvent.EnvelopeOpened(genesisAt, account, Money.of("300000")))
            val clock = ReplayClock(genesisAt)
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
                prematchLookbackHours = request.lookbackHours,
                settlementOffsetHours = request.settlementOffsetHours,
            )
            runner.replay(request.season, "E0")
        }
        val validation = RunValidation(
            source = source,
            coverage = { BuildCoverageReport(env.store).build() },
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
            risk = MinimalRiskGate(),
        )

        val report = validation.run(
            request(
                configuration = ValidationConfiguration(
                    lookbackHours = 72,
                    settlementOffsetHours = 48,
                    bootstrapSeed = 0,
                    bootstrapReplicates = 30,
                ),
            ),
        )

        assertFalse(report.producesEvidence)
        assertTrue(report.notice.contains("не доказательство"))
        assertEquals(DecisionStatus.REFUSED, report.decision.status)
        assertTrue(report.decision.reasons.any { it.code == RefusalCode.NOT_EVIDENCE })
        assertNull(report.decision.certificate)
        assertEquals("v0", report.input.strategyVersion)
        assertEquals(0, report.input.missingTimeFixtures)

        val x1x2 = report.coverage.single { it.season == "2425" && it.market == Market.X1X2 }
        assertEquals(3, x1x2.matchesTotal)
        assertEquals(2, x1x2.matchesClvEligible)
        assertTrue(x1x2.limitedCoverage)

        val pool = report.roi.single {
            it.market == null && it.league == null && it.scope == RoiScope.ALL_MATCHES
        }
        assertEquals(2, pool.nBets)
        assertEquals(0, BigDecimal("8932.50").compareTo(pool.turnover))
        assertEquals(0, BigDecimal("67.50").compareTo(pool.pnl))

        val clv = report.clv.filter { it.market == Market.X1X2 && it.league == "E0" }
        assertEquals(2, clv.size)
        assertTrue(clv.all { it.summary.nBets == 2 })
        assertEquals(4, report.sensitivity.lookback.size)
        assertEquals(4, report.sensitivity.settlementOffset.size)

        val json = ValidationReportJson.encode(report)
        assertEquals(report, ValidationReportJson.decode(json))
    }
}

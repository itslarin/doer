package com.example.doer.strategy.soccer

import com.example.doer.feed.soccer.internal.application.BuildCoverageReport
import com.example.doer.shared.VenueId
import com.example.doer.risk.internal.application.MinimalRiskGate
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.staking.fixedStakingRegistry
import com.example.doer.staking.internal.domain.FlatStakingPolicy
import com.example.doer.feed.soccer.internal.application.ReplayRunner
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.exec.internal.adapter.outbound.paper.PaperVenueAdapter
import com.example.doer.shared.LedgerEvent
import com.example.doer.validate.internal.application.ValidationRunRequest
import com.example.doer.validate.internal.domain.ValidationConfiguration
import com.example.doer.validate.internal.application.ReplayRunSource
import com.example.doer.strategy.soccer.internal.application.BaselineStrategy
import com.example.doer.strategy.StrategyPort
import com.example.doer.validate.internal.application.RunValidation
import com.example.doer.strategy.StrategyDescriptor
import com.example.doer.feed.soccer.FeedTestSupport
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.TeamId
import com.example.doer.validate.internal.domain.RefusalCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Instant

class BaselineStrategyIntegrationTest {
    @TempDir
    lateinit var tempDir: Path

    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")
    private val genesisAt = Instant.parse("2024-08-01T00:00:00Z")
    private val bookmaker = BookmakerId("MARKET_AVG")

    private fun config() = BaselineStrategyConfig(
        accountId = account,
        descriptor = StrategyDescriptor("baseline-elo-form", "v-int", producesEvidence = true),
        params = BaselineStrategyParams(
            eloInitialRating = BigDecimal("1500"),
            eloKFactor = BigDecimal("20"),
            eloHomeAdvantage = BigDecimal("400"),
            formWindow = 5,
            formWeight = BigDecimal("0"),
            restDaysCap = 7,
            restWeight = BigDecimal("0"),
            drawProbability = BigDecimal("0.20"),
            minEdge = BigDecimal("0.05"),
            quoteBookmaker = bookmaker,
        ),
    )

    private fun constantFeatures() = FeatureSource { fixtureId, asOf ->
        FixtureFeatures(
            fixtureId = fixtureId,
            asOf = asOf,
            homeTeamId = TeamId("home"),
            awayTeamId = TeamId("away"),
            home = TeamFeatures(BigDecimal("1500"), BigDecimal("0.5"), null),
            away = TeamFeatures(BigDecimal("1500"), BigDecimal("0.5"), null),
        )
    }

    private fun loaded(): FeedTestSupport.Env {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            url = "https://example.test/E0-2425.csv",
            bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        return env
    }

    @Test
    fun `replay и validation используют один StrategyPort и версию дескриптора`() {
        val env = loaded()
        val strategy = BaselineStrategy(constantFeatures(), config())
        val ledger = InMemoryLedgerPort()
        ledger.append(LedgerEvent.EnvelopeOpened(genesisAt, account, Money.of("300000")))
        val clock = ReplayClock(genesisAt)
        val paper = PaperVenueAdapter(VenueId("PAPER"), clock)
        val runner = ReplayRunner(
            history = env.store,
            strategy = strategy,
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
            risk = MinimalRiskGate(),
            venue = paper,
            ledger = ledger,
            clock = clock,
            accountId = account,
            quoteBookmaker = bookmaker,
        )
        val replay = runner.replay("2425", "E0")
        assertTrue(replay.producesEvidence)
        assertEquals("baseline-elo-form", replay.strategy.name)
        assertEquals("v-int", replay.strategy.version)
        assertTrue(replay.strategy.producesEvidence)
        assertEquals(3, replay.betsPlaced)
        assertFalse(replay.notice.contains("не доказательство"))

        val source = ReplayRunSource { request ->
            val sourceLedger = InMemoryLedgerPort()
            sourceLedger.append(LedgerEvent.EnvelopeOpened(genesisAt, account, Money.of("300000")))
            val sourceClock = ReplayClock(genesisAt)
            val sourcePaper = PaperVenueAdapter(VenueId("PAPER"), sourceClock)
            ReplayRunner(
                history = env.store,
                strategy = strategy,
                stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
                risk = MinimalRiskGate(),
                venue = sourcePaper,
                ledger = sourceLedger,
                clock = sourceClock,
                accountId = account,
                quoteBookmaker = bookmaker,
                prematchLookbackHours = request.lookbackHours,
                settlementOffsetHours = request.settlementOffsetHours,
            ).replay(request.season, "E0")
        }
        val validation = RunValidation(
            source = source,
            coverage = { BuildCoverageReport(env.store).build() },
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
            risk = MinimalRiskGate(),
        ).run(
            ValidationRunRequest(
                reportId = "validation-1",
                generatedAt = Instant.parse("2024-09-01T00:00:00Z"),
                seasons = listOf("2425"),
                accountId = account,
                policyVersion = "flat-v1",
                constitutionVersion = "const-v1",
                bankroll = BigDecimal("300000"),
                configuration = ValidationConfiguration(
                    lookbackHours = 72,
                    settlementOffsetHours = 48,
                    bootstrapSeed = 0,
                    bootstrapReplicates = 30,
                ),
            ),
        )
        assertTrue(validation.producesEvidence)
        assertEquals("v-int", validation.input.strategyVersion)
        assertFalse(validation.notice.contains("не доказательство"))
        assertFalse(validation.decision.reasons.any { it.code == RefusalCode.NOT_EVIDENCE })
    }
}

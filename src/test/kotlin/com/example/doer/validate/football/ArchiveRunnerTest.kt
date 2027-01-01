package com.example.doer.validate.football

import com.example.doer.feed.football.ArchiveCsvFile
import com.example.doer.feed.football.BetOutcome
import com.example.doer.feed.football.FeedTestSupport
import com.example.doer.validate.football.ArchiveRunRequest
import com.example.doer.validate.football.ArchiveRunner
import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.football.Market
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingDescriptor
import com.example.doer.strategy.football.BaselineStrategyConfig
import com.example.doer.strategy.football.BaselineStrategyParams
import com.example.doer.strategy.football.StrategyConfig
import com.example.doer.strategy.StrategyDescriptor
import com.example.doer.strategy.football.TotalsPoissonStrategyConfig
import com.example.doer.strategy.football.TotalsPoissonStrategyParams
import com.example.doer.validate.domain.RefusalCode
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

class ArchiveRunnerTest {
    @TempDir
    lateinit var tempDir: Path

    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")
    private val columns = listOf(
        "Div", "Date", "Time", "HomeTeam", "AwayTeam", "FTHG", "FTAG", "FTR",
        "AvgH", "AvgD", "AvgA", "AvgCH", "AvgCD", "AvgCA",
        "Avg>2.5", "Avg<2.5", "AvgC>2.5", "AvgC<2.5", "PSCH", "PSCD", "PSCA",
        "PC>2.5", "PC<2.5",
    )
    private val row1 = listOf(
        "E0", "01/08/24", "15:00", "Alpha", "Beta", "1", "0", "H",
        "2.00", "3.50", "4.00", "2.10", "3.40", "3.80",
        "1.90", "1.90", "1.95", "1.85", "2.05", "3.50", "4.00", "2.05", "1.85",
    )
    private val row2 = listOf(
        "E0", "10/08/24", "15:00", "Alpha", "Beta", "1", "0", "H",
        "2.00", "3.50", "4.00", "2.10", "3.40", "3.80",
        "1.90", "1.90", "1.95", "1.85", "2.05", "3.50", "4.00", "2.05", "1.85",
    )

    private fun csv(): ByteArray = FeedTestSupport.csv(
        columns.joinToString(","),
        row1.joinToString(","),
        row2.joinToString(","),
    )

    private fun config() = BaselineStrategyConfig(
        accountId = account,
        descriptor = StrategyDescriptor("baseline-elo-form", "v-archive", producesEvidence = true),
        params = BaselineStrategyParams(
            eloInitialRating = BigDecimal("1500"),
            eloKFactor = BigDecimal("20"),
            eloHomeAdvantage = BigDecimal("60"),
            formWindow = 5,
            formWeight = BigDecimal("0"),
            restDaysCap = 7,
            restWeight = BigDecimal("0"),
            drawProbability = BigDecimal("0.25"),
            minEdge = BigDecimal("0.05"),
            quoteBookmaker = BookmakerId("MARKET_AVG"),
        ),
    )

    private fun totalsConfig() = TotalsPoissonStrategyConfig(
        accountId = account,
        descriptor = StrategyDescriptor(
            TotalsPoissonStrategyConfig.TOTALS_NAME,
            "v-totals-archive",
            producesEvidence = true,
        ),
        params = TotalsPoissonStrategyParams(
            windowMatches = 2,
            smoothingMatches = BigDecimal("1"),
            homeFactor = BigDecimal("1.10"),
            minEdge = BigDecimal("0"),
            quoteBookmaker = BookmakerId("MARKET_AVG"),
        ),
    )

    private fun request(
        files: List<ArchiveCsvFile>,
        sourceDir: Path,
        strategyConfig: StrategyConfig = config(),
    ) = ArchiveRunRequest(
        files = files,
        seasons = listOf("2425"),
        leagueCode = "E0",
        accountId = account,
        genesisAt = Instant.parse("2024-07-01T00:00:00Z"),
        bankroll = Money.of("300000"),
        strategyConfig = strategyConfig,
        stakingPolicy = AccountStakingPolicyConfig(
            accountId = account,
            descriptor = StakingDescriptor("flat-fraction", "archive"),
            params = mapOf("fraction_of_available" to "0.015"),
        ),
        lookbackHours = 72,
        settlementOffsetHours = 48,
        reportId = "archive-report-1",
        generatedAt = Instant.parse("2024-09-01T00:00:00Z"),
        policyVersion = "flat-archive-v1",
        constitutionVersion = "minimal-v1",
        sourceFilesDir = sourceDir,
        bootstrapSeed = 0,
        bootstrapReplicates = 20,
    )

    @Test
    fun `архивный прогон воспроизводим - каталог, store, baseline, replay и validation`() {
        val bytes = csv()
        val file = ArchiveCsvFile(
            name = "archive.csv",
            bytes = bytes,
            leagueCode = "E0",
            season = "2425",
            retrievedAt = Instant.parse("2024-09-01T00:00:00Z"),
            url = "archive://archive.csv",
        )
        val first = ArchiveRunner().run(request(listOf(file), tempDir.resolve("source-1")))
        assertEquals(2, first.seed.seededFixtures)
        assertEquals(0, first.seed.rejectedRows)
        assertEquals(2, first.loadedFixtures)
        assertEquals(0, first.loadQuarantined)
        assertTrue(first.coverage.rows.any { it.season == "2425" && it.market == com.example.doer.shared.football.Market.X1X2 })
        assertEquals("baseline-elo-form", first.replay.strategy.name)
        assertEquals("v-archive", first.replay.strategy.version)
        assertTrue(first.replay.producesEvidence)
        assertEquals(1, first.replay.betsPlaced)
        assertEquals(1, first.replay.betsSettled)
        assertFalse(first.replay.notice.contains("не доказательство"))

        val validation = first.validation
        assertNotNull(validation)
        validation!!
        assertEquals("v-archive", validation.input.strategyVersion)
        assertTrue(validation.producesEvidence)
        assertFalse(validation.decision.reasons.any { it.code == RefusalCode.NOT_EVIDENCE })
        assertEquals("2425", validation.input.seasons.single())

        val second = ArchiveRunner().run(request(listOf(file), tempDir.resolve("source-2")))
        assertEquals(first.replay.betsPlaced, second.replay.betsPlaced)
        assertEquals(first.replay.betsSettled, second.replay.betsSettled)
        assertEquals(0, first.replay.pnl.units.compareTo(second.replay.pnl.units))
        assertEquals(first.validation?.decision?.status, second.validation?.decision?.status)
    }

    @Test
    fun `архивный прогон выбирает totals-стратегию и исполняет OU 2 5`() {
        val file = ArchiveCsvFile(
            name = "archive.csv",
            bytes = csv(),
            leagueCode = "E0",
            season = "2425",
            retrievedAt = Instant.parse("2024-09-01T00:00:00Z"),
            url = "archive://archive.csv",
        )
        val result = ArchiveRunner().run(
            request(
                listOf(file),
                tempDir.resolve("source-totals"),
                totalsConfig(),
            ),
        )
        assertEquals(TotalsPoissonStrategyConfig.TOTALS_NAME, result.replay.strategy.name)
        assertEquals("v-totals-archive", result.replay.strategy.version)
        assertTrue(result.replay.producesEvidence)
        assertEquals(1, result.replay.betsPlaced)
        assertEquals(1, result.replay.betsSettled)
        val bet = result.replay.bets.single()
        assertEquals(Market.OU_2_5, bet.market)
        assertEquals(Selection.UNDER, bet.selection)
        assertEquals(BetOutcome.WON, bet.outcome)
        assertNotNull(bet.closingMarketOdds)
        assertEquals(setOf(Selection.OVER, Selection.UNDER), bet.closingMarketOdds!!.keys)

        val validation = result.validation
        assertNotNull(validation)
        validation!!
        assertEquals("v-totals-archive", validation.input.strategyVersion)
        assertTrue(validation.producesEvidence)
        assertFalse(validation.decision.reasons.any { it.code == RefusalCode.NOT_EVIDENCE })
        assertTrue(validation.clv.any { it.market == Market.OU_2_5 && it.league == "E0" })
        val calibration = validation.calibration.single { it.market == Market.OU_2_5 && it.league == "E0" }
        assertEquals(1, calibration.nBets)
        assertNull(calibration.note)
    }
}

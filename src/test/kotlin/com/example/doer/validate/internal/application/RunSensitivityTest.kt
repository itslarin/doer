package com.example.doer.validate.internal.application

import com.example.doer.feed.soccer.FeedTestSupport
import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.feed.soccer.ClvSkeleton
import com.example.doer.feed.soccer.ReplayBet
import com.example.doer.feed.soccer.ReplayReport
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import com.example.doer.strategy.StrategyDescriptor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate

class RunSensitivityTest {

    @TempDir
    lateinit var tempDir: Path

    private val closingX1x2 = mapOf(
        Selection.HOME to BigDecimal("2.00"),
        Selection.DRAW to BigDecimal("3.50"),
        Selection.AWAY to BigDecimal("4.00"),
    )

    private fun bet(
        fixture: String,
        clvPositive: Boolean,
        roiPositive: Boolean = clvPositive,
        outcome: BetOutcome = BetOutcome.WON,
    ): ReplayBet {
        val oddsTaken = if (clvPositive) BigDecimal("2.20") else BigDecimal("1.80")
        val profit = if (outcome == BetOutcome.PENDING) {
            BigDecimal.ZERO
        } else {
            if (roiPositive) BigDecimal("10.00") else BigDecimal("-10.00")
        }
        return ReplayBet(
            fixtureId = FixtureId(fixture),
            market = Market.X1X2,
            selection = Selection.HOME,
            stake = Money.of("100.00"),
            odds = oddsTaken,
            placedAt = Instant.parse("2024-08-01T00:00:00Z"),
            outcome = outcome,
            payout = Money.of(if (outcome == BetOutcome.WON) "220.00" else "0.00"),
            profit = Money(profit),
            closingReferenceOdds = closingX1x2[Selection.HOME],
            closingMarketOdds = closingX1x2,
        )
    }

    private fun report(vararg bets: ReplayBet): ReplayReport {
        val settled = bets.filter { it.outcome != BetOutcome.PENDING }
        val turnover = settled.fold(Money.ZERO) { acc, item -> acc + item.stake }
        val pnl = settled.fold(Money.ZERO) { acc, item -> acc + item.profit }
        val roi = if (turnover.isPositive) {
            pnl.units.divide(turnover.units, 6, java.math.RoundingMode.HALF_UP)
        } else {
            null
        }
        return ReplayReport(
            season = "2425",
            leagueCode = "E0",
            strategy = StrategyDescriptor("test", "v1", false),
            producesEvidence = false,
            notice = "не доказательство",
            fixturesTotal = bets.map { it.fixtureId }.distinct().size,
            betsPlaced = bets.size,
            betsSettled = settled.size,
            openPositions = bets.size - settled.size,
            turnover = turnover,
            pnl = pnl,
            roi = roi,
            openingBankroll = Money.of("300000.00"),
            closingBankroll = Money.of("300000.00"),
            bets = bets.toList(),
            clv = ClvSkeleton(bets.size, bets.size, BigDecimal.ONE),
        )
    }

    private fun positiveReport(vararg fixtures: String = arrayOf("f1")): ReplayReport =
        report(*fixtures.map { bet(it, clvPositive = true, roiPositive = true) }.toTypedArray())

    private fun negativeReport(vararg fixtures: String = arrayOf("f1")): ReplayReport =
        report(*fixtures.map { bet(it, clvPositive = false, roiPositive = false) }.toTypedArray())

    private fun runner(source: ReplayRunSource) = RunSensitivity(
        source = source,
        seed = 0,
        replicates = 200,
    )

    @Test
    fun `сетка 4 плюс 4 с общей базовой точкой, флаги baseline и conservative`() {
        val requests = mutableListOf<ReplayRunRequest>()
        val outcome = runner { request ->
            requests += request
            positiveReport()
        }.run("2425")

        assertEquals(7, requests.size, "4 lookback + 4 offset - общая точка (72, 48)")
        assertEquals(7, requests.map { it.lookbackHours to it.settlementOffsetHours }.distinct().size)

        val lookback = outcome.report.lookback
        assertEquals(listOf(24, 48, 72, 120), lookback.map { it.hours })
        assertTrue(lookback.single { it.baseline }.hours == 72)
        assertTrue(lookback.single { it.conservative }.hours == 120)
        assertTrue(lookback.none { it.leakSuspected })

        val offset = outcome.report.settlementOffset
        assertEquals(listOf(24, 48, 72, 120), offset.map { it.hours })
        assertTrue(offset.single { it.baseline }.hours == 48)
        assertTrue(offset.single { it.conservative }.hours == 120)
        assertTrue(offset.none { it.leakSuspected })

        assertFalse(outcome.leakSuspected)
        assertFalse(outcome.lookbackLeakSuspected)
        assertFalse(outcome.offsetLeakSuspected)
        assertFalse(outcome.missingTimeLeakSuspected)
        assertEquals(0, outcome.missingTimeFixtures)

        val lookbackRuns = requests.filter { it.settlementOffsetHours == 48 }
        assertEquals(setOf(24, 48, 72, 120), lookbackRuns.map { it.lookbackHours }.toSet())
        val offsetRuns = requests.filter { it.lookbackHours == 72 }
        assertEquals(setOf(24, 48, 72, 120), offsetRuns.map { it.settlementOffsetHours }.toSet())
    }

    @Test
    fun `край только на коротком lookback - LEAK_SUSPECTED`() {
        val outcome = runner { request ->
            if (request.settlementOffsetHours == 48) {
                if (request.lookbackHours < 72) positiveReport() else negativeReport()
            } else {
                negativeReport()
            }
        }.run("2425")

        assertTrue(outcome.lookbackLeakSuspected)
        assertFalse(outcome.offsetLeakSuspected)
        assertTrue(outcome.leakSuspected)
        assertTrue(outcome.report.lookback.all { it.leakSuspected })
        assertTrue(outcome.report.lookback.first { it.hours == 24 }.clvShin.mean > BigDecimal.ZERO)
        assertTrue(outcome.report.lookback.first { it.hours == 72 }.clvShin.mean < BigDecimal.ZERO)
        assertTrue(outcome.report.lookback.first { it.hours == 120 }.clvShin.mean < BigDecimal.ZERO)
    }

    @Test
    fun `разный знак CLV между 72 и 120 часами - LEAK_SUSPECTED`() {
        val outcome = runner { request ->
            when {
                request.lookbackHours == 72 && request.settlementOffsetHours == 48 -> positiveReport()
                request.lookbackHours == 120 && request.settlementOffsetHours == 48 -> negativeReport()
                else -> report(bet("f1", clvPositive = true, roiPositive = true))
            }
        }.run("2425")

        assertTrue(outcome.lookbackLeakSuspected)
        assertTrue(outcome.report.lookback.all { it.leakSuspected })
    }

    @Test
    fun `ROI только при раннем offset - LEAK_SUSPECTED`() {
        val outcome = runner { request ->
            if (request.settlementOffsetHours == 48) {
                report(bet("f1", clvPositive = true, roiPositive = false))
            } else if (request.settlementOffsetHours == 24) {
                report(bet("f1", clvPositive = true, roiPositive = true))
            } else {
                report(bet("f1", clvPositive = true, roiPositive = false))
            }
        }.run("2425")

        assertTrue(outcome.offsetLeakSuspected)
        assertFalse(outcome.lookbackLeakSuspected)
        assertTrue(outcome.leakSuspected)
        assertTrue(outcome.report.settlementOffset.all { it.leakSuspected })
    }

    @Test
    fun `пустое Time - счётчик матчей и прогон без них, различие знака - LEAK_SUSPECTED`() {
        val env = FeedTestSupport.env(tempDir)
        val date = LocalDate.of(2024, 8, 10)
        FeedTestSupport.registerFixture(env.registry, "E0", date, "Blank Home", "Blank Away")
        val header = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR,AvgH,AvgD,AvgA,AvgCH,AvgCD,AvgCA,Avg>2.5,Avg<2.5,AvgC>2.5,AvgC<2.5,PSCH,PSCD,PSCA"
        val row = "E0,10/08/24,,Blank Home,Blank Away,1,0,H,2.00,3.50,4.00,2.10,3.40,3.80,1.90,1.90,1.95,1.85,2.05,3.50,4.00"
        env.loader.load(
            url = "https://example.test/E0-blank-time.csv",
            bytes = FeedTestSupport.csv(header, row),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        val missingIds = env.store.activeFixtures()
            .filter { it.kickoffTimeMissing }
            .map { it.fixtureId }
            .toSet()
        assertEquals(setOf(FixtureId(env.catalog.resolve("soccer", "E0", date, "Blank Home", "Blank Away")!!.value)), missingIds)

        val requests = mutableListOf<ReplayRunRequest>()
        val outcome = runner { request ->
            requests += request
            if (request.excludeMissingTimeFixtures) negativeReport() else positiveReport()
        }.run("2425", missingTimeFixtures = missingIds)

        assertEquals(1, outcome.missingTimeFixtures)
        assertTrue(outcome.missingTimeLeakSuspected)
        assertTrue(outcome.leakSuspected)
        assertTrue(outcome.report.lookback.all { it.leakSuspected })
        assertTrue(outcome.report.settlementOffset.all { it.leakSuspected })
        assertEquals(
            1,
            requests.count { it.excludeMissingTimeFixtures },
            "прогон без матчей с пустым Time должен быть отдельным",
        )
    }

    @Test
    fun `без матчей с пустым Time дополнительный прогон не нужен`() {
        val requests = mutableListOf<ReplayRunRequest>()
        val outcome = runner { request ->
            requests += request
            if (request.excludeMissingTimeFixtures) negativeReport() else positiveReport()
        }.run("2425")

        assertEquals(0, outcome.missingTimeFixtures)
        assertFalse(outcome.missingTimeLeakSuspected)
        assertTrue(requests.none { it.excludeMissingTimeFixtures })
    }
}

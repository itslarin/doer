package com.example.doer.feed.soccer

import com.example.doer.staking.fixedStakingRegistry
import com.example.doer.staking.internal.domain.FixedFlatStakingPolicy
import com.example.doer.staking.internal.domain.FlatStakingPolicy
import com.example.doer.feed.soccer.internal.application.ReplayRunner
import com.example.doer.shared.Selection
import com.example.doer.shared.LedgerEvent
import com.example.doer.strategy.soccer.internal.application.StubStrategy

import com.example.doer.exec.internal.adapter.outbound.paper.PaperVenueAdapter
import com.example.doer.feed.soccer.FeedTestSupport
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.risk.internal.application.MinimalRiskControl
import com.example.doer.shared.AccountId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate

class ReplayRunnerTest {

    @TempDir
    lateinit var tempDir: Path

    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")
    private val paperVenue = VenueId("PAPER")
    private val genesisAt = Instant.parse("2024-08-01T00:00:00Z")
    private val marketAvg = com.example.doer.shared.BookmakerId("MARKET_AVG")

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, BigDecimal(expected).compareTo(actual.units), "ожидалось $expected, получено ${actual.units}")
    }

    private class Fixture(
        val env: FeedTestSupport.Env,
        val ledger: InMemoryLedgerPort,
        val paper: PaperVenueAdapter,
        val clock: ReplayClock,
    )

    private fun loaded(risk: MinimalRiskControl = MinimalRiskControl()): Fixture {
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
        ledger.append(LedgerEvent.EnvelopeOpened(genesisAt, account, Money.of("300000")))
        val clock = ReplayClock(genesisAt)
        val paper = PaperVenueAdapter(paperVenue, clock)
        return Fixture(env, ledger, paper, clock)
    }

    private fun runner(f: Fixture, risk: MinimalRiskControl = MinimalRiskControl()) = ReplayRunner(
        history = f.env.store,
        strategy = StubStrategy(),
        stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(BigDecimal("0.015"))),
        risk = risk,
        venue = f.paper,
        ledger = f.ledger,
        clock = f.clock,
        accountId = account,
        quoteBookmaker = marketAvg,
    )

    @Test
    fun `replay сезона - ставки, P&L, ROI, CLV-скелет и пометка не-доказательства`() {
        val f = loaded()
        val report = runner(f).replay("2425", "E0")

        assertFalse(report.producesEvidence)
        assertFalse(report.strategy.producesEvidence)
        assertTrue(report.notice.contains("не доказательство"), "пометка обязательна: ${report.notice}")
        assertEquals(3, report.fixturesTotal)
        assertEquals(3, report.betsPlaced)
        assertEquals(2, report.betsSettled)
        assertEquals(1, report.openPositions)
        assertTrue(report.bets.all { it.selection == Selection.HOME })

        val (first, second, third) = report.bets
        assertEquals(BetOutcome.WON, first.outcome)
        assertMoney("4500", first.stake)
        assertMoney("9000", first.payout)
        assertMoney("4500", first.profit)
        assertMoney("4432.50", second.stake)
        assertEquals(BetOutcome.LOST, second.outcome)
        assertMoney("0", second.payout)
        assertMoney("-4432.50", second.profit)
        assertMoney("4501.01", third.stake)
        assertEquals(BetOutcome.PENDING, third.outcome)

        assertMoney("8932.50", report.turnover)
        assertMoney("67.50", report.pnl)
        assertNotNull(report.roi)
        assertEquals(
            0,
            report.roi!!.compareTo(BigDecimal("67.50").divide(BigDecimal("8932.50"), 6, RoundingMode.HALF_UP)),
        )
        assertMoney("300000", report.openingBankroll)
        assertMoney("295566.49", report.closingBankroll)
        assertMoney("295566.49", f.ledger.bankroll(account))
        assertMoney("0", f.ledger.reserved(account, paperVenue))
        assertMoney("4501.01", f.ledger.exposure(account, third.fixtureId).gross)

        assertEquals(3, report.clv.betsTotal)
        assertEquals(2, report.clv.betsWithReference)
        assertEquals(0, BigDecimal("0.666667").compareTo(report.clv.referenceShare))
        assertNull(report.clv.value, "CLV-метрика не подменяется суррогатом в скелете")
        assertTrue(report.clv.note.contains("CAP-VALIDATE"))
        assertNotNull(first.closingReferenceOdds)
        assertNull(second.closingReferenceOdds)
        assertNotNull(third.closingReferenceOdds)
    }

    @Test
    fun `risk-контроль - то же решение проходит, превышение потолка отклоняет`() {
        val f = loaded()
        val strictControl = MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal("0.01"))
        val report = runner(f, strictControl).replay("2425", "E0")

        assertEquals(0, report.betsPlaced, "ставка 1.5% отклонена потолком 1%")
        assertMoney("0", report.turnover)
        assertMoney("0", report.pnl)
        assertNull(report.roi)
        assertMoney("300000", report.closingBankroll)
        assertMoney("300000", f.ledger.bankroll(account))
        assertEquals(0, report.clv.betsTotal)

        val events = f.ledger.events(account).toList()
        assertEquals(1, events.size, "отказ risk-контроля не оставляет побочных событий в ledger")
        assertTrue(events.single() is LedgerEvent.EnvelopeOpened)
    }

    @Test
    fun `без активной StakingPolicy ставки не предлагаются - POLICY_NOT_CONFIGURED`() {
        val f = loaded()
        val runner = ReplayRunner(
            history = f.env.store,
            strategy = StubStrategy(),
            stakingPolicies = com.example.doer.staking.FixedStakingPolicyRegistry(account, null),
            risk = MinimalRiskControl(),
            venue = f.paper,
            ledger = f.ledger,
            clock = f.clock,
            accountId = account,
            quoteBookmaker = marketAvg,
        )

        val report = runner.replay("2425", "E0")

        assertEquals(0, report.betsPlaced)
        assertMoney("0", report.turnover)
        assertMoney("300000", f.ledger.bankroll(account))
        assertEquals(1, f.ledger.events(account).toList().size, "только genesis, без побочных событий")
    }

    @Test
    fun `fixed-flat-fraction держит ставку от первоначального банкролла после убытка и выигрыша`() {
        val f = loaded()
        val runner = ReplayRunner(
            history = f.env.store,
            strategy = StubStrategy(),
            stakingPolicies = fixedStakingRegistry(
                account,
                FixedFlatStakingPolicy(BigDecimal("0.015"), version = "v-archive"),
            ),
            risk = MinimalRiskControl(),
            venue = f.paper,
            ledger = f.ledger,
            clock = f.clock,
            accountId = account,
            quoteBookmaker = marketAvg,
        )

        val report = runner.replay("2425", "E0")
        assertEquals(3, report.betsPlaced)
        report.bets.forEach { assertMoney("4500.00", it.stake) }
    }

    @Test
    fun `replay проходит через PaperVenueAdapter и пишет исполнения в ledger по матчам`() {
        val f = loaded()
        val report = runner(f).replay("2425", "E0")
        val manUtd = f.env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")
        assertNotNull(manUtd)
        val events = f.ledger.events(account).toList()
        assertTrue(events.any { it is VenueLedgerEvent.OrderFilled && it.venueId == paperVenue })
        assertTrue(events.any { it is VenueLedgerEvent.PositionSettled && it.orderId.value.isNotBlank() })
        assertEquals(report.betsPlaced, events.count { it is VenueLedgerEvent.OrderFilled })
        assertEquals(FixtureId(manUtd!!.value), report.bets.first().fixtureId)
    }
}

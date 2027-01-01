package com.example.doer.risk

import com.example.doer.risk.internal.application.AccountRiskControl
import com.example.doer.ledger.PortfolioSnapshot
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleId
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.MarketKey
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.RiskReject
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

class AccountRiskControlTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val accountA = AccountId("acc-a")
    private val accountB = AccountId("acc-b")
    private val venue = VenueId("PAPER")
    private val otherVenue = VenueId("OTHER")
    private val fixture = FixtureId("f-1")
    private val clock = ReplayClock(now)
    private val store = InMemoryRiskConstitutionStore()
    private val control = AccountRiskControl(store, clock)

    private fun constitution(
        accountId: AccountId,
        version: String = "c-v1",
        stakeFraction: String = "0.05",
        eventExposure: String = "0.10",
        drawdown: String = "0.20",
        concurrent: Int = 2,
        venues: Set<VenueId> = setOf(venue),
        markets: Set<MarketKey> = setOf(Market.X1X2.toMarketKey()),
    ) = RiskConstitution(
        accountId = accountId,
        version = version,
        maxStakeFractionOfAvailable = BigDecimal(stakeFraction),
        maxEventExposureFraction = BigDecimal(eventExposure),
        maxDrawdownFraction = BigDecimal(drawdown),
        maxConcurrentOrders = concurrent,
        allowedVenues = venues,
        allowedMarkets = markets,
    )

    private fun activate(constitution: RiskConstitution, effectiveAt: Instant = now) {
        store.append(constitution, createdAt = now, effectiveAt = effectiveAt)
    }

    private fun context(
        accountId: AccountId = accountA,
        available: String = "1000",
        bankroll: String = "1000",
        drawdown: String = "0",
        exposure: Map<FixtureId, Exposure> = emptyMap(),
        openOrders: Int = 0,
        fixtureId: FixtureId = fixture,
    ) = RiskContext(
        accountId = accountId,
        available = Money.of(available),
        portfolio = PortfolioSnapshot(
            bankroll = Money.of(bankroll),
            peak = Money.of(bankroll),
            drawdown = BigDecimal(drawdown),
            losingStreak = 0,
        ),
        exposureByFixture = exposure,
        openOrders = openOrders,
    )

    private fun intent(
        stake: String = "50",
        accountId: AccountId = accountA,
        venueId: VenueId = venue,
        market: MarketKey = Market.X1X2.toMarketKey(),
        minOdds: String = "2.0",
        fixtureId: FixtureId = fixture,
    ) = BundleIntent(
        bundleId = BundleId("b-1"),
        accountId = accountId,
        legs = listOf(
            LegIntent(
                venueId = venueId,
                fixtureId = fixtureId,
                market = market,
                selection = Selection.HOME,
                stake = Money.of(stake),
                minOdds = BigDecimal(minOdds),
            ),
        ),
    )

    private fun rejectCode(decision: BundleDecision): RiskReject =
        (decision as BundleDecision.Rejected).code

    @Test
    fun `ставка в пределах конституции допускается`() {
        activate(constitution(accountA))
        val decision = control.decide(intent(), context())
        assertTrue(decision is BundleDecision.Accepted)
        assertEquals("c-v1", control.constitutionVersion(accountA))
    }

    @Test
    fun `без активной конституции - отказ CONSTITUTION_INCOMPLETE`() {
        assertEquals(RiskReject.CONSTITUTION_INCOMPLETE, rejectCode(control.decide(intent(), context())))
        assertEquals("", control.constitutionVersion(accountA))
    }

    @Test
    fun `неположительная ставка и некорректный коэффициент отклоняются`() {
        activate(constitution(accountA))
        assertEquals(RiskReject.STAKE_CAP, rejectCode(control.decide(intent(stake = "0"), context())))
        assertEquals(RiskReject.MIN_ODDS_UNMET, rejectCode(control.decide(intent(minOdds = "1.0"), context())))
    }

    @Test
    fun `площадка и рынок вне конституции отклоняются`() {
        activate(constitution(accountA))
        assertEquals(RiskReject.VENUE_NOT_ALLOWED, rejectCode(control.decide(intent(venueId = otherVenue), context())))
        assertEquals(RiskReject.MARKET_NOT_ALLOWED, rejectCode(control.decide(intent(market = Market.OU_2_5.toMarketKey()), context())))
    }

    @Test
    fun `число открытых ордеров и просадка отклоняются по лимитам`() {
        activate(constitution(accountA, concurrent = 2, drawdown = "0.20"))
        assertEquals(RiskReject.CONCURRENT_ORDERS, rejectCode(control.decide(intent(), context(openOrders = 2))))
        assertEquals(RiskReject.DRAWDOWN_CAP, rejectCode(control.decide(intent(), context(drawdown = "0.20"))))
        assertEquals(RiskReject.DRAWDOWN_CAP, rejectCode(control.decide(intent(), context(drawdown = "0.25"))))
    }

    @Test
    fun `экспозиция события считается по gross и ограничена долей банкролла`() {
        activate(constitution(accountA, eventExposure = "0.10"))
        val existing = mapOf(fixture to Exposure(net = Money.of("60"), gross = Money.of("60")))
        // bankroll 1000 * 0.10 = 100; 60 + 50 = 110 > 100
        assertEquals(RiskReject.EVENT_EXPOSURE, rejectCode(control.decide(intent(stake = "50"), context(exposure = existing))))
        // 60 + 40 = 100 — на границе допустимо
        assertTrue(control.decide(intent(stake = "40"), context(exposure = existing)) is BundleDecision.Accepted)
    }

    @Test
    fun `потолок ставки от available и достаточность available`() {
        activate(constitution(accountA, stakeFraction = "0.05"))
        assertEquals(RiskReject.STAKE_CAP, rejectCode(control.decide(intent(stake = "50.01"), context())))

        val small = constitution(accountA, version = "c-v2", stakeFraction = "1")
        activate(small, effectiveAt = now.plusSeconds(60))
        clock.advanceTo(now.plusSeconds(60))
        assertEquals(
            RiskReject.INSUFFICIENT_AVAILABLE,
            rejectCode(control.decide(intent(stake = "50"), context(available = "40", bankroll = "40"))),
        )
    }

    @Test
    fun `MarketKey wildcard разрешает линию, а другие семейства отклоняет`() {
        activate(
            constitution(
                accountA,
                markets = setOf(
                    MarketKey("basketball:ml:ft"),
                    MarketKey("basketball:spread:ft:*"),
                ),
            ),
        )
        assertTrue(
            control.decide(intent(market = MarketKey("basketball:ml:ft")), context()) is BundleDecision.Accepted,
        )
        assertTrue(
            control.decide(intent(market = MarketKey("basketball:spread:ft:-3.5")), context()) is BundleDecision.Accepted,
        )
        assertTrue(
            control.decide(intent(market = MarketKey("basketball:spread:ft:2")), context()) is BundleDecision.Accepted,
        )
        assertEquals(
            RiskReject.MARKET_NOT_ALLOWED,
            rejectCode(control.decide(intent(market = MarketKey("basketball:totals:ft:220.5")), context())),
        )
    }

    @Test
    fun `конституции счетов изолированы и активная версия выбирается по времени`() {
        activate(constitution(accountA, stakeFraction = "0.05"))
        activate(constitution(accountB, stakeFraction = "0.50"))
        val stake100 = intent(stake = "100")

        assertEquals(RiskReject.STAKE_CAP, rejectCode(control.decide(stake100, context(accountA))))
        assertTrue(control.decide(intent(stake = "100", accountId = accountB), context(accountB)) is BundleDecision.Accepted)

        val future = constitution(accountA, version = "c-v2", stakeFraction = "0.50")
        activate(future, effectiveAt = now.plusSeconds(3600))
        assertEquals("c-v1", control.constitutionVersion(accountA))
        assertEquals(RiskReject.STAKE_CAP, rejectCode(control.decide(stake100, context(accountA))))
        clock.advanceTo(now.plus(Duration.ofHours(1)))
        assertEquals("c-v2", control.constitutionVersion(accountA))
        assertTrue(control.decide(stake100, context(accountA)) is BundleDecision.Accepted)
        assertEquals(listOf("c-v1", "c-v2"), store.history(accountA).map { it.version })
    }
}
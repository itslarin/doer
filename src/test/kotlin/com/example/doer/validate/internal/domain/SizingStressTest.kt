package com.example.doer.validate.internal.domain

import com.example.doer.risk.internal.application.MinimalRiskControl
import com.example.doer.shared.AccountId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.staking.internal.domain.FlatStakingPolicy
import com.example.doer.staking.fixedStakingRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class SizingStressTest {

    private val account = AccountId("0190f5e0-0000-7000-8000-000000000001")

    private fun bet(
        fixture: String,
        won: Boolean,
        odds: String = "2.00",
        stake: String = "100.00",
        fairProb: String = "0.5000000000",
    ) = SizingStressBet(
        fixtureId = FixtureId(fixture),
        market = Market.X1X2,
        selection = Selection.HOME,
        odds = BigDecimal(odds),
        won = won,
        stake = BigDecimal(stake),
        fairProb = BigDecimal(fairProb),
    )

    private fun stress(
        bets: List<SizingStressBet>,
        stakingFraction: BigDecimal = BigDecimal("0.015"),
        riskCap: BigDecimal = BigDecimal("0.05"),
        threshold: BigDecimal = BigDecimal("0.10"),
        seed: Long = 42,
    ) = SizingStress(
        stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(stakingFraction)),
        risk = MinimalRiskControl(maxStakeFractionOfAvailable = riskCap),
        accountId = account,
        drawdownThreshold = threshold,
        simulations = 200,
        seed = seed,
    )

    @Test
    fun `сайзинг и оба стресс-сценария детерминированы при одном seed`() {
        val bets = listOf(
            bet("e1", won = true),
            bet("e2", won = false),
            bet("e3", won = true),
            bet("e4", won = false),
        )
        val first = stress(bets).run(bets, BigDecimal("10000.00"))
        val second = stress(bets).run(bets, BigDecimal("10000.00"))

        assertEquals(first, second)
        assertEquals(200, first.sizing.nSimulations)
        assertEquals(42, first.sizing.seed)
        assertEquals(0, BigDecimal("0.10").compareTo(first.sizing.drawdownThreshold))
        assertEquals(
            listOf(StressScenario.ROI_0, StressScenario.ROI_MINUS_2),
            first.stress.map { it.scenario },
        )
        assertTrue(first.sizing.maxRequiredStake > BigDecimal.ZERO)
        assertTrue(first.stress.all { it.metrics.nSimulations == 200 && it.metrics.seed == 42L })
    }

    @Test
    fun `стресс ROI минус 2 хуже ROI 0 по хвосту CVaR`() {
        val bets = listOf(
            bet("e1", won = true),
            bet("e2", won = false),
            bet("e3", won = true),
            bet("e4", won = false),
            bet("e5", won = true),
        )
        val result = stress(bets).run(bets, BigDecimal("10000.00"))
        val roi0 = result.stress.single { it.scenario == StressScenario.ROI_0 }.metrics
        val minus2 = result.stress.single { it.scenario == StressScenario.ROI_MINUS_2 }.metrics

        assertTrue(
            minus2.cvar < roi0.cvar,
            "при отрицательном сценарии хвост возврата должен быть хуже: ${minus2.cvar} vs ${roi0.cvar}",
        )
    }

    @Test
    fun `исчерпание банкролла и превышение просадки отражаются в метриках`() {
        val bets = listOf(
            bet("e1", won = true),
            bet("e2", won = false),
        )
        val result = stress(
            bets,
            stakingFraction = BigDecimal.ONE,
            riskCap = BigDecimal.ONE,
            threshold = BigDecimal("0.10"),
        ).run(bets, BigDecimal("10000.00"))

        assertTrue(result.sizing.probRuin > BigDecimal.ZERO, "проигрыш all-in обнуляет счёт")
        assertTrue(result.sizing.probDrawdownGtThreshold > BigDecimal.ZERO)
        assertTrue(result.stress.all { it.metrics.probRuin >= result.sizing.probRuin })
        assertTrue(result.sizing.maxRequiredStake > BigDecimal.ZERO)
    }

    @Test
    fun `пустая история не даёт ложных метрик`() {
        val result = stress(emptyList()).run(emptyList(), BigDecimal("10000.00"))

        assertEquals(0, BigDecimal.ZERO.compareTo(result.sizing.probRuin))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.sizing.cvar))
        assertEquals(2, result.stress.size)
    }
}

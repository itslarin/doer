package com.example.doer.staking

import com.example.doer.staking.internal.domain.LowerFixedFlatStakingPolicy
import com.example.doer.staking.internal.domain.UpperFixedFlatStakingPolicy

import com.example.doer.shared.AccountId
import com.example.doer.shared.Assessment
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class LowerUpperFixedFlatStakingPolicyTest {
    private val account = AccountId("acc-1")
    private val assessment = Assessment(
        fixtureId = FixtureId("f-1"),
        selection = Selection.HOME,
        fairProb = BigDecimal("0.5"),
        edge = BigDecimal.ZERO,
    )

    private fun context(available: String, initial: String = "300000") = StakingContext(
        accountId = account,
        available = Money.of(available),
        losingStreak = 0,
        drawdown = BigDecimal.ZERO,
        initialBankroll = Money.of(initial),
    )

    private fun stake(policy: StakingPort, available: String, initial: String = "300000"): BigDecimal =
        policy.size(assessment, context(available, initial)).units

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual), "ожидалось $expected, получено $actual")
    }

    @Test
    fun `lower — при росте банка ставка фиксирована, при падении пропорциональна банку`() {
        val policy = LowerFixedFlatStakingPolicy(BigDecimal("0.01"), version = "v1")
        assertEquals(StakingDescriptor("lower-fixed-flat-fraction", "v1"), policy.descriptor)

        assertAmount("3000.00", stake(policy, available = "500000")) // банк выше initial -> доля initial
        assertAmount("3000.00", stake(policy, available = "300000")) // равенство
        assertAmount("1000.00", stake(policy, available = "100000")) // банк ниже initial -> доля текущего
        assertAmount("0.00", stake(policy, available = "0"))
        assertAmount(
            "333.33",
            stake(
                LowerFixedFlatStakingPolicy(BigDecimal("0.333333")),
                available = "1000",
                initial = "1000",
            ),
        )
    }

    @Test
    fun `upper — при росте банка ставка пропорциональна банку, при падении фиксирована`() {
        val policy = UpperFixedFlatStakingPolicy(BigDecimal("0.01"), version = "v1")
        assertEquals(StakingDescriptor("upper-fixed-flat-fraction", "v1"), policy.descriptor)

        assertAmount("5000.00", stake(policy, available = "500000")) // банк выше initial -> доля текущего
        assertAmount("3000.00", stake(policy, available = "300000")) // равенство
        assertAmount("3000.00", stake(policy, available = "100000")) // банк ниже initial -> доля initial
        assertAmount("3000.00", stake(policy, available = "0")) // risk-контроль отклонит недостаток available
        assertAmount(
            "10.00",
            stake(
                UpperFixedFlatStakingPolicy(BigDecimal("0.01")),
                available = "500",
                initial = "1000",
            ),
        )
    }

    @Test
    fun `доля и версия проверяются для обеих политик`() {
        listOf(
            { f: BigDecimal -> LowerFixedFlatStakingPolicy(f) },
            { f: BigDecimal -> UpperFixedFlatStakingPolicy(f) },
        ).forEach { build ->
            assertThrows(IllegalArgumentException::class.java) { build(BigDecimal.ZERO) }
            assertThrows(IllegalArgumentException::class.java) { build(BigDecimal("1.01")) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            LowerFixedFlatStakingPolicy(BigDecimal("0.01"), version = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpperFixedFlatStakingPolicy(BigDecimal("0.01"), version = " ")
        }
    }
}

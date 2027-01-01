package com.example.doer.staking

import com.example.doer.staking.internal.domain.FixedFlatStakingPolicy

import com.example.doer.shared.AccountId
import com.example.doer.shared.Assessment
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class FixedFlatStakingPolicyTest {
    private val account = AccountId("acc-1")
    private val assessment = Assessment(
        fixtureId = FixtureId("f-1"),
        selection = Selection.HOME,
        fairProb = BigDecimal("0.5"),
        edge = BigDecimal.ZERO,
    )

    private fun context(
        available: String = "300000",
        initial: String = "300000",
        losingStreak: Int = 0,
        drawdown: String = "0",
    ) = StakingContext(
        accountId = account,
        available = Money.of(available),
        losingStreak = losingStreak,
        drawdown = BigDecimal(drawdown),
        initialBankroll = Money.of(initial),
    )

    @Test
    fun `ставка всегда равна доле первоначального размера счёта`() {
        val policy = FixedFlatStakingPolicy(BigDecimal("0.015"), version = "v1")
        assertEquals(StakingDescriptor("fixed-flat-fraction", "v1"), policy.descriptor)
        val expected = BigDecimal("4500.00")

        assertEquals(
            0,
            expected.compareTo(policy.size(assessment, context()).units),
        )
        // available упал после убытков, серия убытков и просадка — ставка та же
        assertEquals(
            0,
            expected.compareTo(
                policy.size(
                    assessment,
                    context(available = "90000", losingStreak = 5, drawdown = "0.70"),
                ).units,
            ),
        )
        // available вырос — ставка всё равно от первоначального размера
        assertEquals(
            0,
            expected.compareTo(policy.size(assessment, context(available = "500000")).units),
        )
    }

    @Test
    fun `база — initialBankroll, а не available, и параметр должен быть в диапазоне`() {
        val policy = FixedFlatStakingPolicy(BigDecimal("0.02"))
        val proposed = policy.size(
            assessment,
            context(initial = "10000", available = "1000"),
        )
        assertEquals(0, BigDecimal("200.00").compareTo(proposed.units))
        assertThrows(IllegalArgumentException::class.java) {
            FixedFlatStakingPolicy(BigDecimal.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FixedFlatStakingPolicy(BigDecimal("1.01"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            FixedFlatStakingPolicy(BigDecimal("0.015"), version = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            context(initial = "0")
        }
    }
}

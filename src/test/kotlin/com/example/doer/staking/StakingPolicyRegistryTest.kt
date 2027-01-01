package com.example.doer.staking

import com.example.doer.staking.internal.application.StoreBackedStakingPolicyRegistry
import com.example.doer.staking.internal.application.DefaultStakingPolicyFactory

import com.example.doer.shared.AccountId
import com.example.doer.shared.Assessment
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class StakingPolicyRegistryTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val accountA = AccountId("acc-a")
    private val accountB = AccountId("acc-b")
    private val clock = ReplayClock(now)
    private val store = InMemoryStakingPolicyConfigStore()
    private val registry = StoreBackedStakingPolicyRegistry(store, DefaultStakingPolicyFactory(), clock)

    private fun config(account: AccountId, version: String, fraction: String) = AccountStakingPolicyConfig(
        accountId = account,
        descriptor = StakingDescriptor("flat-fraction", version),
        params = mapOf("fraction_of_available" to fraction),
    )

    private val assessment = Assessment(
        fixtureId = FixtureId("f-1"),
        selection = Selection.HOME,
        fairProb = BigDecimal("0.5"),
        edge = BigDecimal.ZERO,
    )

    @Test
    fun `политика разрешается по счёту и видит только его контекст`() {
        store.append(config(accountA, "a-v1", "0.01"), createdAt = now, effectiveAt = now)
        store.append(config(accountB, "b-v1", "0.10"), createdAt = now, effectiveAt = now)

        val resolvedA = registry.resolve(accountA) as StakingPolicyResolution.Configured
        val resolvedB = registry.resolve(accountB) as StakingPolicyResolution.Configured
        assertEquals("a-v1", resolvedA.binding.descriptor.version)
        assertEquals("b-v1", resolvedB.binding.descriptor.version)

        val contextA = StakingContext(
            accountA,
            Money.of("10000"),
            losingStreak = 3,
            drawdown = BigDecimal("0.2"),
            initialBankroll = Money.of("10000"),
        )
        val contextB = StakingContext(
            accountB,
            Money.of("10000"),
            losingStreak = 0,
            drawdown = BigDecimal.ZERO,
            initialBankroll = Money.of("10000"),
        )
        assertEquals(0, BigDecimal("100.00").compareTo(resolvedA.binding.policy.size(assessment, contextA).units))
        assertEquals(0, BigDecimal("1000.00").compareTo(resolvedB.binding.policy.size(assessment, contextB).units))
    }

    @Test
    fun `отсутствие политики - POLICY_NOT_CONFIGURED без значения по умолчанию`() {
        val missing = registry.resolve(accountA)
        assertTrue(missing is StakingPolicyResolution.NotConfigured)
        assertEquals(StakingReject.POLICY_NOT_CONFIGURED, (missing as StakingPolicyResolution.NotConfigured).code)
        assertNull(store.activeAt(accountA, now))
    }

    @Test
    fun `версии политики активны по effective_at и сохраняются в истории`() {
        store.append(config(accountA, "a-v1", "0.01"), createdAt = now, effectiveAt = now)
        store.append(config(accountA, "a-v2", "0.05"), createdAt = now.plusSeconds(1), effectiveAt = now.plusSeconds(3600))

        assertEquals("a-v1", (registry.resolve(accountA) as StakingPolicyResolution.Configured).binding.descriptor.version)
        clock.advanceTo(now.plusSeconds(3600))
        assertEquals("a-v2", (registry.resolve(accountA) as StakingPolicyResolution.Configured).binding.descriptor.version)
        assertEquals(listOf("a-v1", "a-v2"), store.history(accountA).map { it.descriptor.version })
        assertEquals("a-v1", store.history(accountA).first().descriptor.version)
    }
}

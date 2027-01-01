package com.example.doer.staking

import com.example.doer.staking.internal.application.DefaultStakingPolicyFactory

import com.example.doer.staking.internal.domain.FixedFlatStakingPolicy
import com.example.doer.staking.internal.domain.LowerFixedFlatStakingPolicy
import com.example.doer.staking.internal.domain.UpperFixedFlatStakingPolicy

import com.example.doer.shared.AccountId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class StakingPolicyConfigTest {
    private val account = AccountId("acc-1")

    private fun flat(
        version: String = "v1",
        fraction: String = "0.015",
        accountId: AccountId = account,
    ) = AccountStakingPolicyConfig(
        accountId = accountId,
        descriptor = StakingDescriptor("flat-fraction", version),
        params = mapOf("fraction_of_available" to fraction),
    )

    @Test
    fun `контракт flat-fraction требует fraction_of_available в диапазоне 0 до 1`() {
        assertEquals(BigDecimal("0.015"), flat().flatFraction())
        assertThrows(IllegalArgumentException::class.java) { flat(fraction = "0") }
        assertThrows(IllegalArgumentException::class.java) { flat(fraction = "1.01") }
        assertThrows(IllegalArgumentException::class.java) { flat(fraction = "abc") }
        assertThrows(IllegalArgumentException::class.java) {
            flat().copy(params = mapOf("other" to "0.1"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            flat().copy(params = mapOf("fraction_of_available" to "0.015", "extra" to "0.1"))
        }
        assertThrows(IllegalArgumentException::class.java) { flat(version = " ") }
        assertThrows(IllegalArgumentException::class.java) { flat(accountId = AccountId(" ")) }
    }

    @Test
    fun `JSON-кодек делает round-trip и отклоняет невалидный контракт`() {
        val encoded = StakingPolicyConfigJson.encode(flat())
        val decoded = StakingPolicyConfigJson.decode(encoded)
        assertEquals(flat(), decoded)
        assertEquals(encoded, StakingPolicyConfigJson.encode(decoded))

        assertThrows(IllegalArgumentException::class.java) {
            StakingPolicyConfigJson.decode(encoded.replace("\"version\":\"v1\"", "\"x\":\"v1\""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            StakingPolicyConfigJson.decode(encoded.replaceFirst("{", "{\"extra\":1,"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            StakingPolicyConfigJson.decode(encoded.replace("\"0.015\"", "0.015"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            StakingPolicyConfigJson.decode(encoded.replace("\"fraction_of_available\"", "\"other\""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            StakingPolicyConfigJson.decode("not-json")
        }
    }

    @Test
    fun `фабрика создаёт flat-fraction с явной долей и версией, неизвестная политика - ошибка`() {
        val factory = DefaultStakingPolicyFactory()
        val policy = factory.create(flat(version = "v7", fraction = "0.02"))
        assertEquals(StakingDescriptor("flat-fraction", "v7"), policy.descriptor)
        val size = policy.size(
            com.example.doer.shared.Assessment(
                fixtureId = com.example.doer.shared.FixtureId("f-1"),
                selection = com.example.doer.shared.Selection.HOME,
                fairProb = BigDecimal("0.5"),
                edge = BigDecimal.ZERO,
            ),
            StakingContext(
                account,
                com.example.doer.shared.Money.of("1000"),
                0,
                BigDecimal.ZERO,
                initialBankroll = com.example.doer.shared.Money.of("1000"),
            ),
        )
        assertEquals(0, BigDecimal("20.00").compareTo(size.units))
        assertThrows(IllegalArgumentException::class.java) {
            factory.create(flat().copy(descriptor = StakingDescriptor("martingale", "v1")))
        }
    }

    @Test
    fun `контракт и фабрика поддерживают fixed-flat-fraction с fraction_of_available`() {
        val config = AccountStakingPolicyConfig(
            accountId = account,
            descriptor = StakingDescriptor("fixed-flat-fraction", "v2"),
            params = mapOf("fraction_of_available" to "0.015"),
        )
        assertEquals(BigDecimal("0.015"), config.fixedFlatFraction())
        assertThrows(IllegalArgumentException::class.java) { config.flatFraction() }
        assertThrows(IllegalArgumentException::class.java) {
            config.copy(params = mapOf("fraction_of_available" to "0"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            config.copy(params = mapOf("fraction_of_available" to "0.015", "extra" to "1"))
        }
        val policy = DefaultStakingPolicyFactory().create(config)
        assertTrue(policy is FixedFlatStakingPolicy)
        assertEquals(StakingDescriptor("fixed-flat-fraction", "v2"), policy.descriptor)
        val encoded = StakingPolicyConfigJson.encode(config)
        assertEquals(config, StakingPolicyConfigJson.decode(encoded))
    }

    @Test
    fun `контракт и фабрика поддерживают lower и upper fixed-flat-fraction`() {
        val cases = listOf(
            Triple(
                "lower-fixed-flat-fraction",
                "v3",
                { p: StakingPort -> p is LowerFixedFlatStakingPolicy },
            ),
            Triple(
                "upper-fixed-flat-fraction",
                "v4",
                { p: StakingPort -> p is UpperFixedFlatStakingPolicy },
            ),
        )
        val factory = DefaultStakingPolicyFactory()
        for ((name, version, isType) in cases) {
            val config = AccountStakingPolicyConfig(
                accountId = account,
                descriptor = StakingDescriptor(name, version),
                params = mapOf("fraction_of_available" to "0.01"),
            )
            assertThrows(IllegalArgumentException::class.java) { config.flatFraction() }
            assertThrows(IllegalArgumentException::class.java) { config.fixedFlatFraction() }
            assertThrows(IllegalArgumentException::class.java) {
                config.copy(params = mapOf("fraction_of_available" to "0"))
            }
            assertThrows(IllegalArgumentException::class.java) {
                config.copy(params = mapOf("fraction_of_available" to "0.01", "extra" to "1"))
            }
            val policy = factory.create(config)
            assertTrue(isType(policy), "ожидался тип для $name, получен ${policy::class.simpleName}")
            assertEquals(StakingDescriptor(name, version), policy.descriptor)
            val encoded = StakingPolicyConfigJson.encode(config)
            assertEquals(config, StakingPolicyConfigJson.decode(encoded))
        }
    }
}

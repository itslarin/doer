package com.example.doer.control

import com.example.doer.control.internal.application.ControlService
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.risk.InMemoryRiskConstitutionStore
import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.RiskConstitutionJson
import com.example.doer.shared.AccountId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.MarketKey
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.UserId
import com.example.doer.shared.VenueId
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.internal.application.DefaultStakingPolicyFactory
import com.example.doer.staking.InMemoryStakingPolicyConfigStore
import com.example.doer.staking.StakingDescriptor
import com.example.doer.staking.StakingPolicyConfigJson
import com.example.doer.staking.StakingPolicyResolution
import com.example.doer.staking.internal.application.StoreBackedStakingPolicyRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

class ControlConfigServiceTest {
    private val opener = UserId("0190f5e0-0000-7000-8000-000000000001")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000002")
    private val viewer = UserId("0190f5e0-0000-7000-8000-000000000003")
    private val store = InMemoryControlStore()
    private val configStore = InMemoryAccountConfigStore()
    private val riskStore = InMemoryRiskConstitutionStore()
    private val stakingStore = InMemoryStakingPolicyConfigStore()
    private val ledger = InMemoryLedgerPort()
    private val clock = ReplayClock(Instant.parse("2026-12-25T10:00:00Z"))
    private val delay = Duration.ofHours(1)

    private fun service(controlDelay: Duration? = delay) = ControlService(
        store = store,
        ledger = ledger,
        clock = clock,
        openAuthority = AccountOpenAuthority { it == opener },
        transactions = DirectTransactions,
        configStore = configStore,
        controlChangeDelay = controlDelay,
        stakingPolicyConfigStore = stakingStore,
        riskConstitutionStore = riskStore,
    )

    private fun stakingPayload(
        accountId: AccountId,
        version: String,
        fraction: String = "0.015",
    ): String = StakingPolicyConfigJson.encode(
        AccountStakingPolicyConfig(
            accountId = accountId,
            descriptor = StakingDescriptor("flat-fraction", version),
            params = mapOf("fraction_of_available" to fraction),
        ),
    )

    private fun openedAccount(): AccountId {
        listOf(opener, owner, viewer).forEach { store.createUser(it) }
        return (service().openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value.accountId
    }

    private fun payload(
        accountId: AccountId,
        version: String,
        stake: String = "0.05",
        event: String = "0.10",
        drawdown: String = "0.20",
        concurrent: Int = 2,
        venues: Set<VenueId> = setOf(VenueId("PAPER")),
        markets: Set<MarketKey> = setOf(Market.X1X2.toMarketKey()),
    ): String = RiskConstitutionJson.encode(
        RiskConstitution(
            accountId = accountId,
            version = version,
            maxStakeFractionOfAvailable = BigDecimal(stake),
            maxEventExposureFraction = BigDecimal(event),
            maxDrawdownFraction = BigDecimal(drawdown),
            maxConcurrentOrders = concurrent,
            allowedVenues = venues,
            allowedMarkets = markets,
        ),
    )

    @Test
    fun `первая конституция применяется мгновенно и только к своему счёту`() {
        val accountA = openedAccount()
        val svc = service()
        val result = svc.configureAccount(
            owner, accountA, ConfigKind.RISK_CONSTITUTION, "c-v1",
            payload(accountA, "c-v1"),
        )
        val stored = (result as ControlResult.Ok).value
        assertEquals(clock.now(), stored.effectiveAt)
        assertEquals("c-v1", configStore.activeAt(accountA, ConfigKind.RISK_CONSTITUTION, clock.now())?.version)
        assertEquals(listOf("c-v1"), configStore.history(accountA, ConfigKind.RISK_CONSTITUTION).map { it.version })
        assertTrue(configStore.history(accountA, ConfigKind.STAKING_POLICY).isEmpty())

        val denied = svc.configureAccount(
            viewer, accountA, ConfigKind.RISK_CONSTITUTION, "c-v2",
            payload(accountA, "c-v2", stake = "0.10"),
        )
        assertEquals(ControlReject.ACCESS_DENIED, (denied as ControlResult.Rejected).code)
        assertEquals(listOf("c-v1"), configStore.history(accountA, ConfigKind.RISK_CONSTITUTION).map { it.version })
    }

    @Test
    fun `ослабление конституции откладывается на control_change_delay`() {
        val account = openedAccount()
        val svc = service()
        svc.configureAccount(owner, account, ConfigKind.RISK_CONSTITUTION, "c-v1", payload(account, "c-v1"))
        clock.advanceTo(clock.now().plus(Duration.ofMinutes(10)))
        val loosened = svc.configureAccount(
            owner, account, ConfigKind.RISK_CONSTITUTION, "c-v2",
            payload(account, "c-v2", stake = "0.10"),
        ) as ControlResult.Ok

        assertEquals(clock.now().plus(delay), loosened.value.effectiveAt)
        assertEquals("c-v1", configStore.activeAt(account, ConfigKind.RISK_CONSTITUTION, clock.now())?.version)
        assertEquals("c-v1", configStore.activeAt(account, ConfigKind.RISK_CONSTITUTION, clock.now().plus(delay).minusSeconds(1))?.version)
        assertEquals("c-v2", configStore.activeAt(account, ConfigKind.RISK_CONSTITUTION, clock.now().plus(delay))?.version)
        assertEquals(listOf("c-v2"), configStore.pending(account, clock.now()).map { it.version })
    }

    @Test
    fun `смешанное изменение конституции отклоняется MIXED_CONFIG_CHANGE`() {
        val account = openedAccount()
        val svc = service()
        svc.configureAccount(owner, account, ConfigKind.RISK_CONSTITUTION, "c-v1", payload(account, "c-v1"))
        val rejected = svc.configureAccount(
            owner, account, ConfigKind.RISK_CONSTITUTION, "c-v2",
            payload(account, "c-v2", stake = "0.10", event = "0.05"),
        )
        assertEquals(ControlReject.MIXED_CONFIG_CHANGE, (rejected as ControlResult.Rejected).code)
        assertEquals("c-v1", configStore.activeAt(account, ConfigKind.RISK_CONSTITUTION, clock.now())?.version)
        assertEquals(listOf("c-v1"), configStore.history(account, ConfigKind.RISK_CONSTITUTION).map { it.version })
    }

    @Test
    fun `ужесточение мгновенно отменяет ожидающее ослабление`() {
        val account = openedAccount()
        val svc = service()
        svc.configureAccount(owner, account, ConfigKind.RISK_CONSTITUTION, "c-v1", payload(account, "c-v1"))
        clock.advanceTo(clock.now().plus(Duration.ofMinutes(1)))
        svc.configureAccount(
            owner, account, ConfigKind.RISK_CONSTITUTION, "c-v2",
            payload(account, "c-v2", stake = "0.10"),
        )
        clock.advanceTo(clock.now().plus(Duration.ofMinutes(5)))
        val tightened = svc.configureAccount(
            owner, account, ConfigKind.RISK_CONSTITUTION, "c-v3",
            payload(account, "c-v3", stake = "0.03"),
        ) as ControlResult.Ok

        assertEquals(clock.now(), tightened.value.effectiveAt)
        assertTrue(configStore.pending(account, clock.now()).isEmpty())
        val history = configStore.history(account, ConfigKind.RISK_CONSTITUTION)
        assertEquals(listOf("c-v1", "c-v2", "c-v3"), history.map { it.version })
        assertNotNull(history.single { it.version == "c-v2" }.cancelledAt)
        assertEquals("c-v3", configStore.activeAt(account, ConfigKind.RISK_CONSTITUTION, clock.now().plus(Duration.ofHours(5)))?.version)
    }

    @Test
    fun `без control_change_delay отложенная операция отклоняется fail closed`() {
        val account = openedAccount()
        val noDelay = service(controlDelay = null)
        assertTrue(
            noDelay.configureAccount(
                owner, account, ConfigKind.RISK_CONSTITUTION, "c-v1", payload(account, "c-v1"),
            ) is ControlResult.Ok,
        )
        val loosened = noDelay.configureAccount(
            owner, account, ConfigKind.RISK_CONSTITUTION, "c-v2",
            payload(account, "c-v2", stake = "0.10"),
        )
        assertEquals(ControlReject.CONTROL_DELAY_NOT_CONFIGURED, (loosened as ControlResult.Rejected).code)
        val policy = noDelay.configureAccount(
            owner, account, ConfigKind.STAKING_POLICY, "p-v1", stakingPayload(account, "p-v1"),
        )
        assertEquals(ControlReject.CONTROL_DELAY_NOT_CONFIGURED, (policy as ControlResult.Rejected).code)
        assertEquals(listOf("c-v1"), configStore.history(account, ConfigKind.RISK_CONSTITUTION).map { it.version })
        assertTrue(configStore.history(account, ConfigKind.STAKING_POLICY).isEmpty())
    }

    @Test
    fun `изменения стратегии и политики всегда отложены`() {
        val account = openedAccount()
        val svc = service()
        val policy = svc.configureAccount(
            owner, account, ConfigKind.STAKING_POLICY, "p-v1", stakingPayload(account, "p-v1"),
        ) as ControlResult.Ok
        assertEquals(clock.now().plus(delay), policy.value.effectiveAt)
        assertNull(configStore.activeAt(account, ConfigKind.STAKING_POLICY, clock.now()))
        assertEquals("p-v1", configStore.activeAt(account, ConfigKind.STAKING_POLICY, clock.now().plus(delay))?.version)
        assertEquals("p-v1", stakingStore.activeAt(account, clock.now().plus(delay))?.descriptor?.version)
        val registry = StoreBackedStakingPolicyRegistry(stakingStore, DefaultStakingPolicyFactory(), clock)
        assertTrue(registry.resolve(account) is StakingPolicyResolution.NotConfigured)
        clock.advanceTo(clock.now().plus(delay))
        assertTrue(registry.resolve(account) is StakingPolicyResolution.Configured)
        val strategy = svc.configureAccount(
            owner, account, ConfigKind.STRATEGY, "s-v1", "{}",
        ) as ControlResult.Ok
        assertEquals(clock.now().plus(delay), strategy.value.effectiveAt)
    }

    @Test
    fun `configureAccount синхронизирует типовые хранилища и отменяет их ожидающие версии`() {
        val account = openedAccount()
        val svc = service()
        svc.configureAccount(owner, account, ConfigKind.RISK_CONSTITUTION, "c-v1", payload(account, "c-v1"))
        assertEquals("c-v1", riskStore.activeAt(account, clock.now())?.version)

        svc.configureAccount(
            owner, account, ConfigKind.RISK_CONSTITUTION, "c-v2",
            payload(account, "c-v2", stake = "0.10"),
        )
        svc.configureAccount(
            owner, account, ConfigKind.STAKING_POLICY, "p-v1", stakingPayload(account, "p-v1"),
        )
        clock.advanceTo(clock.now().plus(Duration.ofMinutes(1)))
        svc.configureAccount(
            owner, account, ConfigKind.RISK_CONSTITUTION, "c-v3",
            payload(account, "c-v3", stake = "0.03"),
        )

        assertEquals("c-v3", riskStore.activeAt(account, clock.now())?.version)
        val future = clock.now().plus(Duration.ofHours(5))
        assertEquals("c-v3", riskStore.activeAt(account, future)?.version)
        assertNull(stakingStore.activeAt(account, future))
        val registry = StoreBackedStakingPolicyRegistry(stakingStore, DefaultStakingPolicyFactory(), clock)
        assertTrue(registry.resolve(account) is StakingPolicyResolution.NotConfigured)
    }

    @Test
    fun `payload конституции обязан совпадать со счётом и версией операции`() {
        val account = openedAccount()
        val svc = service()
        assertThrows(IllegalArgumentException::class.java) {
            svc.configureAccount(
                owner, account, ConfigKind.RISK_CONSTITUTION, "c-v1",
                payload(AccountId("other"), "c-v1"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            svc.configureAccount(
                owner, account, ConfigKind.RISK_CONSTITUTION, "c-v1",
                payload(account, "c-v2"),
            )
        }
    }
}
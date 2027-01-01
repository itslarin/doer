package com.example.doer.staking.internal.adapter.outbound.jdbc

import com.example.doer.DoerApplication
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingPolicyConfigStore
import com.example.doer.staking.StakingDescriptor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/**
 * Интеграционный тест append-only хранилища `staking_policy_config` на чистом Postgres
 * (Testcontainers): версии уникальны на счёт, активная версия — по `effective_at`.
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class StakingPolicyConfigStoreIT {
    companion object {
        @Container
        @JvmStatic
        val postgres: PostgreSQLContainer<*> = PostgreSQLContainer("postgres:14.5")
            .withDatabaseName("doer")
            .withUsername("doer")
            .withPassword("doer")

        @DynamicPropertySource
        @JvmStatic
        fun datasource(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { postgres.jdbcUrl }
            registry.add("spring.datasource.username") { postgres.username }
            registry.add("spring.datasource.password") { postgres.password }
        }
    }

    @Autowired
    lateinit var store: StakingPolicyConfigStore

    @Autowired
    lateinit var dataSource: DataSource

    private fun jdbc() = JdbcClient.create(dataSource)

    private fun newAccount(): AccountId {
        val account = AccountId(Ids.newId().toString())
        jdbc().sql("INSERT INTO account (id) VALUES (:id)")
            .param("id", UUID.fromString(account.value))
            .update()
        return account
    }

    private fun config(accountId: AccountId, version: String, fraction: String) = AccountStakingPolicyConfig(
        accountId = accountId,
        descriptor = StakingDescriptor("flat-fraction", version),
        params = mapOf("fraction_of_available" to fraction),
    )

    @Test
    fun `версии политики append-only, уникальны и активны по effective_at`() {
        val account = newAccount()
        val now = Instant.parse("2026-12-25T10:00:00Z")
        store.append(config(account, "v1", "0.015"), createdAt = now, effectiveAt = now)
        store.append(config(account, "v2", "0.02"), createdAt = now.plusSeconds(1), effectiveAt = now.plusSeconds(3600))

        assertEquals("v1", store.activeAt(account, now)?.descriptor?.version)
        assertEquals("v2", store.activeAt(account, now.plusSeconds(3600))?.descriptor?.version)
        assertEquals(listOf("v1", "v2"), store.history(account).map { it.descriptor.version })
        assertThrows(DataIntegrityViolationException::class.java) {
            store.append(config(account, "v1", "0.015"), createdAt = now, effectiveAt = now)
        }
    }

    @Test
    fun `политики разных счетов не смешиваются`() {
        val a = newAccount()
        val b = newAccount()
        val now = Instant.parse("2026-12-25T11:00:00Z")
        store.append(config(a, "v1", "0.01"), now, now)
        store.append(config(b, "v1", "0.10"), now, now)

        assertEquals("0.01", store.activeAt(a, now)?.params?.get("fraction_of_available"))
        assertEquals("0.10", store.activeAt(b, now)?.params?.get("fraction_of_available"))
        assertEquals(1L, jdbc().sql("SELECT COUNT(*) FROM staking_policy_config WHERE account_id = :id")
            .param("id", UUID.fromString(a.value)).query(Long::class.java).single())
    }
}

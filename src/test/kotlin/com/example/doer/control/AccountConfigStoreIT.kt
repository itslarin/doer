package com.example.doer.control

import com.example.doer.DoerApplication
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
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
 * Интеграционный тест `account_config_version` на чистом Postgres (Testcontainers):
 * уникальность версии на счёт/вид, активная версия по `effective_at`, отмена
 * ожидающего ослабления.
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class AccountConfigStoreIT {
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
    lateinit var store: AccountConfigStore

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

    @Test
    fun `версии уникальны, активны по effective_at и отменяются`() {
        val account = newAccount()
        val now = Instant.parse("2026-12-25T10:00:00Z")
        val v1 = AccountConfigVersion(account, ConfigKind.STRATEGY, "v1", "{}", now, now)
        val v2 = AccountConfigVersion(
            account, ConfigKind.STRATEGY, "v2", "{}", now.plusSeconds(1), now.plusSeconds(3600),
        )
        store.append(v1)
        store.append(v2)

        assertEquals("v1", store.activeAt(account, ConfigKind.STRATEGY, now)?.version)
        assertEquals("v2", store.activeAt(account, ConfigKind.STRATEGY, now.plusSeconds(3600))?.version)
        assertEquals(listOf("v2"), store.pending(account, now).map { it.version })
        assertNull(store.activeAt(account, ConfigKind.RISK_CONSTITUTION, now))

        assertEquals(1, store.cancelPending(account, now.plusSeconds(10)))
        assertTrue(store.pending(account, now.plusSeconds(10)).isEmpty())
        assertEquals("v1", store.activeAt(account, ConfigKind.STRATEGY, now.plusSeconds(3700))?.version)
        assertEquals("v1", store.activeAt(account, ConfigKind.STRATEGY, now.plusSeconds(20))?.version)
        assertEquals(
            now.plusSeconds(10),
            store.history(account, ConfigKind.STRATEGY).single { it.version == "v2" }.cancelledAt,
        )
        assertThrows(DataIntegrityViolationException::class.java) { store.append(v1) }
    }
}

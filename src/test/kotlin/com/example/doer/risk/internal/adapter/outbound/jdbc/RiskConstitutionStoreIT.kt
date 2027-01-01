package com.example.doer.risk.internal.adapter.outbound.jdbc

import com.example.doer.DoerApplication
import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.RiskConstitutionStore
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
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
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/**
 * Интеграционный тест append-only хранилища `risk_constitution` на чистом Postgres
 * (Testcontainers): миграция применяется, версии уникальны на счёт, активная версия
 * выбирается по `effective_at`.
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class RiskConstitutionStoreIT {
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
    lateinit var store: RiskConstitutionStore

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

    private fun constitution(accountId: AccountId, version: String, stake: String) = RiskConstitution(
        accountId = accountId,
        version = version,
        maxStakeFractionOfAvailable = BigDecimal(stake),
        maxEventExposureFraction = BigDecimal("0.10"),
        maxDrawdownFraction = BigDecimal("0.20"),
        maxConcurrentOrders = 2,
        allowedVenues = setOf(VenueId("PAPER")),
        allowedMarkets = setOf(Market.X1X2.toMarketKey()),
    )

    @Test
    fun `версии append-only, уникальны на счёт и активны по effective_at`() {
        val account = newAccount()
        val now = Instant.parse("2026-12-25T10:00:00Z")

        store.append(constitution(account, "c-v1", "0.05"), createdAt = now, effectiveAt = now)
        store.append(
            constitution(account, "c-v2", "0.10"),
            createdAt = now.plusSeconds(1),
            effectiveAt = now.plusSeconds(3600),
        )

        assertEquals("c-v1", store.activeAt(account, now)?.version)
        assertEquals("c-v2", store.activeAt(account, now.plusSeconds(3600))?.version)
        assertEquals(listOf("c-v1", "c-v2"), store.history(account).map { it.version })
        assertNull(store.activeAt(account, now.minusSeconds(1)))

        assertThrows(DataIntegrityViolationException::class.java) {
            store.append(constitution(account, "c-v1", "0.05"), createdAt = now, effectiveAt = now)
        }
    }

    @Test
    fun `конституции разных счетов не смешиваются`() {
        val a = newAccount()
        val b = newAccount()
        val now = Instant.parse("2026-12-25T11:00:00Z")
        store.append(constitution(a, "a-v1", "0.05"), now, now)
        store.append(constitution(b, "b-v1", "0.50"), now, now)

        assertEquals("a-v1", store.activeAt(a, now)?.version)
        assertEquals("b-v1", store.activeAt(b, now)?.version)
        assertEquals(listOf("a-v1"), store.history(a).map { it.version })
        assertEquals(1L, jdbc().sql("SELECT COUNT(*) FROM risk_constitution WHERE account_id = :id")
            .param("id", UUID.fromString(a.value)).query(Long::class.java).single())
    }
}
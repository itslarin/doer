package com.example.doer.report.internal.adapter.outbound.jdbc

import com.example.doer.DoerApplication
import com.example.doer.report.StrategyDecision
import com.example.doer.report.TrackRecordOutcome
import com.example.doer.report.TrackRecordRecord
import com.example.doer.report.TrackRecordStore
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.SourceId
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
import java.math.BigDecimal
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * Интеграционный тест `track_record_entry` на чистом Postgres (Testcontainers):
 * миграция report применяется после accounts; записи append-only, выборка строго
 * по счёту и полуоткрытому окну `[from, to)`, ограничения исходов/решений и денег
 * композиции действуют на уровне схемы (ADR-0028).
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class TrackRecordStoreIT {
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
    lateinit var store: TrackRecordStore

    @Autowired
    lateinit var dataSource: DataSource

    private fun jdbc() = JdbcClient.create(dataSource)

    private fun newAccount(): AccountId {
        val account = AccountId(UUID.randomUUID().toString())
        jdbc().sql("INSERT INTO account (id) VALUES (:id)")
            .param("id", UUID.fromString(account.value))
            .update()
        return account
    }

    private fun record(
        id: String,
        accountId: AccountId,
        source: String,
        version: String,
        outcome: TrackRecordOutcome,
        decision: StrategyDecision,
        turnover: String = "0",
        pnl: String = "0",
        at: Instant,
    ) = TrackRecordRecord(
        recordId = id,
        accountId = accountId,
        sourceId = SourceId(source),
        strategyVersion = version,
        recommendationId = "rec-$id",
        recordedAt = at,
        outcome = outcome,
        strategyDecision = decision,
        turnover = Money.of(turnover),
        realizedPnl = Money.of(pnl),
    )

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, BigDecimal(expected).compareTo(actual.units), "ожидалось $expected, получено ${actual.units}")
    }

    @Test
    fun `track record append-only, фильтрует по счёту и окну и держит CHECK схемы`() {
        val a = newAccount()
        val b = newAccount()
        val t0 = Instant.parse("2026-12-01T00:00:00Z")
        val r1 = record(
            UUID.randomUUID().toString(), a, "S1", "v1",
            TrackRecordOutcome.WON, StrategyDecision.COMPOSED, "100", "50", t0.plusSeconds(10),
        )
        val r2 = record(
            UUID.randomUUID().toString(), a, "S1", "v1",
            TrackRecordOutcome.LOST, StrategyDecision.REFUSED, at = t0.plusSeconds(20),
        )
        val r3 = record(
            UUID.randomUUID().toString(), a, "S2", "v2",
            TrackRecordOutcome.NOT_ACTIONABLE, StrategyDecision.NOT_APPLICABLE, at = t0.plusSeconds(30),
        )
        val rb = record(
            UUID.randomUUID().toString(), b, "S1", "v1",
            TrackRecordOutcome.LOST, StrategyDecision.COMPOSED, "500", "-500", t0.plusSeconds(15),
        )
        listOf(r1, r2, r3, rb).forEach { store.append(it) }

        val inWindow = store.records(a, t0, t0.plusSeconds(60))
        assertEquals(listOf(r1.recordId, r2.recordId, r3.recordId), inWindow.map { it.recordId })
        assertEquals(a, inWindow.first().accountId)
        assertEquals(SourceId("S1"), inWindow.first().sourceId)
        assertEquals("v1", inWindow.first().strategyVersion)
        assertEquals(TrackRecordOutcome.WON, inWindow.first().outcome)
        assertEquals(StrategyDecision.COMPOSED, inWindow.first().strategyDecision)
        assertMoney("100", inWindow.first().turnover)
        assertMoney("50", inWindow.first().realizedPnl)
        assertEquals(t0.plusSeconds(10), inWindow.first().recordedAt)

        // полуоткрытое окно: запись ровно на границе to не входит
        assertEquals(listOf(r1.recordId), store.records(a, t0, t0.plusSeconds(20)).map { it.recordId })
        assertEquals(listOf(r1.recordId), store.records(a, t0.plusSeconds(10), t0.plusSeconds(20)).map { it.recordId })
        assertEquals(emptyList<String>(), store.records(a, t0.plusSeconds(60), t0.plusSeconds(100)).map { it.recordId })
        assertEquals(listOf(rb.recordId), store.records(b, t0, t0.plusSeconds(60)).map { it.recordId })
        // счёт B не затронут записями A
        assertMoney("500", store.records(b, t0, t0.plusSeconds(60)).single().turnover)

        // append-only: повтор id отклоняется, история не перезаписывается
        assertThrows(DataIntegrityViolationException::class.java) { store.append(r1) }

        // CHECK: у REFUSED/не COMPOSED ненулевые деньги невыразимы
        assertThrows(DataIntegrityViolationException::class.java) {
            jdbc().sql(
                """
                INSERT INTO track_record_entry
                    (id, account_id, source_id, strategy_version, recommendation_id,
                     recorded_at, outcome, strategy_decision, turnover, realized_pnl)
                VALUES
                    (:id, :accountId, 'S1', 'v1', 'rec-bad', :at, 'LOST', 'REFUSED', 10, 0)
                """.trimIndent(),
            )
                .param("id", UUID.randomUUID())
                .param("accountId", UUID.fromString(a.value))
                .param("at", OffsetDateTime.ofInstant(t0, ZoneOffset.UTC))
                .update()
        }

        // CHECK: неизвестный исход невыразим
        assertThrows(DataIntegrityViolationException::class.java) {
            jdbc().sql(
                """
                INSERT INTO track_record_entry
                    (id, account_id, source_id, strategy_version, recommendation_id,
                     recorded_at, outcome, strategy_decision, turnover, realized_pnl)
                VALUES
                    (:id, :accountId, 'S1', 'v1', 'rec-bad', :at, 'UNKNOWN', 'COMPOSED', 0, 0)
                """.trimIndent(),
            )
                .param("id", UUID.randomUUID())
                .param("accountId", UUID.fromString(a.value))
                .param("at", OffsetDateTime.ofInstant(t0, ZoneOffset.UTC))
                .update()
        }
    }
}

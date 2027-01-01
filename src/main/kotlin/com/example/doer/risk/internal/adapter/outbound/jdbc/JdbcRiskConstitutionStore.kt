package com.example.doer.risk.internal.adapter.outbound.jdbc

import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.RiskConstitutionJson
import com.example.doer.risk.RiskConstitutionStore
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * JDBC-адаптер append-only хранилища `risk_constitution` (REQ-RISK-001, ADR-0027).
 * Операций изменения/удаления версий нет намеренно; payload хранится по
 * `openspec/schemas/risk-constitution.schema.json` (RiskConstitutionJson).
 */
@Component
class JdbcRiskConstitutionStore(dataSource: DataSource) : RiskConstitutionStore {
    private val jdbc: JdbcClient = JdbcClient.create(dataSource)

    override fun append(constitution: RiskConstitution, createdAt: Instant, effectiveAt: Instant) {
        jdbc.sql(
            """
            INSERT INTO risk_constitution
                (id, account_id, version, payload, created_at, effective_at, cancelled_at)
            VALUES
                (:id, :accountId, :version, CAST(:payload AS jsonb), :createdAt, :effectiveAt, NULL)
            """.trimIndent(),
        )
            .param("id", Ids.newId())
            .param("accountId", accountUuid(constitution.accountId))
            .param("version", constitution.version)
            .param("payload", RiskConstitutionJson.encode(constitution))
            .param("createdAt", OffsetDateTime.ofInstant(createdAt, ZoneOffset.UTC))
            .param("effectiveAt", OffsetDateTime.ofInstant(effectiveAt, ZoneOffset.UTC))
            .update()
    }

    override fun activeAt(accountId: AccountId, at: Instant): RiskConstitution? =
        jdbc.sql(
            """
            SELECT payload
            FROM risk_constitution
            WHERE account_id = :accountId AND cancelled_at IS NULL AND effective_at <= :at
            ORDER BY created_at DESC, id DESC
            LIMIT 1
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
            .query(String::class.java)
            .optional()
            .orElse(null)
            ?.let { RiskConstitutionJson.decode(it) }

    override fun history(accountId: AccountId): List<RiskConstitution> =
        jdbc.sql(
            """
            SELECT payload
            FROM risk_constitution
            WHERE account_id = :accountId
            ORDER BY created_at, id
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .query(String::class.java)
            .list()
            .map { RiskConstitutionJson.decode(checkNotNull(it)) }

    override fun cancelPending(accountId: AccountId, at: Instant): Int =
        jdbc.sql(
            """
            UPDATE risk_constitution
            SET cancelled_at = :at
            WHERE account_id = :accountId AND cancelled_at IS NULL AND effective_at > :at
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
            .update()

    private fun accountUuid(accountId: AccountId): UUID = try {
        UUID.fromString(accountId.value)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("AccountId должен быть UUID (PK account — uuidv7): ${accountId.value}")
    }
}

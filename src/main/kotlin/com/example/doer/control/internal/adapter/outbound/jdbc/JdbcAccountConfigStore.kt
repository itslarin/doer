package com.example.doer.control.internal.adapter.outbound.jdbc

import com.example.doer.control.AccountConfigStore
import com.example.doer.control.AccountConfigVersion
import com.example.doer.control.ConfigKind
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * JDBC-адаптер append-only версий конфигурации счёта `account_config_version`
 * (REQ-CONTROL-001/002, ADR-0027). Версия уникальна по `(account_id, kind, version)`;
 * отмена ожидающего ослабления — пометка `cancelled_at`, строка остаётся в истории.
 */
@Component
class JdbcAccountConfigStore(dataSource: DataSource) : AccountConfigStore {
    private val jdbc: JdbcClient = JdbcClient.create(dataSource)

    override fun append(version: AccountConfigVersion) {
        jdbc.sql(
            """
            INSERT INTO account_config_version
                (id, account_id, kind, version, payload, created_at, effective_at, cancelled_at)
            VALUES
                (:id, :accountId, :kind, :version, CAST(:payload AS jsonb),
                 :createdAt, :effectiveAt, :cancelledAt)
            """.trimIndent(),
        )
            .param("id", Ids.newId())
            .param("accountId", accountUuid(version.accountId))
            .param("kind", version.kind.name)
            .param("version", version.version)
            .param("payload", version.payload)
            .param("createdAt", OffsetDateTime.ofInstant(version.createdAt, ZoneOffset.UTC))
            .param("effectiveAt", OffsetDateTime.ofInstant(version.effectiveAt, ZoneOffset.UTC))
            .param("cancelledAt", version.cancelledAt?.let { OffsetDateTime.ofInstant(it, ZoneOffset.UTC) })
            .update()
    }

    override fun activeAt(accountId: AccountId, kind: ConfigKind, at: Instant): AccountConfigVersion? =
        jdbc.sql(
            """
            SELECT account_id, kind, version, payload, created_at, effective_at, cancelled_at
            FROM account_config_version
            WHERE account_id = :accountId AND kind = :kind
              AND cancelled_at IS NULL AND effective_at <= :at
            ORDER BY created_at DESC, id DESC
            LIMIT 1
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .param("kind", kind.name)
            .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
            .query { rs, _ -> read(rs) }
            .optional()
            .orElse(null)

    override fun history(accountId: AccountId, kind: ConfigKind): List<AccountConfigVersion> =
        jdbc.sql(
            """
            SELECT account_id, kind, version, payload, created_at, effective_at, cancelled_at
            FROM account_config_version
            WHERE account_id = :accountId AND kind = :kind
            ORDER BY created_at, id
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .param("kind", kind.name)
            .query { rs, _ -> read(rs) }
            .list()

    override fun pending(accountId: AccountId, at: Instant): List<AccountConfigVersion> =
        jdbc.sql(
            """
            SELECT account_id, kind, version, payload, created_at, effective_at, cancelled_at
            FROM account_config_version
            WHERE account_id = :accountId AND cancelled_at IS NULL AND effective_at > :at
            ORDER BY effective_at, created_at, id
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
            .query { rs, _ -> read(rs) }
            .list()

    override fun cancelPending(accountId: AccountId, at: Instant): Int =
        jdbc.sql(
            """
            UPDATE account_config_version
            SET cancelled_at = :at
            WHERE account_id = :accountId AND cancelled_at IS NULL AND effective_at > :at
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
            .update()

    private fun read(rs: ResultSet): AccountConfigVersion = AccountConfigVersion(
        accountId = AccountId(rs.getObject("account_id", UUID::class.java).toString()),
        kind = ConfigKind.valueOf(rs.getString("kind")),
        version = rs.getString("version"),
        payload = rs.getString("payload"),
        createdAt = rs.getObject("created_at", OffsetDateTime::class.java).toInstant(),
        effectiveAt = rs.getObject("effective_at", OffsetDateTime::class.java).toInstant(),
        cancelledAt = rs.getObject("cancelled_at", OffsetDateTime::class.java)?.toInstant(),
    )

    private fun accountUuid(accountId: AccountId): UUID = try {
        UUID.fromString(accountId.value)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("AccountId должен быть UUID (PK account — uuidv7): ${accountId.value}")
    }
}

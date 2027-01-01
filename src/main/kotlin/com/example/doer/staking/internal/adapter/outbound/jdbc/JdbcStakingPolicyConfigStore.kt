package com.example.doer.staking.internal.adapter.outbound.jdbc

import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingPolicyConfigJson
import com.example.doer.staking.StakingPolicyConfigStore
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * JDBC-адаптер append-only хранилища `staking_policy_config` (REQ-STAKING-002,
 * ADR-0027). Версия политики уникальна в пределах `(account_id, name, version)`;
 * методов изменения/удаления версий нет намеренно.
 */
@Component
class JdbcStakingPolicyConfigStore(dataSource: DataSource) : StakingPolicyConfigStore {
    private val jdbc: JdbcClient = JdbcClient.create(dataSource)

    override fun append(config: AccountStakingPolicyConfig, createdAt: Instant, effectiveAt: Instant) {
        jdbc.sql(
            """
            INSERT INTO staking_policy_config
                (id, account_id, policy_name, policy_version, payload, created_at, effective_at, cancelled_at)
            VALUES
                (:id, :accountId, :name, :version, CAST(:payload AS jsonb), :createdAt, :effectiveAt, NULL)
            """.trimIndent(),
        )
            .param("id", Ids.newId())
            .param("accountId", accountUuid(config.accountId))
            .param("name", config.descriptor.name)
            .param("version", config.descriptor.version)
            .param("payload", StakingPolicyConfigJson.encode(config))
            .param("createdAt", OffsetDateTime.ofInstant(createdAt, ZoneOffset.UTC))
            .param("effectiveAt", OffsetDateTime.ofInstant(effectiveAt, ZoneOffset.UTC))
            .update()
    }

    override fun activeAt(accountId: AccountId, at: Instant): AccountStakingPolicyConfig? =
        jdbc.sql(
            """
            SELECT payload
            FROM staking_policy_config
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
            ?.let { StakingPolicyConfigJson.decode(it) }

    override fun history(accountId: AccountId): List<AccountStakingPolicyConfig> =
        jdbc.sql(
            """
            SELECT payload
            FROM staking_policy_config
            WHERE account_id = :accountId
            ORDER BY created_at, id
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .query(String::class.java)
            .list()
            .map { StakingPolicyConfigJson.decode(checkNotNull(it)) }

    override fun cancelPending(accountId: AccountId, at: Instant): Int =
        jdbc.sql(
            """
            UPDATE staking_policy_config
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

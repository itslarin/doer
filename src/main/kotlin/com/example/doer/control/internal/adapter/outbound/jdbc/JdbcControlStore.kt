package com.example.doer.control.internal.adapter.outbound.jdbc

import com.example.doer.control.AccountMembership
import com.example.doer.control.AccountOpening
import com.example.doer.control.AccountStatusRecord
import com.example.doer.control.AccountStop
import com.example.doer.control.AccountStopReason
import com.example.doer.control.ControlStore
import com.example.doer.control.Role
import com.example.doer.control.User
import com.example.doer.shared.AccountId
import com.example.doer.shared.AccountStatus
import com.example.doer.shared.Money
import com.example.doer.shared.OpeningId
import com.example.doer.shared.UserId
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * JDBC-адаптер CAP-CONTROL поверх схемы `control_user`, `account_membership`,
 * `account_opening`, `account_stop`.
 *
 * Журнал открытий append-only: методов изменения/удаления нет намеренно.
 * Количественных барьеров открытия нет (ADR-0026). Роли и журнал в ledger-события
 * не пишутся (ADR-0022, ADR-0026).
 */
@Component
class JdbcControlStore(dataSource: DataSource) : ControlStore {
    private val jdbc: JdbcClient = JdbcClient.create(dataSource)

    override fun createUser(userId: UserId): User {
        val id = userUuid(userId)
        jdbc.sql("INSERT INTO control_user (id) VALUES (:id)").param("id", id).update()
        return User(userId)
    }

    override fun findUser(userId: UserId): User? {
        val id = userUuid(userId)
        val found = jdbc.sql("SELECT id FROM control_user WHERE id = :id")
            .param("id", id)
            .query { rs, _ -> User(UserId(rs.getObject(1, UUID::class.java).toString())) }
            .optional()
        return found.orElse(null)
    }

    override fun memberships(accountId: AccountId): List<AccountMembership> {
        val accountUuid = accountUuid(accountId)
        return jdbc.sql(
            """
            SELECT account_id, user_id, role
            FROM account_membership
            WHERE account_id = :accountId
            ORDER BY CASE role WHEN 'OWNER' THEN 0 WHEN 'WORK' THEN 1 ELSE 2 END, user_id
            """.trimIndent(),
        )
            .param("accountId", accountUuid)
            .query { rs, _ -> readMembership(rs) }
            .list()
    }

    override fun membership(accountId: AccountId, userId: UserId): AccountMembership? {
        val accountUuid = accountUuid(accountId)
        val userUuid = userUuid(userId)
        return jdbc.sql(
            """
            SELECT account_id, user_id, role
            FROM account_membership
            WHERE account_id = :accountId AND user_id = :userId
            """.trimIndent(),
        )
            .param("accountId", accountUuid)
            .param("userId", userUuid)
            .query { rs, _ -> readMembership(rs) }
            .optional()
            .orElse(null)
    }

    override fun insertMembership(membership: AccountMembership) {
        jdbc.sql(
            """
            INSERT INTO account_membership (account_id, user_id, role)
            VALUES (:accountId, :userId, :role)
            """.trimIndent(),
        )
            .param("accountId", accountUuid(membership.accountId))
            .param("userId", userUuid(membership.userId))
            .param("role", membership.role.name)
            .update()
    }

    override fun deleteMembership(accountId: AccountId, userId: UserId) {
        jdbc.sql(
            "DELETE FROM account_membership WHERE account_id = :accountId AND user_id = :userId",
        )
            .param("accountId", accountUuid(accountId))
            .param("userId", userUuid(userId))
            .update()
    }

    override fun openings(): List<AccountOpening> =
        jdbc.sql(
            """
            SELECT id, account_id, actor_id, owner_id, opened_at, genesis_amount,
                   related_stopped_account_id
            FROM account_opening
            ORDER BY opened_at, id
            """.trimIndent(),
        )
            .query { rs, _ -> readOpening(rs) }
            .list()

    override fun opening(accountId: AccountId): AccountOpening? =
        jdbc.sql(
            """
            SELECT id, account_id, actor_id, owner_id, opened_at, genesis_amount,
                   related_stopped_account_id
            FROM account_opening
            WHERE account_id = :accountId
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .query { rs, _ -> readOpening(rs) }
            .optional()
            .orElse(null)

    override fun appendOpening(opening: AccountOpening) {
        jdbc.sql(
            """
            INSERT INTO account_opening
                (id, account_id, actor_id, owner_id, opened_at, genesis_amount,
                 related_stopped_account_id)
            VALUES
                (:id, :accountId, :actorId, :ownerId, :openedAt, :genesisAmount,
                 :relatedStoppedAccountId)
            """.trimIndent(),
        )
            .param("id", UUID.fromString(opening.openingId.value))
            .param("accountId", accountUuid(opening.accountId))
            .param("actorId", userUuid(opening.actorId))
            .param("ownerId", userUuid(opening.ownerId))
            .param("openedAt", OffsetDateTime.ofInstant(opening.openedAt, ZoneOffset.UTC))
            .param("genesisAmount", opening.genesisAmount.units)
            .param("relatedStoppedAccountId", opening.relatedStoppedAccountId?.let { accountUuid(it) })
            .update()
    }

    override fun recordAccountStop(stop: AccountStop) {
        jdbc.sql(
            """
            INSERT INTO account_stop (account_id, owner_id, initiator_id, stopped_at, reason)
            VALUES (:accountId, :ownerId, :initiatorId, :stoppedAt, :reason)
            """.trimIndent(),
        )
            .param("accountId", accountUuid(stop.accountId))
            .param("ownerId", userUuid(stop.ownerId))
            .param("initiatorId", stop.initiatorId?.let { userUuid(it) })
            .param("stoppedAt", OffsetDateTime.ofInstant(stop.stoppedAt, ZoneOffset.UTC))
            .param("reason", stop.reason.name)
            .update()
    }

    override fun accountStopsFor(userIds: Set<UserId>): List<AccountStop> {
        if (userIds.isEmpty()) return emptyList()
        val ids = userIds.map { userUuid(it) }.distinct()
        val placeholders = ids.indices.joinToString(",") { ":u$it" }
        val sql = """
            SELECT account_id, owner_id, initiator_id, stopped_at, reason
            FROM account_stop
            WHERE owner_id IN ($placeholders) OR initiator_id IN ($placeholders)
            ORDER BY stopped_at, account_id
        """.trimIndent()
        var spec = jdbc.sql(sql)
        ids.forEachIndexed { index, uuid -> spec = spec.param("u$index", uuid) }
        return spec.query { rs, _ -> readStop(rs) }.list()
    }

    override fun statusRecord(accountId: AccountId): AccountStatusRecord? =
        jdbc.sql(
            """
            SELECT account_id, status, changed_at, reason, pending_start_at
            FROM account_status
            WHERE account_id = :accountId
            """.trimIndent(),
        )
            .param("accountId", accountUuid(accountId))
            .query { rs, _ ->
                AccountStatusRecord(
                    accountId = AccountId(rs.getObject("account_id", UUID::class.java).toString()),
                    status = AccountStatus.valueOf(rs.getString("status")),
                    changedAt = rs.getObject("changed_at", OffsetDateTime::class.java).toInstant(),
                    reason = rs.getString("reason")?.let { AccountStopReason.valueOf(it) },
                    pendingStartAt = rs.getObject("pending_start_at", OffsetDateTime::class.java)?.toInstant(),
                )
            }
            .optional()
            .orElse(null)

    override fun statusAt(accountId: AccountId, at: Instant): AccountStatus {
        val record = statusRecord(accountId) ?: return AccountStatus.ACTIVE
        if (record.pendingStartAt != null && !record.pendingStartAt.isAfter(at)) {
            return AccountStatus.ACTIVE
        }
        if (at.isBefore(record.changedAt)) return AccountStatus.ACTIVE
        return record.status
    }

    override fun saveStatus(record: AccountStatusRecord) {
        jdbc.sql(
            """
            INSERT INTO account_status (account_id, status, changed_at, reason, pending_start_at)
            VALUES (:accountId, :status, :changedAt, :reason, :pendingStartAt)
            ON CONFLICT (account_id) DO UPDATE SET
                status = EXCLUDED.status,
                changed_at = EXCLUDED.changed_at,
                reason = EXCLUDED.reason,
                pending_start_at = EXCLUDED.pending_start_at
            """.trimIndent(),
        )
            .param("accountId", accountUuid(record.accountId))
            .param("status", record.status.name)
            .param("changedAt", OffsetDateTime.ofInstant(record.changedAt, ZoneOffset.UTC))
            .param("reason", record.reason?.name)
            .param("pendingStartAt", record.pendingStartAt?.let { OffsetDateTime.ofInstant(it, ZoneOffset.UTC) })
            .update()
    }

    override fun insertAccount(accountId: AccountId) {
        jdbc.sql("INSERT INTO account (id) VALUES (:id)")
            .param("id", accountUuid(accountId))
            .update()
    }

    override fun insertAnchor(accountId: AccountId) {
        jdbc.sql("INSERT INTO ledger_envelope_anchor (account_id) VALUES (:id)")
            .param("id", accountUuid(accountId))
            .update()
    }

    private fun readMembership(rs: ResultSet): AccountMembership = AccountMembership(
        accountId = AccountId(rs.getObject("account_id", UUID::class.java).toString()),
        userId = UserId(rs.getObject("user_id", UUID::class.java).toString()),
        role = Role.valueOf(rs.getString("role")),
    )

    private fun readOpening(rs: ResultSet): AccountOpening = AccountOpening(
        openingId = OpeningId(rs.getObject("id", UUID::class.java).toString()),
        accountId = AccountId(rs.getObject("account_id", UUID::class.java).toString()),
        actorId = UserId(rs.getObject("actor_id", UUID::class.java).toString()),
        ownerId = UserId(rs.getObject("owner_id", UUID::class.java).toString()),
        openedAt = rs.getObject("opened_at", OffsetDateTime::class.java).toInstant(),
        genesisAmount = Money(rs.getBigDecimal("genesis_amount")),
        relatedStoppedAccountId = rs.getObject("related_stopped_account_id", UUID::class.java)
            ?.toString()
            ?.let { AccountId(it) },
    )

    private fun readStop(rs: ResultSet): AccountStop = AccountStop(
        accountId = AccountId(rs.getObject("account_id", UUID::class.java).toString()),
        ownerId = UserId(rs.getObject("owner_id", UUID::class.java).toString()),
        initiatorId = rs.getObject("initiator_id", UUID::class.java)?.toString()?.let { UserId(it) },
        stoppedAt = rs.getObject("stopped_at", OffsetDateTime::class.java).toInstant(),
        reason = AccountStopReason.valueOf(rs.getString("reason")),
    )

    private fun accountUuid(accountId: AccountId): UUID = parseUuid("AccountId", accountId.value)
    private fun userUuid(userId: UserId): UUID = parseUuid("UserId", userId.value)

    private fun parseUuid(kind: String, value: String): UUID = try {
        UUID.fromString(value)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("$kind должен быть UUID (PK — uuidv7): $value")
    }
}

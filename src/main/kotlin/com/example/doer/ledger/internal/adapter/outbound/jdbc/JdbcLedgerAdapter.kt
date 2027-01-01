package com.example.doer.ledger.internal.adapter.outbound.jdbc

import com.example.doer.ledger.LedgerPort
import com.example.doer.ledger.LedgerTransaction
import com.example.doer.ledger.OpenOrder
import com.example.doer.ledger.PortfolioSnapshot
import com.example.doer.ledger.internal.domain.LedgerFold
import com.example.doer.shared.AccountId
import com.example.doer.shared.Exposure
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Ids
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * JDBC-адаптер append-only ledger поверх схемы `ledger_event`.
 *
 * Путь записи (ADR-0016, ADR-0017, REQ-LEDGER-004):
 * `BEGIN → SELECT … FROM ledger_envelope_anchor WHERE account_id = ? FOR UPDATE →
 * INSERT INTO ledger_event … → COMMIT`. Строка-якорь существует только у
 * провижиненного счёта; лок свой у каждого счёта, общего лока между счетами нет.
 *
 * Проекции не хранятся: каждый вызов сворачивает поток событий счёта по
 * `commit_seq` (NFR-03, REQ-LEDGER-003).
 *
 * [inAccountTransaction] расширяет тот же путь до транзакции check-and-reserve
 * (ADR-0025, Q-0022): лок якоря → свёртка → блок приложения (решение risk-контроля) →
 * append резерва в той же транзакции.
 */
@Component
class JdbcLedgerAdapter(
    dataSource: DataSource,
    transactionManager: PlatformTransactionManager,
) : LedgerPort {

    private val jdbc: JdbcClient = JdbcClient.create(dataSource)
    private val tx = TransactionTemplate(transactionManager)

    override fun append(event: LedgerEvent) {
        val accountUuid = accountUuid(event.accountId)
        tx.executeWithoutResult {
            lockAnchor(accountUuid, event.accountId)
            insertEvent(event)
        }
    }

    override fun <T> inAccountTransaction(
        accountId: AccountId,
        block: (LedgerTransaction) -> T,
    ): T {
        val accountUuid = accountUuid(accountId)
        @Suppress("UNCHECKED_CAST")
        return tx.execute {
            lockAnchor(accountUuid, accountId)
            val state = LedgerFold.fold(readEvents(accountId).toList())
            val view = object : LedgerTransaction {
                override fun bankroll(): Money = state.bankroll()
                override fun available(venueId: VenueId): Money = state.available(venueId)
                override fun reserved(venueId: VenueId): Money = state.reserved(venueId)
                override fun exposure(fixtureId: FixtureId): Exposure = state.exposure(fixtureId)
                override fun portfolio(): PortfolioSnapshot = state.portfolio()
                override fun openOrders(): List<OpenOrder> = state.openOrders()

                override fun append(event: LedgerEvent) {
                    require(event.accountId == accountId) {
                        "событие счёта ${event.accountId.value} нельзя записать в транзакцию счёта ${accountId.value}"
                    }
                    insertEvent(event)
                }
            }
            block(view)
        } as T
    }

    override fun events(accountId: AccountId): Sequence<LedgerEvent> =
        readEvents(accountId).asSequence()

    private fun readEvents(accountId: AccountId): List<LedgerEvent> {
        val accountUuid = accountUuid(accountId)
        return jdbc.sql(
            """
            SELECT event_type, occurred_at, account_id, venue_id, order_id, bundle_id, payload
            FROM ledger_event
            WHERE account_id = :accountId
            ORDER BY commit_seq
            """.trimIndent(),
        )
            .param("accountId", accountUuid)
            .query { rs, _ ->
                LedgerEventCodec.decode(
                    eventType = rs.getString("event_type"),
                    occurredAt = rs.getObject("occurred_at", OffsetDateTime::class.java).toInstant(),
                    accountId = AccountId(rs.getObject("account_id", UUID::class.java).toString()),
                    venueId = rs.getString("venue_id"),
                    orderId = rs.getString("order_id"),
                    bundleId = rs.getString("bundle_id"),
                    payload = rs.getString("payload"),
                )
            }
            .list()
    }

    private fun lockAnchor(accountUuid: UUID, accountId: AccountId) {
        val locked = jdbc.sql(
            "SELECT account_id FROM ledger_envelope_anchor WHERE account_id = :accountId FOR UPDATE",
        )
            .param("accountId", accountUuid)
            .query { rs, _ -> rs.getObject(1, UUID::class.java) }
            .optional()
        check(locked.isPresent) {
            "счёт не провижинен: нет якоря ledger_envelope_anchor для ${accountId.value}"
        }
    }

    private fun insertEvent(event: LedgerEvent) {
        val accountUuid = accountUuid(event.accountId)
        val row = LedgerEventCodec.encode(event)
        jdbc.sql(
            """
            INSERT INTO ledger_event
                (id, event_type, account_id, occurred_at, venue_id, order_id, bundle_id, payload)
            VALUES
                (:id, :eventType, :accountId, :occurredAt, :venueId, :orderId, :bundleId,
                 CAST(:payload AS jsonb))
            """.trimIndent(),
        )
            .param("id", Ids.newId())
            .param("eventType", row.eventType)
            .param("accountId", accountUuid)
            .param("occurredAt", OffsetDateTime.ofInstant(event.occurredAt, ZoneOffset.UTC))
            .param("venueId", row.venueId)
            .param("orderId", row.orderId)
            .param("bundleId", row.bundleId)
            .param("payload", row.payload)
            .update()
    }

    override fun bankroll(accountId: AccountId): Money =
        state(accountId).bankroll()

    override fun available(accountId: AccountId, venueId: VenueId): Money =
        state(accountId).available(venueId)

    override fun reserved(accountId: AccountId, venueId: VenueId): Money =
        state(accountId).reserved(venueId)

    override fun exposure(accountId: AccountId, fixtureId: FixtureId): Exposure =
        state(accountId).exposure(fixtureId)

    override fun portfolio(accountId: AccountId): PortfolioSnapshot =
        state(accountId).portfolio()

    private fun state(accountId: AccountId) = LedgerFold.fold(readEvents(accountId))

    private fun accountUuid(accountId: AccountId): UUID = try {
        UUID.fromString(accountId.value)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException(
            "AccountId должен быть UUID (PK account — uuidv7): ${accountId.value}",
        )
    }
}

package com.example.doer.report.internal.adapter.outbound.jdbc

import com.example.doer.report.StrategyDecision
import com.example.doer.report.TrackRecordOutcome
import com.example.doer.report.TrackRecordRecord
import com.example.doer.report.TrackRecordStore
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.SourceId
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * JDBC-адаптер append-only track record `Source`/`Strategy` поверх таблицы
 * `track_record_entry` (`REQ-REPORT-002`, `ADR-0028`). Только append и выборка
 * по счёту/окну; методов изменения и удаления нет намеренно.
 */
@Component
class JdbcTrackRecordStore(dataSource: DataSource) : TrackRecordStore {
    private val jdbc: JdbcClient = JdbcClient.create(dataSource)

    override fun append(record: TrackRecordRecord) {
        jdbc.sql(
            """
            INSERT INTO track_record_entry
                (id, account_id, source_id, strategy_version, recommendation_id,
                 bundle_id, order_id, recorded_at, outcome, strategy_decision,
                 turnover, realized_pnl)
            VALUES
                (:id, :accountId, :sourceId, :strategyVersion, :recommendationId,
                 :bundleId, :orderId, :recordedAt, :outcome, :strategyDecision,
                 :turnover, :realizedPnl)
            """.trimIndent(),
        )
            .param("id", uuid("recordId", record.recordId))
            .param("accountId", uuid("AccountId", record.accountId.value))
            .param("sourceId", record.sourceId.value)
            .param("strategyVersion", record.strategyVersion)
            .param("recommendationId", record.recommendationId)
            .param("bundleId", record.bundleId?.value)
            .param("orderId", record.orderId?.let { uuid("OrderId", it.value) })
            .param("recordedAt", OffsetDateTime.ofInstant(record.recordedAt, ZoneOffset.UTC))
            .param("outcome", record.outcome.name)
            .param("strategyDecision", record.strategyDecision.name)
            .param("turnover", record.turnover.units)
            .param("realizedPnl", record.realizedPnl.units)
            .update()
    }

    override fun records(accountId: AccountId, from: Instant, to: Instant): List<TrackRecordRecord> =
        jdbc.sql(
            """
            SELECT id, account_id, source_id, strategy_version, recommendation_id,
                   bundle_id, order_id, recorded_at, outcome, strategy_decision,
                   turnover, realized_pnl
            FROM track_record_entry
            WHERE account_id = :accountId
              AND recorded_at >= :from
              AND recorded_at < :to
            ORDER BY recorded_at, id
            """.trimIndent(),
        )
            .param("accountId", uuid("AccountId", accountId.value))
            .param("from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
            .param("to", OffsetDateTime.ofInstant(to, ZoneOffset.UTC))
            .query { rs, _ ->
                TrackRecordRecord(
                    recordId = rs.getObject("id", UUID::class.java).toString(),
                    accountId = AccountId(rs.getObject("account_id", UUID::class.java).toString()),
                    sourceId = SourceId(rs.getString("source_id")),
                    strategyVersion = rs.getString("strategy_version"),
                    recommendationId = rs.getString("recommendation_id"),
                    bundleId = rs.getString("bundle_id")?.let { BundleId(it) },
                    orderId = rs.getObject("order_id", UUID::class.java)?.toString()?.let { OrderId(it) },
                    recordedAt = rs.getObject("recorded_at", OffsetDateTime::class.java).toInstant(),
                    outcome = TrackRecordOutcome.valueOf(rs.getString("outcome")),
                    strategyDecision = StrategyDecision.valueOf(rs.getString("strategy_decision")),
                    turnover = Money(rs.getBigDecimal("turnover")),
                    realizedPnl = Money(rs.getBigDecimal("realized_pnl")),
                )
            }
            .list()

    private fun uuid(kind: String, value: String): UUID = try {
        UUID.fromString(value)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("$kind должен быть UUID: $value")
    }
}

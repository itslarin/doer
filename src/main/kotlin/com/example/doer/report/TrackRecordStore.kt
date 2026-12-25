package com.example.doer.report

import com.example.doer.shared.AccountId
import java.time.Instant

/**
 * Append-only хранилище track record `Source`/`Strategy` в разрезе счёта
 * (REQ-REPORT-002, ADR-0028). Методов изменения и удаления нет намеренно:
 * смена версии конфигурации не переписывает прошлую историю.
 */
interface TrackRecordStore {
    fun append(record: TrackRecordRecord)

    /** Записи счёта с `from <= recordedAt < to`, в порядке `recordedAt, recordId`. */
    fun records(accountId: AccountId, from: Instant, to: Instant): List<TrackRecordRecord>
}

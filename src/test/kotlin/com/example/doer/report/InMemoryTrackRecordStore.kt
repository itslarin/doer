package com.example.doer.report

import com.example.doer.shared.AccountId
import java.time.Instant

/** In-memory append-only track record для unit-тестов (та же семантика, что JDBC). */
class InMemoryTrackRecordStore : TrackRecordStore {
    private val entries = mutableListOf<TrackRecordRecord>()

    override fun append(record: TrackRecordRecord) {
        check(entries.none { it.recordId == record.recordId }) {
            "запись track record уже существует: ${record.recordId}"
        }
        entries += record
    }

    override fun records(accountId: AccountId, from: Instant, to: Instant): List<TrackRecordRecord> =
        entries
            .filter {
                it.accountId == accountId &&
                    !it.recordedAt.isBefore(from) &&
                    it.recordedAt.isBefore(to)
            }
            .sortedWith(compareBy({ it.recordedAt }, { it.recordId }))
}

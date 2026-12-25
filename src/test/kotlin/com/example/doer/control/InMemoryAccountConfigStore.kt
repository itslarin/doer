package com.example.doer.control

import com.example.doer.shared.AccountId
import java.time.Instant

/** In-memory append-only хранилище версий конфигурации для unit-тестов. */
class InMemoryAccountConfigStore : AccountConfigStore {
    private data class Entry(var value: AccountConfigVersion, val sequence: Long)

    private val entries = mutableListOf<Entry>()
    private var sequence = 0L

    override fun append(version: AccountConfigVersion) {
        check(entries.none {
            it.value.accountId == version.accountId &&
                it.value.kind == version.kind &&
                it.value.version == version.version
        }) { "версия ${version.kind}/${version.version} счёта ${version.accountId.value} уже существует" }
        entries += Entry(version, sequence++)
    }

    override fun activeAt(accountId: AccountId, kind: ConfigKind, at: Instant): AccountConfigVersion? =
        entries.filter {
            it.value.accountId == accountId &&
                it.value.kind == kind &&
                it.value.cancelledAt == null &&
                !it.value.effectiveAt.isAfter(at)
        }.maxWithOrNull(compareBy<Entry>({ it.value.createdAt }, { it.sequence }))?.value

    override fun history(accountId: AccountId, kind: ConfigKind): List<AccountConfigVersion> =
        entries.filter { it.value.accountId == accountId && it.value.kind == kind }
            .sortedWith(compareBy<Entry>({ it.value.createdAt }, { it.sequence }))
            .map { it.value }

    override fun pending(accountId: AccountId, at: Instant): List<AccountConfigVersion> =
        entries.filter {
            it.value.accountId == accountId &&
                it.value.cancelledAt == null &&
                it.value.effectiveAt.isAfter(at)
        }
            .sortedWith(
                compareBy<Entry>(
                    { it.value.effectiveAt },
                    { it.value.createdAt },
                    { it.sequence },
                ),
            )
            .map { it.value }

    override fun cancelPending(accountId: AccountId, at: Instant): Int {
        var cancelled = 0
        for (entry in entries) {
            if (entry.value.accountId == accountId &&
                entry.value.cancelledAt == null &&
                entry.value.effectiveAt.isAfter(at)
            ) {
                entry.value = entry.value.copy(cancelledAt = at)
                cancelled++
            }
        }
        return cancelled
    }
}

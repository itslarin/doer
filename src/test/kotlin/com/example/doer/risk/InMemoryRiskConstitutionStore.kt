package com.example.doer.risk

import com.example.doer.shared.AccountId
import java.time.Instant

/** In-memory append-only хранилище версий конституции для unit-тестов (та же семантика, что JDBC). */
class InMemoryRiskConstitutionStore : RiskConstitutionStore {
    private data class Record(
        val constitution: RiskConstitution,
        val createdAt: Instant,
        val effectiveAt: Instant,
        val sequence: Long,
    )

    private val records = mutableListOf<Record>()
    private var sequence = 0L

    override fun append(constitution: RiskConstitution, createdAt: Instant, effectiveAt: Instant) {
        check(records.none {
            it.constitution.accountId == constitution.accountId && it.constitution.version == constitution.version
        }) { "версия ${constitution.version} счёта ${constitution.accountId.value} уже существует" }
        records += Record(constitution, createdAt, effectiveAt, sequence++)
    }

    override fun activeAt(accountId: AccountId, at: Instant): RiskConstitution? =
        records.filter {
            it.constitution.accountId == accountId && !it.effectiveAt.isAfter(at)
        }.maxWithOrNull(compareBy<Record>({ it.createdAt }, { it.sequence }))?.constitution

    override fun history(accountId: AccountId): List<RiskConstitution> =
        records.filter { it.constitution.accountId == accountId }
            .sortedWith(compareBy<Record>({ it.createdAt }, { it.sequence }))
            .map { it.constitution }
}

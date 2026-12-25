package com.example.doer.staking

import com.example.doer.shared.AccountId
import java.time.Instant

/** Фиксированный резолвер политики для тестов одного счёта. */
class FixedStakingPolicyRegistry(
    private val accountId: AccountId,
    private val policy: StakingPort?,
) : StakingPolicyRegistry {
    override fun resolve(accountId: AccountId): StakingPolicyResolution =
        if (accountId == this.accountId && policy != null) {
            StakingPolicyResolution.Configured(
                StakingPolicyBinding(accountId, policy.descriptor, policy),
            )
        } else {
            StakingPolicyResolution.NotConfigured
        }
}

fun fixedStakingRegistry(accountId: AccountId, policy: StakingPort): StakingPolicyRegistry =
    FixedStakingPolicyRegistry(accountId, policy)

/** In-memory append-only хранилище политик для unit-тестов (та же семантика, что JDBC). */
class InMemoryStakingPolicyConfigStore : StakingPolicyConfigStore {
    private data class Record(
        val config: AccountStakingPolicyConfig,
        val createdAt: Instant,
        val effectiveAt: Instant,
        val sequence: Long,
        val cancelledAt: Instant? = null,
    )

    private val records = mutableListOf<Record>()
    private var sequence = 0L

    override fun append(config: AccountStakingPolicyConfig, createdAt: Instant, effectiveAt: Instant) {
        check(records.none {
            it.config.accountId == config.accountId &&
                it.config.descriptor.name == config.descriptor.name &&
                it.config.descriptor.version == config.descriptor.version
        }) { "политика ${config.descriptor.name}/${config.descriptor.version} счёта ${config.accountId.value} уже существует" }
        records += Record(config, createdAt, effectiveAt, sequence++)
    }

    override fun activeAt(accountId: AccountId, at: Instant): AccountStakingPolicyConfig? =
        records.filter {
            it.config.accountId == accountId &&
                it.cancelledAt == null &&
                !it.effectiveAt.isAfter(at)
        }.maxWithOrNull(compareBy<Record>({ it.createdAt }, { it.sequence }))?.config

    override fun history(accountId: AccountId): List<AccountStakingPolicyConfig> =
        records.filter { it.config.accountId == accountId }
            .sortedWith(compareBy<Record>({ it.createdAt }, { it.sequence }))
            .map { it.config }

    override fun cancelPending(accountId: AccountId, at: Instant): Int {
        var count = 0
        for (index in records.indices) {
            val record = records[index]
            if (record.config.accountId == accountId &&
                record.cancelledAt == null &&
                record.effectiveAt.isAfter(at)
            ) {
                records[index] = record.copy(cancelledAt = at)
                count++
            }
        }
        return count
    }
}

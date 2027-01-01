package com.example.doer.staking.internal.application

import com.example.doer.shared.AccountId
import com.example.doer.shared.ClockPort
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingPolicyBinding
import com.example.doer.staking.StakingPolicyConfigStore
import com.example.doer.staking.StakingPolicyFactory
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import com.example.doer.staking.StakingPort
import com.example.doer.staking.internal.domain.FixedFlatStakingPolicy
import com.example.doer.staking.internal.domain.FlatStakingPolicy
import com.example.doer.staking.internal.domain.LowerFixedFlatStakingPolicy
import com.example.doer.staking.internal.domain.UpperFixedFlatStakingPolicy

/**
 * Штатная фабрика MVP: `flat-fraction` (доля текущего `available`),
 * `fixed-flat-fraction` (доля первоначального размера счёта),
 * `lower-fixed-flat-fraction`/`upper-fixed-flat-fraction` (min/max текущего
 * available и первоначального размера) с явным `fraction_of_available` и
 * версией дескриптора из конфигурации. Неизвестная политика — ошибка
 * (тихих дефолтов нет).
 */
class DefaultStakingPolicyFactory : StakingPolicyFactory {
    override fun create(config: AccountStakingPolicyConfig): StakingPort = when (config.descriptor.name) {
        AccountStakingPolicyConfig.FLAT_FRACTION_POLICY ->
            FlatStakingPolicy(
                fractionOfAvailable = config.flatFraction(),
                version = config.descriptor.version,
            )
        AccountStakingPolicyConfig.FIXED_FLAT_FRACTION_POLICY ->
            FixedFlatStakingPolicy(
                fractionOfAvailable = config.fixedFlatFraction(),
                version = config.descriptor.version,
            )
        AccountStakingPolicyConfig.LOWER_FIXED_FLAT_FRACTION_POLICY ->
            LowerFixedFlatStakingPolicy(
                fractionOfAvailable = config.lowerFixedFlatFraction(),
                version = config.descriptor.version,
            )
        AccountStakingPolicyConfig.UPPER_FIXED_FLAT_FRACTION_POLICY ->
            UpperFixedFlatStakingPolicy(
                fractionOfAvailable = config.upperFixedFlatFraction(),
                version = config.descriptor.version,
            )
        else -> throw IllegalArgumentException("неизвестная StakingPolicy: ${config.descriptor.name}")
    }
}

/**
 * Резолвер поверх append-only хранилища: активная версия политики на `clock.now()`
 * данного счёта; отсутствие версии — `NotConfigured` (`POLICY_NOT_CONFIGURED`).
 */
class StoreBackedStakingPolicyRegistry(
    private val store: StakingPolicyConfigStore,
    private val factory: StakingPolicyFactory,
    private val clock: ClockPort,
) : StakingPolicyRegistry {
    override fun resolve(accountId: AccountId): StakingPolicyResolution {
        val config = store.activeAt(accountId, clock.now()) ?: return StakingPolicyResolution.NotConfigured
        return StakingPolicyResolution.Configured(
            StakingPolicyBinding(
                accountId = accountId,
                descriptor = config.descriptor,
                policy = factory.create(config),
            ),
        )
    }
}

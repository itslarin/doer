package com.example.doer.staking

import com.example.doer.shared.AccountId
import com.example.doer.shared.ClockPort
import java.math.BigDecimal

/**
 * Контракт `AccountStakingPolicyConfig` (REQ-STAKING-002, ADR-0027,
 * `openspec/schemas/staking-policy-config.schema.json`): дескриптор политики и её явные
 * параметры. Значения параметров — decimal-строки; для fraction-политик
 * (`flat-fraction`, `fixed-flat-fraction`, `lower-fixed-flat-fraction`,
 * `upper-fixed-flat-fraction`) обязателен ровно один параметр
 * `fraction_of_available` ∈ (0,1] (`REQ-STAKING-003`/`004`).
 */
data class AccountStakingPolicyConfig(
    val accountId: AccountId,
    val descriptor: StakingDescriptor,
    val params: Map<String, String>,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(descriptor.name.isNotBlank()) { "descriptor.name не может быть пустым" }
        require(descriptor.version.isNotBlank()) { "descriptor.version не может быть пустой" }
        require(params.isNotEmpty()) { "params политики не могут быть пустыми" }
        require(params.keys.all { it.isNotBlank() }) { "ключи params должны быть непустыми" }
        require(params.values.all { DECIMAL.matches(it) }) {
            "значения params должны быть decimal-строками: $params"
        }
        if (descriptor.name in FRACTION_POLICIES) {
            require(params.keys == setOf(FRACTION_KEY)) {
                "${descriptor.name} требует ровно параметр $FRACTION_KEY: $params"
            }
            val fraction = BigDecimal(params.getValue(FRACTION_KEY))
            require(fraction > BigDecimal.ZERO && fraction <= BigDecimal.ONE) {
                "fraction_of_available должен быть в (0,1]: $fraction"
            }
        }
    }

    fun flatFraction(): BigDecimal {
        require(descriptor.name == FLAT_FRACTION_POLICY) {
            "политика ${descriptor.name} не $FLAT_FRACTION_POLICY"
        }
        return BigDecimal(params.getValue(FRACTION_KEY))
    }

    fun fixedFlatFraction(): BigDecimal {
        require(descriptor.name == FIXED_FLAT_FRACTION_POLICY) {
            "политика ${descriptor.name} не $FIXED_FLAT_FRACTION_POLICY"
        }
        return BigDecimal(params.getValue(FRACTION_KEY))
    }

    fun lowerFixedFlatFraction(): BigDecimal {
        require(descriptor.name == LOWER_FIXED_FLAT_FRACTION_POLICY) {
            "политика ${descriptor.name} не $LOWER_FIXED_FLAT_FRACTION_POLICY"
        }
        return BigDecimal(params.getValue(FRACTION_KEY))
    }

    fun upperFixedFlatFraction(): BigDecimal {
        require(descriptor.name == UPPER_FIXED_FLAT_FRACTION_POLICY) {
            "политика ${descriptor.name} не $UPPER_FIXED_FLAT_FRACTION_POLICY"
        }
        return BigDecimal(params.getValue(FRACTION_KEY))
    }

    companion object {
        const val FLAT_FRACTION_POLICY = "flat-fraction"
        const val FIXED_FLAT_FRACTION_POLICY = "fixed-flat-fraction"
        const val LOWER_FIXED_FLAT_FRACTION_POLICY = "lower-fixed-flat-fraction"
        const val UPPER_FIXED_FLAT_FRACTION_POLICY = "upper-fixed-flat-fraction"
        const val FRACTION_KEY = "fraction_of_available"
        private val DECIMAL = Regex("^-?[0-9]+(\\.[0-9]+)?$")
        private val FRACTION_POLICIES = setOf(
            FLAT_FRACTION_POLICY,
            FIXED_FLAT_FRACTION_POLICY,
            LOWER_FIXED_FLAT_FRACTION_POLICY,
            UPPER_FIXED_FLAT_FRACTION_POLICY,
        )
    }
}

/** Привязка активной политики к счёту: дескриптор для сертификата и экземпляр плагина. */
data class StakingPolicyBinding(
    val accountId: AccountId,
    val descriptor: StakingDescriptor,
    val policy: StakingPort,
)

/** Результат разрешения политики по счёту (REQ-STAKING-001/002, ADR-0027). */
sealed interface StakingPolicyResolution {
    data class Configured(val binding: StakingPolicyBinding) : StakingPolicyResolution

    data object NotConfigured : StakingPolicyResolution {
        val code: StakingReject = StakingReject.POLICY_NOT_CONFIGURED
    }
}

/** Порт разрешения активной `StakingPolicy` конкретного счёта из cold-конфигурации. */
interface StakingPolicyRegistry {
    fun resolve(accountId: AccountId): StakingPolicyResolution
}

/** Фабрика плагинов по дескриптору и явным параметрам. */
interface StakingPolicyFactory {
    fun create(config: AccountStakingPolicyConfig): StakingPort
}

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

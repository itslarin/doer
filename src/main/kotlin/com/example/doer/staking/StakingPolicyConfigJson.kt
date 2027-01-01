package com.example.doer.staking

import com.example.doer.staking.internal.adapter.outbound.json.StakingPolicyConfigJsonCodec

/**
 * Публичный API-кодек контракта `AccountStakingPolicyConfig`
 * (`openspec/schemas/staking-policy-config.schema.json`, `ADR-0027`).
 * Реализация — в `staking.internal.adapter.outbound.json`.
 */
object StakingPolicyConfigJson {
    fun encode(config: AccountStakingPolicyConfig): String = StakingPolicyConfigJsonCodec.encode(config)

    fun decode(json: String): AccountStakingPolicyConfig = StakingPolicyConfigJsonCodec.decode(json)
}

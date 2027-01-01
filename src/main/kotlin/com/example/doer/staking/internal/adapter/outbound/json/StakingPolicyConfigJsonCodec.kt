package com.example.doer.staking.internal.adapter.outbound.json

import com.example.doer.shared.AccountId
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingDescriptor
import tools.jackson.databind.json.JsonMapper

/**
 * JSON-кодек контракта `AccountStakingPolicyConfig`
 * (`openspec/schemas/staking-policy-config.schema.json`, ADR-0027). Строгий набор полей,
 * decimal-строки, дубликаты/лишние поля отклоняются.
 */
object StakingPolicyConfigJsonCodec {
    private val mapper = JsonMapper()

    fun encode(config: AccountStakingPolicyConfig): String = mapper.writeValueAsString(
        mapOf(
            "account_id" to config.accountId.value,
            "descriptor" to mapOf(
                "name" to config.descriptor.name,
                "version" to config.descriptor.version,
            ),
            "params" to config.params.toSortedMap(),
        ),
    )

    fun decode(json: String): AccountStakingPolicyConfig {
        val root = parseObject(
            parseRaw(json),
            "AccountStakingPolicyConfig",
            setOf("account_id", "descriptor", "params"),
        )
        val descriptor = parseObject(root["descriptor"], "descriptor", setOf("name", "version"))
        val paramsNode = root["params"]
        require(paramsNode is Map<*, *> && paramsNode.isNotEmpty()) {
            "поле params должно быть непустым объектом decimal-строк"
        }
        require(paramsNode.keys.all { it is String && it.isNotBlank() }) {
            "ключи params должны быть непустыми строками"
        }
        val params = paramsNode.entries.associate { (key, value) ->
            parseString(key, "params.key") to parseString(value, "params.$key")
        }
        return AccountStakingPolicyConfig(
            accountId = AccountId(parseString(root["account_id"], "account_id")),
            descriptor = StakingDescriptor(
                name = parseString(descriptor["name"], "descriptor.name"),
                version = parseString(descriptor["version"], "descriptor.version"),
            ),
            params = params,
        )
    }

    private fun parseObject(value: Any?, field: String, requiredKeys: Set<String>): Map<*, *> {
        require(value is Map<*, *>) { "поле $field должно быть объектом" }
        require(value.keys == requiredKeys) {
            "поле $field должно содержать ровно $requiredKeys, получено ${value.keys}"
        }
        return value
    }

    private fun parseString(value: Any?, field: String): String {
        require(value is String && value.isNotBlank()) { "поле $field должно быть непустой строкой" }
        return value
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseRaw(json: String): Map<String, Any?> = try {
        mapper.readValue(json, Map::class.java) as Map<String, Any?>
    } catch (error: RuntimeException) {
        throw IllegalArgumentException("невалидный JSON AccountStakingPolicyConfig: ${error.message}", error)
    }
}

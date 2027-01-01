package com.example.doer.risk.internal.adapter.outbound.json

import com.example.doer.risk.RiskConstitution
import com.example.doer.shared.AccountId
import com.example.doer.shared.MarketKey
import com.example.doer.shared.VenueId
import tools.jackson.databind.json.JsonMapper
import java.math.BigDecimal

/**
 * JSON-кодек контракта `RiskConstitution` (openspec/schemas/risk-constitution.schema.json,
 * ADR-0027). Дробные значения — строки BigDecimal; все поля обязательны,
 * лишние поля отклоняются.
 */
object RiskConstitutionJsonCodec {
    private val mapper = JsonMapper()

    fun encode(constitution: RiskConstitution): String = mapper.writeValueAsString(
        mapOf(
            "account_id" to constitution.accountId.value,
            "version" to constitution.version,
            "limits" to mapOf(
                "max_stake_fraction_of_available" to constitution.maxStakeFractionOfAvailable.toPlainString(),
                "max_event_exposure_fraction" to constitution.maxEventExposureFraction.toPlainString(),
                "max_drawdown_fraction" to constitution.maxDrawdownFraction.toPlainString(),
                "max_concurrent_orders" to constitution.maxConcurrentOrders,
                "allowed_venues" to constitution.allowedVenues.map { it.value }.sorted(),
                "allowed_markets" to constitution.allowedMarkets.map { it.value }.sorted(),
            ),
        ),
    )

    fun decode(json: String): RiskConstitution {
        val root = parseObject(parseRaw(json), "RiskConstitution", setOf("account_id", "version", "limits"))
        val limits = parseObject(
            root["limits"],
            "limits",
            setOf(
                "max_stake_fraction_of_available",
                "max_event_exposure_fraction",
                "max_drawdown_fraction",
                "max_concurrent_orders",
                "allowed_venues",
                "allowed_markets",
            ),
        )
        val venues = parseStringList(limits["allowed_venues"], "allowed_venues")
        val markets = parseStringList(limits["allowed_markets"], "allowed_markets").map {
            runCatching { MarketKey(it) }.getOrElse {
                throw IllegalArgumentException("невалидный MarketKey в allowed_markets: $it")
            }
        }
        return RiskConstitution(
            accountId = AccountId(parseString(root["account_id"], "account_id")),
            version = parseString(root["version"], "version"),
            maxStakeFractionOfAvailable = parseDecimal(limits["max_stake_fraction_of_available"], "max_stake_fraction_of_available"),
            maxEventExposureFraction = parseDecimal(limits["max_event_exposure_fraction"], "max_event_exposure_fraction"),
            maxDrawdownFraction = parseDecimal(limits["max_drawdown_fraction"], "max_drawdown_fraction"),
            maxConcurrentOrders = parseInt(limits["max_concurrent_orders"], "max_concurrent_orders"),
            allowedVenues = venues.map { VenueId(it) }.toSet(),
            allowedMarkets = markets.toSet(),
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

    private fun parseDecimal(value: Any?, field: String): BigDecimal {
        val text = parseString(value, field)
        return runCatching { BigDecimal(text) }.getOrElse {
            throw IllegalArgumentException("поле $field должно быть десятичной строкой: $text")
        }
    }

    private fun parseInt(value: Any?, field: String): Int {
        require(value is Number && value.toDouble() == value.toLong().toDouble()) {
            "поле $field должно быть целым числом"
        }
        return value.toInt()
    }

    private fun parseStringList(value: Any?, field: String): List<String> {
        require(value is List<*> && value.isNotEmpty()) { "поле $field должно быть непустым массивом строк" }
        val items = value.map { parseString(it, field) }
        require(items.size == items.toSet().size) { "поле $field не должно содержать дубликатов" }
        return items
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseRaw(json: String): Map<String, Any?> = try {
        mapper.readValue(json, Map::class.java) as Map<String, Any?>
    } catch (error: RuntimeException) {
        throw IllegalArgumentException("невалидный JSON RiskConstitution: ${error.message}", error)
    }
}

package com.example.doer.strategy.soccer.internal.adapter.outbound.json

import com.example.doer.strategy.soccer.TotalsPoissonStrategyConfig
import com.example.doer.strategy.soccer.TotalsPoissonStrategyParams

import com.example.doer.strategy.internal.jsonInt

import com.example.doer.strategy.internal.jsonStr
import com.example.doer.strategy.internal.jsonObj
import com.example.doer.strategy.internal.jsonDecimal

import com.example.doer.strategy.internal.StrategyJson
import com.example.doer.strategy.internal.requireExactJsonKeys

import com.example.doer.strategy.StrategyDescriptor

import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId

/**
 * Детерминированный JSON-кодек конфигурации totals-стратегии
 * `strategy-config-v1` по схеме `openspec/schemas/totals-poisson-config.schema.json`
 * (`REQ-STRATEGY-012`, `ADR-0030`).
 *
 * Схема не содержит `produces_evidence`: флаг берётся из реализации (`true`);
 * лишние/недостающие поля отклоняются.
 */
object TotalsPoissonStrategyConfigJson {
    private val ROOT_KEYS = setOf("schema_version", "account_id", "descriptor", "params")
    private val DESCRIPTOR_KEYS = setOf("name", "version")
    private val PARAM_KEYS = setOf(
        "window_matches",
        "smoothing_matches",
        "home_factor",
        "min_edge",
        "quote_bookmaker",
    )

    fun encode(config: TotalsPoissonStrategyConfig): String = StrategyJson.render(config.toJson())

    fun decode(json: String): TotalsPoissonStrategyConfig {
        val root = StrategyJson.parseObject(json)
        requireExactJsonKeys(root, ROOT_KEYS, "корень конфигурации")
        require(root.jsonStr("schema_version") == TotalsPoissonStrategyConfig.SCHEMA_VERSION) {
            "schema_version должен быть ${TotalsPoissonStrategyConfig.SCHEMA_VERSION}"
        }
        val descriptorMap = root.jsonObj("descriptor")
        requireExactJsonKeys(descriptorMap, DESCRIPTOR_KEYS, "descriptor")
        val descriptor = StrategyDescriptor(
            name = descriptorMap.jsonStr("name"),
            version = descriptorMap.jsonStr("version"),
            producesEvidence = true,
        )
        val paramsMap = root.jsonObj("params")
        requireExactJsonKeys(paramsMap, PARAM_KEYS, "params")
        val params = TotalsPoissonStrategyParams(
            windowMatches = paramsMap.jsonInt("window_matches"),
            smoothingMatches = paramsMap.jsonDecimal("smoothing_matches"),
            homeFactor = paramsMap.jsonDecimal("home_factor"),
            minEdge = paramsMap.jsonDecimal("min_edge"),
            quoteBookmaker = BookmakerId(paramsMap.jsonStr("quote_bookmaker")),
        )
        return TotalsPoissonStrategyConfig(
            schemaVersion = root.jsonStr("schema_version"),
            accountId = AccountId(root.jsonStr("account_id")),
            descriptor = descriptor,
            params = params,
        )
    }

    private fun TotalsPoissonStrategyConfig.toJson(): StrategyJson.Value.Obj = StrategyJson.obj(
        "schema_version" to StrategyJson.str(schemaVersion),
        "account_id" to StrategyJson.str(accountId.value),
        "descriptor" to StrategyJson.obj(
            "name" to StrategyJson.str(descriptor.name),
            "version" to StrategyJson.str(descriptor.version),
        ),
        "params" to StrategyJson.obj(
            "window_matches" to StrategyJson.num(params.windowMatches.toLong()),
            "smoothing_matches" to StrategyJson.decimal(params.smoothingMatches),
            "home_factor" to StrategyJson.decimal(params.homeFactor),
            "min_edge" to StrategyJson.decimal(params.minEdge),
            "quote_bookmaker" to StrategyJson.str(params.quoteBookmaker.value),
        ),
    )
}

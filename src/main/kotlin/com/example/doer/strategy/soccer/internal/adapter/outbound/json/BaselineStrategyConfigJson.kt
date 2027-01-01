package com.example.doer.strategy.soccer.internal.adapter.outbound.json

import com.example.doer.strategy.soccer.BaselineStrategyConfig
import com.example.doer.strategy.soccer.BaselineStrategyParams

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
 * Детерминированный JSON-кодек конфигурации baseline-стратегии
 * `strategy-config-v1` по контракту `openspec/schemas/strategy-config.schema.json`
 * (`REQ-STRATEGY-004`, `ADR-0030`).
 *
 * Схема не содержит `produces_evidence`: при декодировании флаг всегда берётся
 * из реализации (`true`); лишние/недостающие поля отклоняются.
 */
object BaselineStrategyConfigJson {
    private val ROOT_KEYS = setOf("schema_version", "account_id", "descriptor", "params")
    private val DESCRIPTOR_KEYS = setOf("name", "version")
    private val PARAM_KEYS = setOf(
        "elo_initial_rating",
        "elo_k_factor",
        "elo_home_advantage",
        "form_window",
        "form_weight",
        "rest_days_cap",
        "rest_weight",
        "draw_probability",
        "min_edge",
        "quote_bookmaker",
    )

    fun encode(config: BaselineStrategyConfig): String = StrategyJson.render(config.toJson())

    fun decode(json: String): BaselineStrategyConfig {
        val root = StrategyJson.parseObject(json)
        requireExactJsonKeys(root, ROOT_KEYS, "корень конфигурации")
        require(root.jsonStr("schema_version") == BaselineStrategyConfig.SCHEMA_VERSION) {
            "schema_version должен быть ${BaselineStrategyConfig.SCHEMA_VERSION}"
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
        val params = BaselineStrategyParams(
            eloInitialRating = paramsMap.jsonDecimal("elo_initial_rating"),
            eloKFactor = paramsMap.jsonDecimal("elo_k_factor"),
            eloHomeAdvantage = paramsMap.jsonDecimal("elo_home_advantage"),
            formWindow = paramsMap.jsonInt("form_window"),
            formWeight = paramsMap.jsonDecimal("form_weight"),
            restDaysCap = paramsMap.jsonInt("rest_days_cap"),
            restWeight = paramsMap.jsonDecimal("rest_weight"),
            drawProbability = paramsMap.jsonDecimal("draw_probability"),
            minEdge = paramsMap.jsonDecimal("min_edge"),
            quoteBookmaker = BookmakerId(paramsMap.jsonStr("quote_bookmaker")),
        )
        return BaselineStrategyConfig(
            schemaVersion = root.jsonStr("schema_version"),
            accountId = AccountId(root.jsonStr("account_id")),
            descriptor = descriptor,
            params = params,
        )
    }

    private fun BaselineStrategyConfig.toJson(): StrategyJson.Value.Obj = StrategyJson.obj(
        "schema_version" to StrategyJson.str(schemaVersion),
        "account_id" to StrategyJson.str(accountId.value),
        "descriptor" to StrategyJson.obj(
            "name" to StrategyJson.str(descriptor.name),
            "version" to StrategyJson.str(descriptor.version),
        ),
        "params" to StrategyJson.obj(
            "elo_initial_rating" to StrategyJson.decimal(params.eloInitialRating),
            "elo_k_factor" to StrategyJson.decimal(params.eloKFactor),
            "elo_home_advantage" to StrategyJson.decimal(params.eloHomeAdvantage),
            "form_window" to StrategyJson.num(params.formWindow.toLong()),
            "form_weight" to StrategyJson.decimal(params.formWeight),
            "rest_days_cap" to StrategyJson.num(params.restDaysCap.toLong()),
            "rest_weight" to StrategyJson.decimal(params.restWeight),
            "draw_probability" to StrategyJson.decimal(params.drawProbability),
            "min_edge" to StrategyJson.decimal(params.minEdge),
            "quote_bookmaker" to StrategyJson.str(params.quoteBookmaker.value),
        ),
    )
}

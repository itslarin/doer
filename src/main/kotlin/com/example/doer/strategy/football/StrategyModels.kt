package com.example.doer.strategy.football

import com.example.doer.strategy.StrategyDescriptor

import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.TeamId
import java.math.BigDecimal
import java.time.Instant

/** PIT-фичи одной команды на момент `asOf` (`ADR-0030`). */
data class TeamFeatures(
    val elo: BigDecimal,
    val form: BigDecimal?,
    val restDays: Int?,
) {
    init {
        require(form == null || (form >= BigDecimal.ZERO && form <= BigDecimal.ONE)) {
            "form должен быть в [0,1]"
        }
        require(restDays == null || restDays >= 0) { "restDays не может быть отрицательным" }
    }
}

/** Снимок PIT-фич события на `asOf`; только из завершённых матчей архива. */
data class FixtureFeatures(
    val fixtureId: FixtureId,
    val asOf: Instant,
    val homeTeamId: TeamId,
    val awayTeamId: TeamId,
    val home: TeamFeatures,
    val away: TeamFeatures,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(homeTeamId.value.isNotBlank() && awayTeamId.value.isNotBlank()) {
            "TeamId не может быть пустым"
        }
    }
}

/** Порт PIT-фич для стратегии: `null` — истории/идентичности нет (fail closed). */
fun interface FeatureSource {
    fun features(fixtureId: FixtureId, asOf: Instant): FixtureFeatures?
}

/** Конфигурация версии стратегии в общем конверте `strategy-config-v1`. */
sealed interface StrategyConfig {
    val schemaVersion: String
    val accountId: AccountId
    val descriptor: StrategyDescriptor
    val quoteBookmaker: BookmakerId
}

/**
 * Параметры baseline-стратегии (`baseline-elo-form`, `Q-0043`): все обязательны,
 * числовых значений по умолчанию нет.
 */
data class BaselineStrategyParams(
    val eloInitialRating: BigDecimal,
    val eloKFactor: BigDecimal,
    val eloHomeAdvantage: BigDecimal,
    val formWindow: Int,
    val formWeight: BigDecimal,
    val restDaysCap: Int,
    val restWeight: BigDecimal,
    val drawProbability: BigDecimal,
    val minEdge: BigDecimal,
    val quoteBookmaker: BookmakerId,
) {
    init {
        require(eloInitialRating > BigDecimal.ZERO) { "eloInitialRating должен быть > 0" }
        require(eloKFactor > BigDecimal.ZERO) { "eloKFactor должен быть > 0" }
        require(eloHomeAdvantage >= BigDecimal.ZERO) { "eloHomeAdvantage не может быть отрицательным" }
        require(formWindow >= 1) { "formWindow должен быть ≥ 1" }
        require(formWeight >= BigDecimal.ZERO) { "formWeight не может быть отрицательным" }
        require(restDaysCap >= 1) { "restDaysCap должен быть ≥ 1" }
        require(restWeight >= BigDecimal.ZERO) { "restWeight не может быть отрицательным" }
        require(drawProbability > BigDecimal.ZERO && drawProbability < BigDecimal.ONE) {
            "drawProbability должен быть в (0,1)"
        }
        require(minEdge >= BigDecimal.ZERO) { "minEdge не может быть отрицательным" }
        require(quoteBookmaker.value.isNotBlank()) { "quoteBookmaker не может быть пустым" }
    }
}

/**
 * Конфигурация версии baseline-стратегии (`strategy-config-v1`, `ADR-0030`).
 * `producesEvidence` — свойство реализации (для baseline `true`), не настройка
 * конфигурации; схема не содержит такого поля.
 */
data class BaselineStrategyConfig(
    override val schemaVersion: String = SCHEMA_VERSION,
    override val accountId: AccountId,
    override val descriptor: StrategyDescriptor,
    val params: BaselineStrategyParams,
) : StrategyConfig {
    override val quoteBookmaker: BookmakerId get() = params.quoteBookmaker

    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(descriptor.name == BASELINE_NAME) {
            "baseline-конфигурация должна иметь name=$BASELINE_NAME"
        }
        require(descriptor.version.isNotBlank()) { "descriptor.version не может быть пустой" }
        require(descriptor.producesEvidence) {
            "producesEvidence baseline задаётся реализацией (true), не конфигурацией"
        }
    }

    companion object {
        const val SCHEMA_VERSION = "strategy-config-v1"
        const val BASELINE_NAME = "baseline-elo-form"
    }
}

package com.example.doer.strategy.football

import com.example.doer.strategy.StrategyDescriptor

import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.TeamId
import java.math.BigDecimal
import java.time.Instant

/** PIT-фичи голов одной команды за окно последних `windowMatches` матчей. */
data class TeamTotalsFeatures(
    val matches: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
) {
    init {
        require(matches >= 0) { "matches не может быть отрицательным" }
        require(goalsFor >= 0) { "goalsFor не может быть отрицательным" }
        require(goalsAgainst >= 0) { "goalsAgainst не может быть отрицательным" }
    }
}

/** Снимок PIT-фич тоталов на `asOf`; только из завершённых матчей архива. */
data class TotalsFeatures(
    val fixtureId: FixtureId,
    val asOf: Instant,
    val homeTeamId: TeamId,
    val awayTeamId: TeamId,
    val home: TeamTotalsFeatures,
    val away: TeamTotalsFeatures,
    val leagueAverageGoals: BigDecimal,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(homeTeamId.value.isNotBlank() && awayTeamId.value.isNotBlank()) {
            "TeamId не может быть пустым"
        }
        require(leagueAverageGoals > BigDecimal.ZERO) {
            "leagueAverageGoals должен быть > 0"
        }
    }
}

/** Порт PIT-фич тоталов: `null` — истории/идентичности/лиги нет (fail closed). */
fun interface TotalsFeatureSource {
    fun features(fixtureId: FixtureId, asOf: Instant): TotalsFeatures?
}

/**
 * Параметры totals-стратегии (`totals-poisson-ou25`, `Q-0048`): все обязательны,
 * числовых значений по умолчанию нет.
 */
data class TotalsPoissonStrategyParams(
    val windowMatches: Int,
    val smoothingMatches: BigDecimal,
    val homeFactor: BigDecimal,
    val minEdge: BigDecimal,
    val quoteBookmaker: BookmakerId,
) {
    init {
        require(windowMatches >= 1) { "windowMatches должен быть ≥ 1" }
        require(smoothingMatches > BigDecimal.ZERO) { "smoothingMatches должен быть > 0" }
        require(homeFactor > BigDecimal.ZERO) { "homeFactor должен быть > 0" }
        require(minEdge >= BigDecimal.ZERO) { "minEdge не может быть отрицательным" }
        require(quoteBookmaker.value.isNotBlank()) { "quoteBookmaker не может быть пустым" }
    }
}

/**
 * Конфигурация версии totals-стратегии (`strategy-config-v1`, `ADR-0030`).
 * `producesEvidence` — свойство реализации (`true`), не настройка конфигурации.
 */
data class TotalsPoissonStrategyConfig(
    override val schemaVersion: String = SCHEMA_VERSION,
    override val accountId: AccountId,
    override val descriptor: StrategyDescriptor,
    val params: TotalsPoissonStrategyParams,
) : StrategyConfig {
    override val quoteBookmaker: BookmakerId get() = params.quoteBookmaker

    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(descriptor.name == TOTALS_NAME) {
            "totals-конфигурация должна иметь name=$TOTALS_NAME"
        }
        require(descriptor.version.isNotBlank()) { "descriptor.version не может быть пустой" }
        require(descriptor.producesEvidence) {
            "producesEvidence totals задаётся реализацией (true), не конфигурацией"
        }
    }

    companion object {
        const val SCHEMA_VERSION = "strategy-config-v1"
        const val TOTALS_NAME = "totals-poisson-ou25"
    }
}

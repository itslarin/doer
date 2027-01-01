package com.example.doer.catalog

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.shared.VenueId
import com.example.doer.shared.soccer.selections
import java.math.BigDecimal
import java.time.LocalDate

/** Каноническая команда каталога (ADR-0029). */
data class Team(
    val teamId: TeamId,
    val canonicalName: String,
) {
    init {
        require(teamId.value.isNotBlank()) { "teamId не может быть пустым" }
        require(canonicalName.isNotBlank()) { "canonicalName не может быть пустым" }
    }
}

/**
 * Каноническое событие: `FixtureId` остаётся общим id события для FEED/исполнения/
 * валидации; событие уникально по
 * `(sport, leagueCode, date, homeTeamId, awayTeamId)` (`ADR-0029`, `ADR-0054`).
 */
data class CatalogEvent(
    val fixtureId: FixtureId,
    val sport: String,
    val leagueCode: String?,
    val date: LocalDate,
    val homeTeamId: TeamId,
    val awayTeamId: TeamId,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(sport.isNotBlank()) { "sport не может быть пустым" }
        require(leagueCode == null || leagueCode.isNotBlank()) {
            "leagueCode не может быть пустым"
        }
        require(homeTeamId.value.isNotBlank() && awayTeamId.value.isNotBlank()) {
            "TeamId не может быть пустым"
        }
        require(homeTeamId != awayTeamId) { "домашняя и гостевая команды должны различаться" }
    }
}

enum class AliasKind { TEAM, LEAGUE }

/** Алиас команды (`TEAM` -> TeamId) или лиги (`LEAGUE` -> leagueCode). */
data class CatalogAlias(
    val kind: AliasKind,
    val rawLabel: String,
    val targetId: String,
) {
    init {
        require(rawLabel.isNotBlank()) { "rawLabel не может быть пустым" }
        require(targetId.isNotBlank()) { "targetId не может быть пустым" }
    }
}

/**
 * Отображение venue-specific типа рынка на канонический `Market` и полную биекцию
 * кодов исходов площадки на `market.selections` (ADR-0029).
 */
data class VenueMarketMapping(
    val venueId: VenueId,
    val venueMarketType: String,
    val market: Market,
    val selectionMap: Map<String, Selection>,
) {
    init {
        require(venueId.value.isNotBlank()) { "venueId не может быть пустым" }
        require(venueMarketType.isNotBlank()) { "venueMarketType не может быть пустым" }
        require(selectionMap.isNotEmpty()) { "selectionMap не может быть пустым" }
        require(selectionMap.keys.all { it.isNotBlank() }) {
            "коды исходов площадки не могут быть пустыми"
        }
        require(
            selectionMap.size == market.selections.size &&
                selectionMap.values.toSet() == market.selections,
        ) {
            "selectionMap должен быть биекцией на ${market.selections}"
        }
    }
}

data class EventQuery(
    val sport: String,
    val leagueCode: String?,
    val date: LocalDate,
    val home: String,
    val away: String,
) {
    init {
        require(sport.isNotBlank()) { "sport не может быть пустым" }
        require(leagueCode == null || leagueCode.isNotBlank()) {
            "leagueCode не может быть пустым"
        }
    }
}

enum class MatchMethod { EXACT, ALIAS, FUZZY, PROBABILISTIC }

data class EventCandidate(
    val fixtureId: FixtureId,
    val method: MatchMethod,
    val score: BigDecimal?,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        when (method) {
            MatchMethod.EXACT, MatchMethod.ALIAS -> require(score == null) {
                "score допустим только для fuzzy/probabilistic"
            }
            MatchMethod.FUZZY, MatchMethod.PROBABILISTIC -> require(
                score != null && score >= BigDecimal.ZERO && score <= BigDecimal.ONE,
            ) { "score для $method должен быть в [0,1]" }
        }
    }
}

sealed interface EventResolution {
    data class Resolved(
        val fixtureId: FixtureId,
        val method: MatchMethod,
    ) : EventResolution

    data class Ambiguous(
        val candidates: List<EventCandidate>,
    ) : EventResolution {
        init {
            require(candidates.isNotEmpty()) { "Ambiguous требует кандидатов" }
            require(candidates.map { it.fixtureId }.distinct().size == candidates.size) {
                "кандидаты не должны повторяться"
            }
        }
    }

    data object NotFound : EventResolution
}

sealed interface MarketTypeResolution {
    data class Resolved(
        val market: Market,
        val selectionMap: Map<String, Selection>,
        val method: MatchMethod = MatchMethod.EXACT,
    ) : MarketTypeResolution {
        init {
            require(method == MatchMethod.EXACT) { "рынок разрешается только точным отображением" }
            require(
                selectionMap.size == market.selections.size &&
                    selectionMap.values.toSet() == market.selections,
            ) { "selectionMap должен быть биекцией на ${market.selections}" }
        }
    }

    data object NotFound : MarketTypeResolution
}

/**
 * Пороги fuzzy/probabilistic и запас неоднозначности — параметры без дефолта
 * (`Q-0042`); `null` отключает шаг (fail closed).
 */
data class MatchingConfig(
    val fuzzyThreshold: BigDecimal? = null,
    val probabilisticThreshold: BigDecimal? = null,
    val ambiguityMargin: BigDecimal? = null,
) {
    init {
        require(fuzzyThreshold == null || fuzzyThreshold in BigDecimal.ZERO..BigDecimal.ONE) {
            "fuzzyThreshold вне [0,1]"
        }
        require(
            probabilisticThreshold == null ||
                probabilisticThreshold in BigDecimal.ZERO..BigDecimal.ONE,
        ) { "probabilisticThreshold вне [0,1]" }
        require(ambiguityMargin == null || ambiguityMargin >= BigDecimal.ZERO) {
            "ambiguityMargin не может быть отрицательным"
        }
    }
}

/** Скорер кандидатов fuzzy/probabilistic шага; оценка в [0,1]. */
fun interface EventSimilarityScorer {
    fun score(query: EventQuery, candidate: CatalogEvent): BigDecimal
}

enum class CatalogReject {
    TEAM_CONFLICT,
    EVENT_CONFLICT,
    ALIAS_CONFLICT,
    MARKET_TYPE_CONFLICT,
    INVALID_MARKET_MAPPING,
    UNKNOWN_TEAM,
}

sealed interface CatalogResult<out T> {
    data class Ok<T>(val value: T) : CatalogResult<T>
    data class Rejected(
        val code: CatalogReject,
        val detail: String? = null,
    ) : CatalogResult<Nothing> {
        init {
            require(detail == null || detail.isNotBlank()) { "detail не может быть пустым" }
        }
    }
}

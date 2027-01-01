package com.example.doer.catalog.internal.application

import com.example.doer.catalog.EventSimilarityScorer
import com.example.doer.catalog.CatalogEvent
import com.example.doer.catalog.MatchMethod
import com.example.doer.catalog.CatalogNormalizer
import com.example.doer.catalog.MatchingConfig
import com.example.doer.catalog.MarketTypeResolution
import com.example.doer.catalog.CatalogApi
import com.example.doer.catalog.AliasKind
import com.example.doer.catalog.EventQuery
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.EventResolution
import com.example.doer.catalog.EventCandidate
import com.example.doer.shared.TeamId
import com.example.doer.shared.VenueId
import java.math.BigDecimal

/**
 * Сопоставление `CAP-CATALOG` (`ADR-0029`): exact → alias → fuzzy →
 * probabilistic. Пороги и скореры fuzzy/probabilistic передаются явно
 * (`MatchingConfig`, `EventSimilarityScorer`); без них шаг не выполняется
 * (fail closed, `Q-0042`). Неоднозначность и отсутствие результата — типизированные
 * `Ambiguous`/`NotFound`, произвольный выбор запрещён (`R-08`).
 */
class CatalogService(
    private val registry: CatalogRegistry,
    private val config: MatchingConfig = MatchingConfig(),
    private val fuzzyScorer: EventSimilarityScorer? = null,
    private val probabilisticScorer: EventSimilarityScorer? = null,
) : CatalogApi {

    override fun resolveEvent(query: EventQuery): EventResolution {
        val exact = exactMatches(query)
        if (exact.size == 1) return EventResolution.Resolved(exact.single().fixtureId, MatchMethod.EXACT)
        if (exact.size > 1) {
            return EventResolution.Ambiguous(
                exact.sortedBy { it.fixtureId.value }
                    .map { EventCandidate(it.fixtureId, MatchMethod.EXACT, null) },
            )
        }

        val alias = aliasMatches(query)
        if (alias != null) return alias

        val fuzzy = step(
            query = query,
            threshold = config.fuzzyThreshold,
            scorer = fuzzyScorer,
            method = MatchMethod.FUZZY,
        )
        if (fuzzy != null) return fuzzy

        return step(
            query = query,
            threshold = config.probabilisticThreshold,
            scorer = probabilisticScorer,
            method = MatchMethod.PROBABILISTIC,
        ) ?: EventResolution.NotFound
    }

    override fun resolveMarketType(
        venueId: VenueId,
        venueMarketType: String,
    ): MarketTypeResolution {
        val mapping = registry.marketMapping(venueId, venueMarketType)
            ?: return MarketTypeResolution.NotFound
        return MarketTypeResolution.Resolved(
            market = mapping.market,
            selectionMap = mapping.selectionMap,
            method = MatchMethod.EXACT,
        )
    }

    private fun exactMatches(query: EventQuery): List<CatalogEvent> {
        val normalizedSport = CatalogNormalizer.normalize(query.sport)
        val normalizedLeague = CatalogNormalizer.normalizeOptional(query.leagueCode)
        val home = registry.findTeamByNormalizedName(CatalogNormalizer.normalize(query.home))
            ?: return emptyList()
        val away = registry.findTeamByNormalizedName(CatalogNormalizer.normalize(query.away))
            ?: return emptyList()
        val event = registry.findEvent(
            normalizedSport,
            normalizedLeague,
            query.date,
            home.teamId,
            away.teamId,
        ) ?: return emptyList()
        return listOf(event)
    }

    private fun aliasMatches(query: EventQuery): EventResolution? {
        val querySport = CatalogNormalizer.normalize(query.sport)
        val normalizedLeague = CatalogNormalizer.normalizeOptional(query.leagueCode)
        val leagueCandidates = normalizedLeague?.let { resolveLeagueCandidates(it) }
        if (normalizedLeague != null && leagueCandidates.isNullOrEmpty()) return null
        val homeCandidates = resolveTeamCandidates(query.home)
        val awayCandidates = resolveTeamCandidates(query.away)
        if (homeCandidates.isEmpty() || awayCandidates.isEmpty()) {
            return null
        }
        val matched = registry.events().filter {
            val eventLeague = CatalogNormalizer.normalizeOptional(it.leagueCode)
            val leagueMatches = if (normalizedLeague == null) {
                eventLeague == null
            } else {
                eventLeague != null && eventLeague in leagueCandidates.orEmpty()
            }
            CatalogNormalizer.normalize(it.sport) == querySport &&
                leagueMatches &&
                it.date == query.date &&
                it.homeTeamId in homeCandidates &&
                it.awayTeamId in awayCandidates
        }
        if (matched.isEmpty()) return null
        val labelAmbiguous =
            (leagueCandidates?.size ?: 0) > 1 || homeCandidates.size > 1 || awayCandidates.size > 1
        if (!labelAmbiguous && matched.size == 1) {
            return EventResolution.Resolved(matched.single().fixtureId, MatchMethod.ALIAS)
        }
        return EventResolution.Ambiguous(
            matched.sortedBy { it.fixtureId.value }
                .map { EventCandidate(it.fixtureId, MatchMethod.ALIAS, null) },
        )
    }

    private fun resolveTeamCandidates(rawLabel: String): Set<TeamId> {
        val normalized = CatalogNormalizer.normalize(rawLabel)
        val candidates = linkedSetOf<TeamId>()
        registry.findTeamByNormalizedName(normalized)?.let { candidates += it.teamId }
        registry.findAlias(AliasKind.TEAM, rawLabel)?.let { alias ->
            if (registry.team(TeamId(alias.targetId)) != null) {
                candidates += TeamId(alias.targetId)
            }
        }
        return candidates
    }

    private fun resolveLeagueCandidates(rawLabel: String): Set<String> {
        val normalized = CatalogNormalizer.normalize(rawLabel)
        val candidates = linkedSetOf<String>()
        registry.events().forEach { event ->
            val code = CatalogNormalizer.normalizeOptional(event.leagueCode) ?: return@forEach
            if (code == normalized) candidates += code
        }
        registry.findAlias(AliasKind.LEAGUE, rawLabel)?.let { alias ->
            candidates += CatalogNormalizer.normalize(alias.targetId)
        }
        return candidates
    }

    private fun step(
        query: EventQuery,
        threshold: BigDecimal?,
        scorer: EventSimilarityScorer?,
        method: MatchMethod,
    ): EventResolution? {
        if (threshold == null || scorer == null) return null
        val querySport = CatalogNormalizer.normalize(query.sport)
        val scored = registry.events()
            .filter {
                it.date == query.date &&
                    CatalogNormalizer.normalize(it.sport) == querySport
            }
            .map { event ->
                val score = scorer.score(query, event)
                require(score >= BigDecimal.ZERO && score <= BigDecimal.ONE) {
                    "оценка скорера вне [0,1]: $score"
                }
                event to score
            }
            .filter { it.second >= threshold }
            .sortedWith(
                compareByDescending<Pair<CatalogEvent, BigDecimal>> { it.second }
                    .thenBy { it.first.fixtureId.value },
            )
        if (scored.isEmpty()) return null
        val top = scored.first()
        val second = scored.getOrNull(1)
        val resolved = if (second == null) {
            true
        } else {
            val margin = config.ambiguityMargin
            top.second > second.second && margin != null && top.second - second.second >= margin
        }
        return if (resolved) {
            EventResolution.Resolved(top.first.fixtureId, method)
        } else {
            EventResolution.Ambiguous(
                scored.map { EventCandidate(it.first.fixtureId, method, it.second) },
            )
        }
    }
}

package com.example.doer.feed.soccer.internal.application

import com.example.doer.catalog.CatalogEvent
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.shared.FixtureId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.TeamId
import com.example.doer.strategy.soccer.TeamTotalsFeatures
import com.example.doer.strategy.soccer.TotalsFeatureSource
import com.example.doer.strategy.soccer.TotalsFeatures
import com.example.doer.strategy.soccer.TotalsPoissonStrategyParams
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant

/**
 * PIT-фичи голов архива для totals-стратегии (`REQ-STRATEGY-011`, `ADR-0030`).
 *
 * Учитываются только завершённые матчи с непустыми голами, известные к `asOf`
 * (`availableAt = kickoff + settlementOffsetHours`) и начавшиеся раньше
 * текущего матча (`kickoff < kickoff(current)`). Окно команды — последние
 * `windowMatches` матчей; средний тотал лиги — по всем известным матчам той же
 * `leagueCode`. Нет матчей лиги или средний тотал ≤ 0 — `null` (fail closed).
 *
 * Для больших архивов строится хронологический индекс и скользящее состояние
 * по горизонту `asOf − kickoff(current)` (`ADR-0030`); математика и PIT-граница
 * совпадают с полным пересчётом.
 */
class ArchiveTotalsFeatureSource(
    private val history: HistoryPort,
    private val catalog: CatalogRegistry,
    private val params: TotalsPoissonStrategyParams,
    private val settlementOffsetHours: Int? = null,
) : TotalsFeatureSource {

    private data class IndexedFixture(
        val fixtureId: FixtureId,
        val kickoff: Instant,
        val event: CatalogEvent,
    )

    private data class IndexedResult(
        val fixtureId: FixtureId,
        val kickoff: Instant,
        val event: CatalogEvent,
        val homeGoals: Int,
        val awayGoals: Int,
        val availableAt: Instant,
    )

    private class RollingState {
        var cursor: Int = 0
        var lastAsOf: Instant? = null
        var lastKickoff: Instant? = null
        val teamHistory = mutableMapOf<TeamId, ArrayDeque<Pair<Int, Int>>>()
        val leagueGoals = mutableMapOf<String, Long>()
        val leagueMatches = mutableMapOf<String, Long>()

        fun reset() {
            cursor = 0
            lastAsOf = null
            lastKickoff = null
            teamHistory.clear()
            leagueGoals.clear()
            leagueMatches.clear()
        }
    }

    private val states = HashMap<Duration, RollingState>()

    private val indexedResults: List<IndexedResult> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        buildIndex()
    }

    @Synchronized
    override fun features(fixtureId: FixtureId, asOf: Instant): TotalsFeatures? {
        val currentEvent = catalog.event(fixtureId) ?: return null
        val currentKickoff = history.kickoff(fixtureId) ?: return null
        val offset = settlementOffsetHours
            ?: return featuresUnindexed(fixtureId, currentEvent, currentKickoff, asOf)

        val horizon = Duration.between(asOf, currentKickoff)
        val state = states.getOrPut(horizon) { RollingState() }
        val previousAsOf = state.lastAsOf
        val previousKickoff = state.lastKickoff
        if (previousAsOf != null && (asOf.isBefore(previousAsOf) || currentKickoff.isBefore(previousKickoff!!))) {
            state.reset()
        }
        state.lastAsOf = asOf
        state.lastKickoff = currentKickoff

        val events = indexedResults
        while (state.cursor < events.size) {
            val event = events[state.cursor]
            if (event.availableAt.isAfter(asOf)) break
            if (!event.kickoff.isBefore(currentKickoff)) break
            applyKnown(state, event)
            state.cursor++
        }
        return snapshot(fixtureId, asOf, currentEvent, state)
    }

    private fun buildIndex(): List<IndexedResult> {
        val offset = settlementOffsetHours ?: return emptyList()
        val indexed = ArrayList<IndexedResult>()
        for (season in history.seasons().sorted()) {
            for (fixtureId in history.fixtures(season)) {
                val kickoff = history.kickoff(fixtureId) ?: continue
                val event = catalog.event(fixtureId) ?: continue
                val availableAt = kickoff.plusSeconds(offset.toLong() * 3600L)
                val result = history.result(fixtureId, availableAt, offset) ?: continue
                if (result.status != ResultStatus.FINISHED) continue
                val homeGoals = result.goalsHome ?: continue
                val awayGoals = result.goalsAway ?: continue
                indexed += IndexedResult(
                    fixtureId = fixtureId,
                    kickoff = kickoff,
                    event = event,
                    homeGoals = homeGoals,
                    awayGoals = awayGoals,
                    availableAt = availableAt,
                )
            }
        }
        return indexed
            .distinctBy { it.fixtureId }
            .sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value }))
    }

    private fun applyKnown(state: RollingState, event: IndexedResult) {
        val home = event.event.homeTeamId
        val away = event.event.awayTeamId
        addTeam(state, home, event.homeGoals, event.awayGoals)
        addTeam(state, away, event.awayGoals, event.homeGoals)
        val league = event.event.leagueCode ?: return
        state.leagueGoals[league] = (state.leagueGoals[league] ?: 0L) +
            event.homeGoals.toLong() + event.awayGoals.toLong()
        state.leagueMatches[league] = (state.leagueMatches[league] ?: 0L) + 1L
    }

    private fun featuresUnindexed(
        fixtureId: FixtureId,
        currentEvent: CatalogEvent,
        currentKickoff: Instant,
        asOf: Instant,
    ): TotalsFeatures? {
        val allFixtures = history.seasons()
            .sorted()
            .flatMap { season ->
                history.fixtures(season).mapNotNull { candidateId ->
                    val kickoff = history.kickoff(candidateId) ?: return@mapNotNull null
                    val event = catalog.event(candidateId) ?: return@mapNotNull null
                    IndexedFixture(candidateId, kickoff, event)
                }
            }
            .distinctBy { it.fixtureId }
            .sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value }))

        val known = allFixtures.mapNotNull { fixture ->
            if (fixture.fixtureId == fixtureId) return@mapNotNull null
            if (!fixture.kickoff.isBefore(currentKickoff)) return@mapNotNull null
            if (fixture.kickoff.isAfter(asOf)) return@mapNotNull null
            val result = history.result(fixture.fixtureId, asOf, settlementOffsetHours)
                ?: return@mapNotNull null
            if (result.status != ResultStatus.FINISHED) return@mapNotNull null
            val homeGoals = result.goalsHome ?: return@mapNotNull null
            val awayGoals = result.goalsAway ?: return@mapNotNull null
            IndexedResult(
                fixtureId = fixture.fixtureId,
                kickoff = fixture.kickoff,
                event = fixture.event,
                homeGoals = homeGoals,
                awayGoals = awayGoals,
                availableAt = fixture.kickoff,
            )
        }

        val state = RollingState()
        for (fixture in known) applyKnown(state, fixture)
        return snapshot(fixtureId, asOf, currentEvent, state)
    }

    private fun snapshot(
        fixtureId: FixtureId,
        asOf: Instant,
        currentEvent: CatalogEvent,
        state: RollingState,
    ): TotalsFeatures? {
        val league = currentEvent.leagueCode ?: return null
        val matches = state.leagueMatches[league] ?: return null
        val goals = state.leagueGoals[league] ?: return null
        if (matches <= 0L || goals <= 0L) return null
        val leagueAverage = BigDecimal.valueOf(goals)
            .divide(BigDecimal.valueOf(matches), SCALE, RoundingMode.HALF_UP)
        return TotalsFeatures(
            fixtureId = fixtureId,
            asOf = asOf,
            homeTeamId = currentEvent.homeTeamId,
            awayTeamId = currentEvent.awayTeamId,
            home = teamFeatures(currentEvent.homeTeamId, state),
            away = teamFeatures(currentEvent.awayTeamId, state),
            leagueAverageGoals = leagueAverage,
        )
    }

    private fun addTeam(state: RollingState, team: TeamId, goalsFor: Int, goalsAgainst: Int) {
        val queue = state.teamHistory.getOrPut(team) { ArrayDeque() }
        queue.addLast(goalsFor to goalsAgainst)
        while (queue.size > params.windowMatches) queue.removeFirst()
    }

    private fun teamFeatures(teamId: TeamId, state: RollingState): TeamTotalsFeatures {
        val queue = state.teamHistory[teamId] ?: return TeamTotalsFeatures(0, 0, 0)
        var goalsFor = 0
        var goalsAgainst = 0
        for ((scored, conceded) in queue) {
            goalsFor += scored
            goalsAgainst += conceded
        }
        return TeamTotalsFeatures(
            matches = queue.size,
            goalsFor = goalsFor,
            goalsAgainst = goalsAgainst,
        )
    }

    private companion object {
        const val SCALE = 12
    }
}

package com.example.doer.feed.soccer.internal.application

import com.example.doer.catalog.CatalogEvent
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.feed.soccer.internal.application.HistoryPort
import com.example.doer.shared.FixtureId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.strategy.soccer.BaselineStrategyParams
import com.example.doer.strategy.soccer.FeatureSource
import com.example.doer.strategy.soccer.FixtureFeatures
import com.example.doer.strategy.soccer.TeamFeatures
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant

/**
 * PIT-фичи архива для baseline-стратегии (`REQ-STRATEGY-002`, `ADR-0030`).
 *
 * Расположен в `feed` (а не в `strategy`), чтобы не создавать цикл модулей:
 * `feed` уже зависит от `strategy`/`catalog`; `strategy` остаётся чистым
 * контрактом и зависит только от `shared`.
 *
 * Результаты прошлых матчей запрашиваются только через
 * `history.result(other, asOf, settlementOffsetHours)` и дополнительно
 * фильтруются по `kickoff(other) < kickoff(current)`; внешние фиды не
 * используются. Elo/форма/отдых детерминированы для фиксированного `asOf`.
 *
 * Для больших архивов строится хронологический индекс завершённых матчей, а
 * состояние Elo/формы/отдыха ведётся скользящим курсором по горизонту `asOf`
 * (`ADR-0030`); математика и PIT-граница совпадают с полным пересчётом.
 */
class ArchiveFeatureSource(
    private val history: HistoryPort,
    private val catalog: CatalogRegistry,
    private val params: BaselineStrategyParams,
    private val settlementOffsetHours: Int? = null,
) : FeatureSource {

    private data class IndexedFixture(
        val fixtureId: FixtureId,
        val kickoff: Instant,
        val event: CatalogEvent,
    )

    private data class KnownResult(
        val fixture: IndexedFixture,
        val outcome: Selection,
    )

    private data class IndexedResult(
        val fixtureId: FixtureId,
        val kickoff: Instant,
        val event: CatalogEvent,
        val outcome: Selection,
        val availableAt: Instant,
    )

    private class RollingState {
        var cursor: Int = 0
        var applied: Int = 0
        var lastAsOf: Instant? = null
        var lastKickoff: Instant? = null
        val elo = mutableMapOf<TeamId, BigDecimal>()
        val formQueues = mutableMapOf<TeamId, ArrayDeque<Int>>()
        val lastKickoffByTeam = mutableMapOf<TeamId, Instant>()

        fun reset() {
            cursor = 0
            applied = 0
            lastAsOf = null
            lastKickoff = null
            elo.clear()
            formQueues.clear()
            lastKickoffByTeam.clear()
        }
    }

    private val states = HashMap<Duration, RollingState>()

    private val indexedResults: List<IndexedResult> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        buildIndex()
    }

    @Synchronized
    override fun features(fixtureId: FixtureId, asOf: Instant): FixtureFeatures? {
        val currentEvent = catalog.event(fixtureId) ?: return null
        val currentKickoff = history.kickoff(fixtureId) ?: return null
        val offset = settlementOffsetHours ?: return featuresUnindexed(fixtureId, currentEvent, currentKickoff, asOf)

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
        if (state.applied == 0) return null

        return FixtureFeatures(
            fixtureId = fixtureId,
            asOf = asOf,
            homeTeamId = currentEvent.homeTeamId,
            awayTeamId = currentEvent.awayTeamId,
            home = teamFeatures(
                currentEvent.homeTeamId, currentKickoff, state,
            ),
            away = teamFeatures(
                currentEvent.awayTeamId, currentKickoff, state,
            ),
        )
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
                val outcome = result.outcome1x2 ?: continue
                indexed += IndexedResult(fixtureId, kickoff, event, outcome, availableAt)
            }
        }
        return indexed
            .distinctBy { it.fixtureId }
            .sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value }))
    }

    private fun applyKnown(state: RollingState, event: IndexedResult) {
        val homeId = event.event.homeTeamId
        val awayId = event.event.awayTeamId
        val homeElo = state.elo[homeId] ?: params.eloInitialRating
        val awayElo = state.elo[awayId] ?: params.eloInitialRating
        val expectedHome = expectedHome(homeElo, awayElo)
        val expectedAway = BigDecimal.ONE.subtract(expectedHome)
        val actualHome = when (event.outcome) {
            Selection.HOME -> BigDecimal.ONE
            Selection.DRAW -> HALF
            Selection.AWAY -> BigDecimal.ZERO
            else -> error("исход 1X2 ожидался, получен ${event.outcome}")
        }
        val actualAway = BigDecimal.ONE.subtract(actualHome)
        state.elo[homeId] = homeElo.add(params.eloKFactor.multiply(actualHome.subtract(expectedHome)))
        state.elo[awayId] = awayElo.add(params.eloKFactor.multiply(actualAway.subtract(expectedAway)))
        addForm(state, homeId, when (event.outcome) {
            Selection.HOME -> 3
            Selection.DRAW -> 1
            else -> 0
        })
        addForm(state, awayId, when (event.outcome) {
            Selection.AWAY -> 3
            Selection.DRAW -> 1
            else -> 0
        })
        state.lastKickoffByTeam[homeId] = event.kickoff
        state.lastKickoffByTeam[awayId] = event.kickoff
        state.applied++
    }

    private fun featuresUnindexed(
        fixtureId: FixtureId,
        currentEvent: CatalogEvent,
        currentKickoff: Instant,
        asOf: Instant,
    ): FixtureFeatures? {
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
            val outcome = result.outcome1x2 ?: return@mapNotNull null
            KnownResult(fixture, outcome)
        }
        if (known.isEmpty()) return null

        val state = RollingState()
        for ((fixture, outcome) in known) {
            applyKnown(
                state,
                IndexedResult(fixture.fixtureId, fixture.kickoff, fixture.event, outcome, fixture.kickoff),
            )
        }
        return FixtureFeatures(
            fixtureId = fixtureId,
            asOf = asOf,
            homeTeamId = currentEvent.homeTeamId,
            awayTeamId = currentEvent.awayTeamId,
            home = teamFeatures(currentEvent.homeTeamId, currentKickoff, state),
            away = teamFeatures(currentEvent.awayTeamId, currentKickoff, state),
        )
    }

    private fun addForm(state: RollingState, team: TeamId, points: Int) {
        val queue = state.formQueues.getOrPut(team) { ArrayDeque() }
        queue.addLast(points)
        while (queue.size > params.formWindow) queue.removeFirst()
    }

    private fun teamFeatures(
        teamId: TeamId,
        currentKickoff: Instant,
        state: RollingState,
    ): TeamFeatures {
        val rating = state.elo[teamId] ?: params.eloInitialRating
        val queue = state.formQueues[teamId]
        val form = if (queue.isNullOrEmpty()) {
            null
        } else {
            BigDecimal.valueOf(queue.sum().toLong()).divide(
                BigDecimal.valueOf(3L * queue.size),
                SCALE,
                RoundingMode.HALF_UP,
            )
        }
        val last = state.lastKickoffByTeam[teamId]
        val restDays = last?.let {
            val days = Duration.between(it, currentKickoff).toDays().toInt()
            if (days >= 0) days else null
        }
        return TeamFeatures(elo = rating.setScale(SCALE, RoundingMode.HALF_UP), form = form, restDays = restDays)
    }

    private fun expectedHome(homeElo: BigDecimal, awayElo: BigDecimal): BigDecimal {
        val exponent = homeElo.add(params.eloHomeAdvantage).subtract(awayElo).toDouble() / 400.0
        val value = 1.0 / (1.0 + Math.pow(10.0, -exponent))
        return BigDecimal.valueOf(value).setScale(SCALE, RoundingMode.HALF_UP)
    }

    private companion object {
        const val SCALE = 12
        val HALF: BigDecimal = BigDecimal("0.5")
    }
}

package com.example.doer.feed

import com.example.doer.catalog.CatalogEvent
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.feed.HistoryPort
import com.example.doer.shared.FixtureId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.strategy.BaselineStrategyParams
import com.example.doer.strategy.FeatureSource
import com.example.doer.strategy.FixtureFeatures
import com.example.doer.strategy.TeamFeatures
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

    override fun features(fixtureId: FixtureId, asOf: Instant): FixtureFeatures? {
        val currentEvent = catalog.event(fixtureId) ?: return null
        val currentKickoff = history.kickoff(fixtureId) ?: return null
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

        val elo = mutableMapOf<TeamId, BigDecimal>()
        val formQueues = mutableMapOf<TeamId, ArrayDeque<Int>>()
        val lastKickoff = mutableMapOf<TeamId, Instant>()
        for ((fixture, outcome) in known) {
            val homeId = fixture.event.homeTeamId
            val awayId = fixture.event.awayTeamId
            val homeElo = elo[homeId] ?: params.eloInitialRating
            val awayElo = elo[awayId] ?: params.eloInitialRating
            val expectedHome = expectedHome(homeElo, awayElo)
            val expectedAway = BigDecimal.ONE.subtract(expectedHome)
            val actualHome = when (outcome) {
                Selection.HOME -> BigDecimal.ONE
                Selection.DRAW -> HALF
                Selection.AWAY -> BigDecimal.ZERO
                else -> error("исход 1X2 ожидался, получен $outcome")
            }
            val actualAway = BigDecimal.ONE.subtract(actualHome)
            elo[homeId] = homeElo.add(params.eloKFactor.multiply(actualHome.subtract(expectedHome)))
            elo[awayId] = awayElo.add(params.eloKFactor.multiply(actualAway.subtract(expectedAway)))
            addForm(formQueues, homeId, when (outcome) {
                Selection.HOME -> 3
                Selection.DRAW -> 1
                else -> 0
            })
            addForm(formQueues, awayId, when (outcome) {
                Selection.AWAY -> 3
                Selection.DRAW -> 1
                else -> 0
            })
            lastKickoff[homeId] = fixture.kickoff
            lastKickoff[awayId] = fixture.kickoff
        }

        return FixtureFeatures(
            fixtureId = fixtureId,
            asOf = asOf,
            homeTeamId = currentEvent.homeTeamId,
            awayTeamId = currentEvent.awayTeamId,
            home = teamFeatures(
                currentEvent.homeTeamId, currentKickoff, elo, formQueues, lastKickoff,
            ),
            away = teamFeatures(
                currentEvent.awayTeamId, currentKickoff, elo, formQueues, lastKickoff,
            ),
        )
    }

    private fun addForm(queues: MutableMap<TeamId, ArrayDeque<Int>>, team: TeamId, points: Int) {
        val queue = queues.getOrPut(team) { ArrayDeque() }
        queue.addLast(points)
        while (queue.size > params.formWindow) queue.removeFirst()
    }

    private fun teamFeatures(
        teamId: TeamId,
        currentKickoff: Instant,
        elo: Map<TeamId, BigDecimal>,
        formQueues: Map<TeamId, ArrayDeque<Int>>,
        lastKickoff: Map<TeamId, Instant>,
    ): TeamFeatures {
        val rating = elo[teamId] ?: params.eloInitialRating
        val queue = formQueues[teamId]
        val form = if (queue.isNullOrEmpty()) {
            null
        } else {
            BigDecimal.valueOf(queue.sum().toLong()).divide(
                BigDecimal.valueOf(3L * queue.size),
                SCALE,
                RoundingMode.HALF_UP,
            )
        }
        val last = lastKickoff[teamId]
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

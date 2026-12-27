package com.example.doer.basketball.strategy

import com.example.doer.basketball.feed.BasketballFeedStore
import com.example.doer.shared.FixtureId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.TeamId
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

data class BasketballTeamWindow(
    val matches: Int,
    val pointsFor: Long,
    val pointsAgainst: Long,
) {
    init {
        require(matches >= 0) { "matches не может быть отрицательным" }
        require(pointsFor >= 0 && pointsAgainst >= 0) { "очки не могут быть отрицательными" }
    }
}

data class BasketballTotalsFeatures(
    val fixtureId: FixtureId,
    val leagueAverageTotal: BigDecimal,
    val home: BasketballTeamWindow,
    val away: BasketballTeamWindow,
)

/** PIT-источник фич тотала (`REQ-BASKETBALL-STRATEGY-003`). */
interface BasketballFeatureSource {
    fun features(fixtureId: FixtureId, asOf: Instant): BasketballTotalsFeatures?
}

/**
 * Фичи тотала из `BasketballFeedStore`: только завершённые матчи с
 * `kickoff < kickoff(current)`, результат которых раскрыт к `asOf` с учётом
 * `settlementOffsetHours`; среднее лиги — по всем доступным завершённым матчам,
 * окно команды — последние `windowMatches` по kickoff (PIT, без утечки).
 */
class BasketballFeedFeatureSource(
    private val store: BasketballFeedStore,
    private val settlementOffsetHours: Int,
    private val windowMatches: Int,
) : BasketballFeatureSource {
    init {
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
        require(windowMatches >= 1) { "windowMatches должен быть >= 1" }
    }

    private data class KnownGame(
        val fixture: com.example.doer.basketball.feed.BasketballFixture,
        val homeScore: Int,
        val awayScore: Int,
    )

    override fun features(fixtureId: FixtureId, asOf: Instant): BasketballTotalsFeatures? {
        val current = store.fixture(fixtureId) ?: return null
        val known = store.fixtures(null)
            .asSequence()
            .filter { it.kickoff.isBefore(current.kickoff) }
            .mapNotNull { fixture ->
                val result = store.result(fixture.fixtureId, asOf, settlementOffsetHours)
                    ?: return@mapNotNull null
                if (result.status != ResultStatus.FINISHED || result.shootout) return@mapNotNull null
                val home = result.homeScore ?: return@mapNotNull null
                val away = result.awayScore ?: return@mapNotNull null
                KnownGame(fixture, home, away)
            }
            .toList()
        if (known.isEmpty()) return null
        val leagueAverageTotal = known
            .fold(BigDecimal.ZERO) { acc, game ->
                acc.add(BigDecimal.valueOf((game.homeScore + game.awayScore).toLong()))
            }
            .divide(BigDecimal.valueOf(known.size.toLong()), SCALE, RoundingMode.HALF_UP)
        return BasketballTotalsFeatures(
            fixtureId = fixtureId,
            leagueAverageTotal = leagueAverageTotal,
            home = window(known, current.homeTeamId),
            away = window(known, current.awayTeamId),
        )
    }

    private fun window(games: List<KnownGame>, teamId: TeamId): BasketballTeamWindow {
        val teamGames = games
            .filter { it.fixture.homeTeamId == teamId || it.fixture.awayTeamId == teamId }
            .sortedByDescending { it.fixture.kickoff }
            .take(windowMatches)
        var pointsFor = 0L
        var pointsAgainst = 0L
        for (game in teamGames) {
            if (game.fixture.homeTeamId == teamId) {
                pointsFor += game.homeScore
                pointsAgainst += game.awayScore
            } else {
                pointsFor += game.awayScore
                pointsAgainst += game.homeScore
            }
        }
        return BasketballTeamWindow(teamGames.size, pointsFor, pointsAgainst)
    }

    private companion object {
        const val SCALE = 10
    }
}

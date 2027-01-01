package com.example.doer.strategy.basketball

import com.example.doer.shared.FixtureId
import java.math.BigDecimal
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

/** PIT-источник фич тотала (`REQ-STRATEGY-015`). */
interface BasketballFeatureSource {
    fun features(fixtureId: FixtureId, asOf: Instant): BasketballTotalsFeatures?
}

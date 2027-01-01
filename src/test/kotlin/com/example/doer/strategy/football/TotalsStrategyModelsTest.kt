package com.example.doer.strategy.football

import com.example.doer.strategy.StrategyDescriptor

import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.TeamId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class TotalsStrategyModelsTest {
    private fun params(
        window: Int = 10,
        smoothing: String = "5",
        homeFactor: String = "1.1",
        minEdge: String = "0.05",
    ) = TotalsPoissonStrategyParams(
        windowMatches = window,
        smoothingMatches = BigDecimal(smoothing),
        homeFactor = BigDecimal(homeFactor),
        minEdge = BigDecimal(minEdge),
        quoteBookmaker = BookmakerId("MARKET_AVG"),
    )

    @Test
    fun `параметры totals не имеют дефолтов и валидируют диапазоны`() {
        assertEquals(10, params().windowMatches)
        assertThrows(IllegalArgumentException::class.java) { params(window = 0) }
        assertThrows(IllegalArgumentException::class.java) { params(smoothing = "0") }
        assertThrows(IllegalArgumentException::class.java) { params(smoothing = "-1") }
        assertThrows(IllegalArgumentException::class.java) { params(homeFactor = "0") }
        assertThrows(IllegalArgumentException::class.java) { params(homeFactor = "-1") }
        assertThrows(IllegalArgumentException::class.java) { params(minEdge = "-0.01") }
        assertThrows(IllegalArgumentException::class.java) {
            params().copy(quoteBookmaker = BookmakerId(" "))
        }
    }

    @Test
    fun `конфигурация totals фиксирует имя версию и producesEvidence реализации`() {
        val valid = TotalsPoissonStrategyConfig(
            accountId = AccountId("acc-1"),
            descriptor = StrategyDescriptor(
                TotalsPoissonStrategyConfig.TOTALS_NAME,
                "v1",
                producesEvidence = true,
            ),
            params = params(),
        )
        assertEquals("strategy-config-v1", valid.schemaVersion)
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(descriptor = valid.descriptor.copy(name = "baseline-elo-form"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(descriptor = valid.descriptor.copy(version = " "))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(descriptor = valid.descriptor.copy(producesEvidence = false))
        }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(accountId = AccountId(" ")) }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(schemaVersion = "v2") }
    }

    @Test
    fun `totals-фичи валидируют диапазоны и идентификаторы`() {
        val team = TeamTotalsFeatures(matches = 2, goalsFor = 3, goalsAgainst = 1)
        val features = TotalsFeatures(
            fixtureId = FixtureId("f1"),
            asOf = Instant.parse("2024-08-01T00:00:00Z"),
            homeTeamId = TeamId("a"),
            awayTeamId = TeamId("b"),
            home = team,
            away = team,
            leagueAverageGoals = BigDecimal("2.5"),
        )
        assertEquals(BigDecimal("2.5"), features.leagueAverageGoals)
        assertThrows(IllegalArgumentException::class.java) { TeamTotalsFeatures(-1, 0, 0) }
        assertThrows(IllegalArgumentException::class.java) { TeamTotalsFeatures(1, -1, 0) }
        assertThrows(IllegalArgumentException::class.java) { TeamTotalsFeatures(1, 0, -1) }
        assertThrows(IllegalArgumentException::class.java) {
            features.copy(leagueAverageGoals = BigDecimal.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            features.copy(homeTeamId = TeamId(" "))
        }
    }
}

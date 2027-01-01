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

class StrategyModelsTest {
    private fun params(
        initial: String = "1500",
        k: String = "20",
        homeAdvantage: String = "60",
        formWindow: Int = 5,
        formWeight: String = "50",
        restDaysCap: Int = 7,
        restWeight: String = "10",
        draw: String = "0.25",
        minEdge: String = "0.02",
    ) = BaselineStrategyParams(
        eloInitialRating = BigDecimal(initial),
        eloKFactor = BigDecimal(k),
        eloHomeAdvantage = BigDecimal(homeAdvantage),
        formWindow = formWindow,
        formWeight = BigDecimal(formWeight),
        restDaysCap = restDaysCap,
        restWeight = BigDecimal(restWeight),
        drawProbability = BigDecimal(draw),
        minEdge = BigDecimal(minEdge),
        quoteBookmaker = BookmakerId("MARKET_AVG"),
    )

    @Test
    fun `параметры baseline не имеют дефолтов и валидируют диапазоны`() {
        assertEquals(BigDecimal("1500"), params().eloInitialRating)
        assertThrows(IllegalArgumentException::class.java) { params(initial = "0") }
        assertThrows(IllegalArgumentException::class.java) { params(k = "0") }
        assertThrows(IllegalArgumentException::class.java) { params(homeAdvantage = "-1") }
        assertThrows(IllegalArgumentException::class.java) { params(formWindow = 0) }
        assertThrows(IllegalArgumentException::class.java) { params(formWeight = "-1") }
        assertThrows(IllegalArgumentException::class.java) { params(restDaysCap = 0) }
        assertThrows(IllegalArgumentException::class.java) { params(restWeight = "-1") }
        assertThrows(IllegalArgumentException::class.java) { params(draw = "0") }
        assertThrows(IllegalArgumentException::class.java) { params(draw = "1") }
        assertThrows(IllegalArgumentException::class.java) { params(minEdge = "-0.01") }
        assertThrows(IllegalArgumentException::class.java) { params().copy(quoteBookmaker = BookmakerId(" ")) }
    }

    @Test
    fun `конфигурация baseline фиксирует имя, версию и producesEvidence реализации`() {
        val valid = BaselineStrategyConfig(
            accountId = AccountId("acc-1"),
            descriptor = StrategyDescriptor("baseline-elo-form", "v1", producesEvidence = true),
            params = params(),
        )
        assertEquals("strategy-config-v1", valid.schemaVersion)
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(descriptor = valid.descriptor.copy(name = "other"))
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
    fun `фичи команды и события валидируют диапазоны и идентификаторы`() {
        val features = TestFeatures()
        assertEquals(BigDecimal("1500.123456789012"), features.elo)
        assertThrows(IllegalArgumentException::class.java) { TeamFeatures(BigDecimal("1500"), BigDecimal("1.1"), null) }
        assertThrows(IllegalArgumentException::class.java) { TeamFeatures(BigDecimal("1500"), null, -1) }
        assertThrows(IllegalArgumentException::class.java) {
            FixtureFeatures(
                FixtureId(" "), Instant.parse("2024-08-01T00:00:00Z"),
                TeamId("a"), TeamId("b"), TeamFeatures(BigDecimal("1500"), null, null),
                TeamFeatures(BigDecimal("1500"), null, null),
            )
        }
    }

    private fun TestFeatures() = TeamFeatures(BigDecimal("1500.123456789012"), BigDecimal("0.5"), 3)
}

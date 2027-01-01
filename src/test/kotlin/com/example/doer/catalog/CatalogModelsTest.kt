package com.example.doer.catalog

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.math.BigDecimal
import java.time.LocalDate

class CatalogModelsTest {
    private val fixtureId = FixtureId("fixture-1")

    @Test
    fun `команда и событие валидируют идентификаторы и различие команд`() {
        assertThrows<IllegalArgumentException> { Team(TeamId(" "), "Alpha") }
        assertThrows<IllegalArgumentException> { Team(TeamId("team-1"), " ") }
        assertThrows<IllegalArgumentException> {
            CatalogEvent(fixtureId, "soccer", "E0", LocalDate.of(2024, 8, 10), TeamId("t"), TeamId("t"))
        }
        assertThrows<IllegalArgumentException> {
            CatalogEvent(FixtureId(" "), "soccer", "E0", LocalDate.of(2024, 8, 10), TeamId("a"), TeamId("b"))
        }
        assertThrows<IllegalArgumentException> {
            CatalogEvent(fixtureId, " ", "E0", LocalDate.of(2024, 8, 10), TeamId("a"), TeamId("b"))
        }
        val noLeague = CatalogEvent(fixtureId, "soccer", null, LocalDate.of(2024, 8, 10), TeamId("a"), TeamId("b"))
        assertEquals(null, noLeague.leagueCode)
    }

    @Test
    fun `рыночное отображение требует полной биекции исходов`() {
        val valid = VenueMarketMapping(
            venueId = VenueId("PAPER"),
            venueMarketType = "1X2",
            market = Market.X1X2,
            selectionMap = linkedMapOf(
                "home" to Selection.HOME,
                "draw" to Selection.DRAW,
                "away" to Selection.AWAY,
            ),
        )
        assertEquals(Market.X1X2, valid.market)
        assertThrows<IllegalArgumentException> {
            VenueMarketMapping(
                VenueId("PAPER"), "1X2", Market.X1X2,
                mapOf("home" to Selection.HOME, "away" to Selection.AWAY),
            )
        }
        assertThrows<IllegalArgumentException> {
            VenueMarketMapping(
                VenueId("PAPER"), "1X2", Market.X1X2,
                mapOf(
                    "home" to Selection.HOME,
                    "draw" to Selection.HOME,
                    "away" to Selection.AWAY,
                ),
            )
        }
        assertThrows<IllegalArgumentException> {
            VenueMarketMapping(
                VenueId("PAPER"), "1X2", Market.X1X2,
                mapOf(
                    "home" to Selection.HOME,
                    "draw" to Selection.DRAW,
                    "away" to Selection.AWAY,
                    "extra" to Selection.OVER,
                ),
            )
        }
        assertThrows<IllegalArgumentException> {
            VenueMarketMapping(VenueId("PAPER"), " ", Market.X1X2, valid.selectionMap)
        }
    }

    @Test
    fun `результат и кандидат сопоставления типизированы и валидируют оценку`() {
        assertEquals(
            EventResolution.Resolved(fixtureId, MatchMethod.EXACT),
            EventResolution.Resolved(fixtureId, MatchMethod.EXACT),
        )
        assertEquals(
            EventCandidate(fixtureId, MatchMethod.EXACT, null),
            EventCandidate(fixtureId, MatchMethod.EXACT, null),
        )
        assertThrows<IllegalArgumentException> {
            EventCandidate(fixtureId, MatchMethod.EXACT, BigDecimal("0.5"))
        }
        assertThrows<IllegalArgumentException> {
            EventCandidate(fixtureId, MatchMethod.FUZZY, null)
        }
        assertThrows<IllegalArgumentException> {
            EventCandidate(fixtureId, MatchMethod.PROBABILISTIC, BigDecimal("1.1"))
        }
        assertThrows<IllegalArgumentException> { EventResolution.Ambiguous(emptyList()) }
        assertThrows<IllegalArgumentException> {
            EventResolution.Ambiguous(
                listOf(
                    EventCandidate(fixtureId, MatchMethod.FUZZY, BigDecimal("0.9")),
                    EventCandidate(fixtureId, MatchMethod.PROBABILISTIC, BigDecimal("0.8")),
                ),
            )
        }
        val resolved = MarketTypeResolution.Resolved(
            Market.OU_2_5,
            mapOf("over" to Selection.OVER, "under" to Selection.UNDER),
        )
        assertEquals(MatchMethod.EXACT, resolved.method)
        assertThrows<IllegalArgumentException> {
            MarketTypeResolution.Resolved(Market.OU_2_5, mapOf("over" to Selection.OVER))
        }
    }

    @Test
    fun `пороги сопоставления по умолчанию отсутствуют и валидируют диапазон`() {
        val empty = MatchingConfig()
        assertEquals(null, empty.fuzzyThreshold)
        assertEquals(null, empty.probabilisticThreshold)
        assertEquals(null, empty.ambiguityMargin)
        assertThrows<IllegalArgumentException> {
            MatchingConfig(fuzzyThreshold = BigDecimal("-0.1"))
        }
        assertThrows<IllegalArgumentException> {
            MatchingConfig(probabilisticThreshold = BigDecimal("1.01"))
        }
        assertThrows<IllegalArgumentException> {
            MatchingConfig(ambiguityMargin = BigDecimal("-0.01"))
        }
        assertEquals(BigDecimal("0.8"), MatchingConfig(fuzzyThreshold = BigDecimal("0.8")).fuzzyThreshold)
    }

    @Test
    fun `алиас и отказ реестра валидируют поля`() {
        assertThrows<IllegalArgumentException> { CatalogAlias(AliasKind.TEAM, " ", "team-1") }
        assertThrows<IllegalArgumentException> { CatalogAlias(AliasKind.LEAGUE, "Prem", " ") }
        assertThrows<IllegalArgumentException> {
            CatalogResult.Rejected(CatalogReject.ALIAS_CONFLICT, " ")
        }
        assertEquals(
            CatalogReject.ALIAS_CONFLICT,
            CatalogResult.Rejected(CatalogReject.ALIAS_CONFLICT).code,
        )
    }
}

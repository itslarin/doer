package com.example.doer.validate.soccer

import com.example.doer.validate.soccer.internal.adapter.outbound.parquet.ParquetLineMatchSource

import com.example.doer.validate.hypothesis.HypothesisTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.time.Instant

class ParquetLineMatchSourceTest {

    private val source = ParquetLineMatchSource(Path.of("data", "archive-movement"))

    @Test
    fun `источник читает полный набор матчей и результаты среза и rest`() {
        val protocol = HypothesisTestSupport.protocol().copy(
            dataset = HypothesisTestSupport.protocol().dataset.copy(
                seasons = emptyList(),
                tournaments = emptyList(),
            ),
        )
        val matches = source.matches(protocol)
        assertEquals(63_597, matches.size)
        assertTrue(matches.any { it.fixtureId.value == "1549671" })
        assertTrue(matches.any { it.fixtureId.value == "1502095" })
        val root = matches.single { it.fixtureId.value == "1549671" }
        assertEquals("FRA-L1", root.tournament)
        assertEquals("2018-2019", root.season)
        assertEquals(Instant.parse("2018-08-11T18:00:00Z"), root.kickoff)
        assertEquals(true, root.settled)
        assertEquals(matches.sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value })), matches)
    }

    @Test
    fun `фильтр протокола по сезону и турниру применяется к матчам`() {
        val protocol = HypothesisTestSupport.protocol().copy(
            dataset = HypothesisTestSupport.protocol().dataset.copy(
                seasons = listOf("2026"),
                tournaments = listOf("JPN-J2"),
            ),
        )
        val matches = source.matches(protocol)
        assertTrue(matches.isNotEmpty())
        assertTrue(matches.all { it.season == "2026" && it.tournament == "JPN-J2" })
    }
}

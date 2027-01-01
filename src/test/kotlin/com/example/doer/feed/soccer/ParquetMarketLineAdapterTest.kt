package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.adapter.outbound.parquet.ParquetMarketLineAdapter
import com.example.doer.feed.LineHistoryQuery
import com.example.doer.feed.LineMarket
import com.example.doer.feed.LineQuery
import com.example.doer.feed.MarketLineBatchSource
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

class ParquetMarketLineAdapterTest {

    private val adapter = ParquetMarketLineAdapter(Path.of("data", "archive-movement"))
    private val fixture = FixtureId("1549671")
    private val bet365 = BookmakerId("BET365")

    private fun assertDecimal(expected: String, actual: BigDecimal?) {
        assertEquals(0, BigDecimal(expected).compareTo(actual), "ожидалось $expected, получено $actual")
    }

    @Test
    fun `latest возвращает последнюю линию не позже asOf, без будущих тиков`() {
        val at = Instant.parse("2018-08-04T00:55:00Z")
        val line = adapter.latest(
            LineQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                asOf = at,
                bookmakerId = bet365,
            ),
        ).single()
        assertEquals(at, line.at)
        assertEquals(LineMarket.X1X2, line.market)
        assertEquals(null, line.line)
        assertDecimal("2.25", line.odds[Selection.HOME])
        assertDecimal("3.20", line.odds[Selection.DRAW])
        assertDecimal("3.30", line.odds[Selection.AWAY])

        val before = adapter.latest(
            LineQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                asOf = at.minusSeconds(1),
                bookmakerId = bet365,
            ),
        ).single()
        assertEquals(Instant.parse("2018-07-09T21:25:00Z"), before.at)
        assertDecimal("2.30", before.odds[Selection.HOME])
        assertDecimal("3.10", before.odds[Selection.AWAY])
    }

    @Test
    fun `history возвращает тики в замкнутом диапазоне в хронологическом порядке`() {
        val from = Instant.parse("2018-08-04T00:55:00Z")
        val to = Instant.parse("2018-08-11T05:40:00Z")
        val lines = adapter.history(
            LineHistoryQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                from = from,
                to = to,
                bookmakerId = bet365,
            ),
        )
        assertEquals(
            listOf(
                Instant.parse("2018-08-04T00:55:00Z"),
                Instant.parse("2018-08-09T00:32:00Z"),
                Instant.parse("2018-08-11T03:49:00Z"),
                Instant.parse("2018-08-11T05:40:00Z"),
            ),
            lines.map { it.at },
        )
        assertDecimal("2.25", lines.last().odds[Selection.HOME])
        assertDecimal("3.25", lines.last().odds[Selection.DRAW])
        assertDecimal("3.40", lines.last().odds[Selection.AWAY])

        val outside = adapter.history(
            LineHistoryQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                from = to.plusSeconds(1),
                to = to.plusSeconds(60),
                bookmakerId = bet365,
            ),
        )
        assertTrue(outside.isEmpty())
    }

    @Test
    fun `maxAge и фильтр букмекера ограничивают latest`() {
        val stale = adapter.latest(
            LineQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                asOf = Instant.parse("2018-08-04T00:56:00Z"),
                bookmakerId = bet365,
                maxAge = Duration.ofSeconds(30),
            ),
        )
        assertTrue(stale.isEmpty())

        val allBookmakers = adapter.latest(
            LineQuery(
                fixtureId = fixture,
                market = LineMarket.X1X2,
                asOf = Instant.parse("2018-08-04T00:55:00Z"),
            ),
        )
        assertTrue(allBookmakers.map { it.bookmakerId.value }.containsAll(listOf("BET365", "PINNACLE")))
        assertEquals(allBookmakers.map { it.bookmakerId.value }.sorted(), allBookmakers.map { it.bookmakerId.value })
    }

    @Test
    fun `адаптер отдаёт AH и OU с линией, включая rest`() {
        val ah = adapter.latest(
            LineQuery(
                fixtureId = fixture,
                market = LineMarket.AH,
                asOf = Instant.parse("2018-08-06T10:12:00Z"),
                bookmakerId = bet365,
            ),
        ).single()
        assertDecimal("-0.25", ah.line)
        assertDecimal("1.99", ah.odds[Selection.HOME])
        assertDecimal("1.91", ah.odds[Selection.AWAY])

        val ou = adapter.latest(
            LineQuery(
                fixtureId = fixture,
                market = LineMarket.OU,
                asOf = Instant.parse("2018-08-06T10:21:00Z"),
                bookmakerId = bet365,
            ),
        ).single()
        assertDecimal("2.25", ou.line)
        assertDecimal("1.95", ou.odds[Selection.OVER])
        assertDecimal("1.90", ou.odds[Selection.UNDER])

        val history = adapter.history(
            LineHistoryQuery(
                fixtureId = fixture,
                market = LineMarket.OU,
                from = Instant.parse("2018-08-06T06:34:00Z"),
                to = Instant.parse("2018-08-06T10:21:00Z"),
                bookmakerId = bet365,
                line = BigDecimal("2.25"),
            ),
        )
        assertEquals(2, history.size)
        assertEquals(Instant.parse("2018-08-06T06:34:00Z"), history.first().at)
        assertEquals(Instant.parse("2018-08-06T10:21:00Z"), history.last().at)

        val restFixture = FixtureId("1502095")
        val rest = adapter.latest(
            LineQuery(
                fixtureId = restFixture,
                market = LineMarket.X1X2,
                asOf = Instant.parse("2018-08-08T15:27:00Z"),
                bookmakerId = bet365,
            ),
        ).single()
        assertEquals(Instant.parse("2018-08-08T15:27:00Z"), rest.at)
        assertDecimal("2.30", rest.odds[Selection.HOME])
        assertDecimal("3.30", rest.odds[Selection.DRAW])
        assertDecimal("3.10", rest.odds[Selection.AWAY])
    }

    @Test
    fun `historyBatch совпадает с history по набору событий и фильтру линии`() {
        val fixtures = listOf(fixture, FixtureId("1502095"))
        val to = Instant.parse("2026-12-26T00:00:00Z")
        val batchSource: MarketLineBatchSource = adapter
        val batch = batchSource.historyBatch(fixtures, LineMarket.X1X2, Instant.EPOCH, to)
        fixtures.forEach { id ->
            val expected = adapter.history(
                LineHistoryQuery(
                    fixtureId = id,
                    market = LineMarket.X1X2,
                    from = Instant.EPOCH,
                    to = to,
                ),
            )
            assertEquals(expected, batch[id].orEmpty(), "X1X2 batch для ${id.value}")
        }
        val ouBatch = batchSource.historyBatch(
            fixtures,
            LineMarket.OU,
            Instant.EPOCH,
            to,
            BigDecimal("2.5"),
        )
        fixtures.forEach { id ->
            val expected = adapter.history(
                LineHistoryQuery(
                    fixtureId = id,
                    market = LineMarket.OU,
                    from = Instant.EPOCH,
                    to = to,
                    line = BigDecimal("2.5"),
                ),
            )
            assertEquals(expected, ouBatch[id].orEmpty(), "OU 2.5 batch для ${id.value}")
        }
        assertTrue(
            batchSource.historyBatch(
                emptyList(),
                LineMarket.X1X2,
                Instant.EPOCH,
                to,
            ).isEmpty(),
        )
    }

    @Test
    fun `неизвестное событие и нечисловой FixtureId дают пустой ответ`() {
        assertTrue(
            adapter.latest(
                LineQuery(
                    fixtureId = FixtureId("999999999"),
                    market = LineMarket.X1X2,
                    asOf = Instant.parse("2026-12-26T00:00:00Z"),
                ),
            ).isEmpty(),
        )
        assertTrue(
            adapter.latest(
                LineQuery(
                    fixtureId = FixtureId("not-a-match-id"),
                    market = LineMarket.X1X2,
                    asOf = Instant.parse("2026-12-26T00:00:00Z"),
                ),
            ).isEmpty(),
        )
        assertEquals(
            FixtureId("1549671"),
            ParquetMarketLineAdapter.fixtureId(1549671L),
        )
    }
}

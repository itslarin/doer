package com.example.doer.basketball.feed

import com.example.doer.basketball.BasketballTestData
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Snapshot
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class BasketballArchiveLoaderTest {
    private val kickoff = Instant.parse("2026-01-10T00:00:00Z")

    @Test
    fun `NBA фильтруется, котировки нормализуются в CLOSING с asOf=kickoff`() {
        val events = BasketballTestData.eventsCsv(
            BasketballTestData.event(eventId = "1001"),
            BasketballTestData.event(eventId = "2002", sport = "Football", league = "England Premier League", leagueSlug = "england-premier-league"),
        )
        val odds = BasketballTestData.oddsCsv(
            BasketballTestData.odds(eventId = "1001", bookmaker = "Bet365"),
            BasketballTestData.odds(eventId = "1001", bookmaker = "1xbet"),
            BasketballTestData.odds(eventId = "1001", bookmaker = "888Sport"),
            BasketballTestData.odds(eventId = "1001", bookmaker = "Betano", market = "Spread", line = "-3.5", priceHome = "1.90", priceAway = "1.90"),
            BasketballTestData.odds(eventId = "1001", bookmaker = "Betano", market = "Totals", line = "220.5", priceHome = "", priceAway = "", priceOver = "1.90", priceUnder = "1.90"),
        )
        val loaded = BasketballArchiveLoader().load(events, odds)
        assertEquals(1, loaded.fixtures.size)
        val fixture = loaded.fixtures.single()
        assertEquals("nba-2025-26-1001", fixture.fixtureId.value)
        assertEquals(setOf(BookmakerId("Bet365"), BookmakerId("1xbet"), BookmakerId("888Sport"), BookmakerId("Betano")), loaded.bookmakers)
        val mlQuotes = loaded.quotes.filter { it.market.type == com.example.doer.basketball.domain.BasketballMarketType.ML }
        assertEquals(6, mlQuotes.size)
        assertTrue(mlQuotes.all { it.snapshot == Snapshot.CLOSING && it.asOf == kickoff && it.asOfKnown && it.asOf == it.kickoff })
        assertTrue(mlQuotes.all { it.clvEligible })
        val spread = loaded.quotes.filter { it.market.type == com.example.doer.basketball.domain.BasketballMarketType.SPREAD }
        assertEquals(2, spread.size)
        assertEquals("basketball:spread:ft:-3.5", spread.first().market.toMarketKey().value)
        assertFalse(spread.first().clvEligible)
        assertEquals("basketball-odds-api-v1", loaded.parserVersion)
        assertEquals(DatasetProvenance.ODDS_API_IO_ATTRIBUTION, loaded.provenance.attribution)
        assertTrue(loaded.quarantines.isEmpty(), "валидные строки не должны попадать в карантин: ${loaded.quarantines}")
    }

    @Test
    fun `PIT - до kickoff закрытия нет, результат не раскрывается до settlement offset`() {
        val loaded = BasketballArchiveLoader().load(
            BasketballTestData.eventsCsv(BasketballTestData.event(eventId = "1001")),
            BasketballTestData.oddsCsv(
                BasketballTestData.odds(eventId = "1001", bookmaker = "Bet365"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "1xbet"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "888Sport"),
            ),
        )
        val store = BasketballFeedStore(loaded)
        val fixture = loaded.fixtures.single().fixtureId
        assertTrue(store.quotes(fixture, kickoff.minusSeconds(1)).isEmpty())
        assertEquals(6, store.quotes(fixture, kickoff).size)
        assertNull(store.result(fixture, kickoff.plusSeconds(48 * 3600L - 1), 48))
        val result = store.result(fixture, kickoff.plusSeconds(48 * 3600L), 48)
        assertNotNull(result)
        assertEquals(ResultStatus.FINISHED, result!!.status)
        assertEquals(112, result.homeScore)
        assertTrue(result.overtime)
        assertFalse(result.shootout)
    }

    @Test
    fun `неизвестная или неполная схема отклоняет файл целиком`() {
        val badEvents = "event_id,sport,league\n1,Basketball,NBA\n".toByteArray()
        assertThrows(BasketballArchiveSchemaException::class.java) {
            BasketballArchiveLoader().load(badEvents, BasketballTestData.oddsCsv())
        }
        val extraOdds = (BasketballTestData.ODDS_COLUMNS + "extra").joinToString(",") + "\n"
        assertThrows(BasketballArchiveSchemaException::class.java) {
            BasketballArchiveLoader().load(BasketballTestData.eventsCsv(), extraOdds.toByteArray())
        }
    }

    @Test
    fun `невалидные строки и неполные котировки уходят в карантин с причиной`() {
        val events = BasketballTestData.eventsCsv(
            BasketballTestData.event(eventId = "1001"),
            BasketballTestData.event(eventId = "1002", kickoff = "2026-01-11T00:00:00Z", home = "Miami Heat", away = "Utah Jazz"),
            BasketballTestData.event(eventId = "1003", shootout = "true"),
            BasketballTestData.event(eventId = "1004", result = "away"),
        )
        val odds = BasketballTestData.oddsCsv(
            // 1001: 2 полные книги + 1 неполная -> группа <3, incomplete в карантин
            BasketballTestData.odds(eventId = "1001", bookmaker = "Bet365"),
            BasketballTestData.odds(eventId = "1001", bookmaker = "1xbet"),
            BasketballTestData.odds(eventId = "1001", bookmaker = "888Sport", priceAway = ""),
            // 1002: невалидная линия Spread (четвертная) и дубликат ключа
            BasketballTestData.odds(eventId = "1002", kickoff = "2026-01-11T00:00:00Z", home = "Miami Heat", away = "Utah Jazz", bookmaker = "Bet365", market = "Spread", line = "-0.25", priceHome = "1.9", priceAway = "1.9"),
            BasketballTestData.odds(eventId = "1002", kickoff = "2026-01-11T00:00:00Z", home = "Miami Heat", away = "Utah Jazz", bookmaker = "Bet365"),
            BasketballTestData.odds(eventId = "1002", kickoff = "2026-01-11T00:00:00Z", home = "Miami Heat", away = "Utah Jazz", bookmaker = "Bet365"),
            // 1003: событие shootout=true отсутствует в валидных -> unknown event
            BasketballTestData.odds(eventId = "1003", bookmaker = "Bet365"),
            // 1004: счёт/результат не совпадает с events.csv
            BasketballTestData.odds(eventId = "1004", bookmaker = "Bet365", homeScore = "100"),
        )
        val loaded = BasketballArchiveLoader().load(events, odds)
        assertEquals(2, loaded.fixtures.size)
        val reasons = loaded.quarantines.map { it.reason }.toSet()
        assertTrue(BasketballQuarantineReason.SHOOTOUT_UNSUPPORTED in reasons)
        assertTrue(BasketballQuarantineReason.RESULT_INCONSISTENT in reasons)
        assertTrue(BasketballQuarantineReason.INCOMPLETE_TWO_WAY_QUOTE in reasons)
        assertTrue(BasketballQuarantineReason.UNSUPPORTED_LINE in reasons)
        assertTrue(BasketballQuarantineReason.DUPLICATE_KEY in reasons)
        assertTrue(BasketballQuarantineReason.UNKNOWN_EVENT in reasons)
        assertTrue(loaded.quotes.none { it.clvEligible })
    }

    @Test
    fun `отчёт покрытия и JSON соответствуют контракту и атрибуции`() {
        val loaded = BasketballArchiveLoader().load(
            BasketballTestData.eventsCsv(
                BasketballTestData.event(eventId = "1001"),
                BasketballTestData.event(eventId = "1002", home = "Miami Heat", away = "Utah Jazz", kickoff = "2026-01-11T00:00:00Z"),
            ),
            BasketballTestData.oddsCsv(
                BasketballTestData.odds(eventId = "1001", bookmaker = "Bet365"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "1xbet"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "888Sport"),
                BasketballTestData.odds(eventId = "1002", kickoff = "2026-01-11T00:00:00Z", home = "Miami Heat", away = "Utah Jazz", bookmaker = "Bet365"),
                BasketballTestData.odds(eventId = "1002", kickoff = "2026-01-11T00:00:00Z", home = "Miami Heat", away = "Utah Jazz", bookmaker = "1xbet"),
            ),
        )
        val report = BasketballCoverageReportBuilder().build(loaded)
        assertEquals(2, report.eventsTotal)
        assertEquals(1, report.seasons.size)
        val rowsBet365 = report.rows.filter { it.bookmaker.value == "Bet365" }
        assertEquals(3, rowsBet365.size)
        assertTrue(rowsBet365.any { it.market == com.example.doer.basketball.domain.BasketballMarketType.ML && it.eventsWithCompleteQuote == 2 })
        assertTrue(rowsBet365.any { it.market == com.example.doer.basketball.domain.BasketballMarketType.TOTALS && it.eventsWithCompleteQuote == 0 })
        val mlConsensus = report.consensus.filter { it.market == com.example.doer.basketball.domain.BasketballMarketType.ML }.sumOf { it.eventsEligible }
        assertEquals(1, mlConsensus)
        val fewer = report.exclusions.single { it.reason == BasketballExclusionReason.FEWER_THAN_3_BOOKMAKERS_ON_SAME_LINE }
        assertEquals(2, fewer.rows)
        val json = BasketballCoverageReportJson.encode(report)
        assertEquals("basketball-coverage-report-v1", JsonPath.read(json, "$.schema_version"))
        assertEquals(DatasetProvenance.ODDS_API_IO_ATTRIBUTION, JsonPath.read(json, "$.dataset.attribution"))
        assertEquals("NBA", JsonPath.read(json, "$.league"))
        assertFalse(json.contains("Pinnacle"))
        val schemaText = listOf(
            Path.of("openspec/changes/add-mvp0b-basketball/design/basketball-coverage-report.schema.json"),
            Path.of("openspec/changes/archive/2026-12-27-add-mvp0b-basketball/design/basketball-coverage-report.schema.json"),
        ).first { Files.exists(it) }.let(Files::readString)
        @Suppress("UNCHECKED_CAST")
        val schemaKeys = (JsonPath.read<Any>(schemaText, "$.properties") as Map<String, Any?>).keys
        @Suppress("UNCHECKED_CAST")
        val jsonKeys = (JsonPath.read<Any>(json, "$") as Map<String, Any?>).keys
        assertEquals(schemaKeys, jsonKeys)
    }

    @Test
    fun `реальный архив Odds API io 2025 26 загружается с NBA-срезом и провенансом`() {
        val dir = Path.of("data/basketball/odds-api-io-2025-26")
        val loaded = BasketballArchiveLoader().load(
            Files.readAllBytes(dir.resolve("events.csv")),
            Files.readAllBytes(dir.resolve("closing_odds.csv")),
        )
        assertEquals(963, loaded.fixtures.size)
        assertEquals(10, loaded.bookmakers.size)
        assertEquals("2025-26", loaded.seasons.single())
        assertTrue(loaded.quarantines.isNotEmpty(), "1 строка с overround<1 должна уйти в карантин")
        val coverage = BasketballCoverageReportBuilder().build(loaded)
        val ml = coverage.consensus.first { it.market == com.example.doer.basketball.domain.BasketballMarketType.ML }
        assertTrue(ml.eventsEligible > 900, "ML покрытие консенсусом ожидается высоким: $ml")
        assertEquals(DatasetProvenance.ODDS_API_IO_ATTRIBUTION, coverage.dataset.attribution)
        assertEquals("CC BY 4.0", coverage.dataset.license)
    }
}
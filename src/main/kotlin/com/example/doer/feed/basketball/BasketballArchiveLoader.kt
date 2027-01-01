package com.example.doer.feed.basketball

import com.example.doer.catalog.basketball.BasketballCatalog
import com.example.doer.catalog.basketball.BasketballEventResolution
import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.shared.basketball.BasketballQuote
import com.example.doer.shared.basketball.BasketballResult
import com.example.doer.shared.basketball.Period
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVParser
import org.apache.commons.csv.CSVRecord
import java.io.StringReader
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class BasketballArchiveSchemaException(message: String) : IllegalArgumentException(message)

/**
 * CSV-адаптер сырья Odds-API.io Historical Closing Odds Sample 2025-26
 * (`REQ-FEED-013/002`, `ADR-0047`): только NBA, строгая схема,
 * `CLOSING` с `asOf=kickoff`, типизированный карантин и provenance CC BY 4.0.
 */
class BasketballArchiveLoader(
    private val catalog: BasketballCatalog = BasketballCatalog(),
    private val provenance: DatasetProvenance = DatasetProvenance.ODDS_API_IO_2025_26,
    private val targetSeason: String = TARGET_SEASON,
) {
    val parserVersion: String = PARSER_VERSION

    fun load(eventsCsv: ByteArray, closingOddsCsv: ByteArray): BasketballFeedLoadResult {
        val quarantines = mutableListOf<BasketballQuarantine>()
        var filtered = 0

        val events = mutableListOf<BasketballFixture>()
        val results = LinkedHashMap<FixtureId, BasketballResult>()
        val parsedEvents = LinkedHashMap<String, ParsedEvent>()
        val seenEventIds = HashSet<String>()

        parseFile(eventsCsv, "events.csv", EVENTS_COLUMNS) { line, row ->
            if (!isNbaRow(row)) {
                filtered++
                return@parseFile
            }
            val eventId = row["event_id"].orEmpty().trim()
            if (eventId.isEmpty()) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.INVALID_ROW, "пустой event_id", season = targetSeason)
                return@parseFile
            }
            if (!seenEventIds.add(eventId)) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.DUPLICATE_KEY, "дубликат event_id=$eventId", season = targetSeason)
                return@parseFile
            }
            val season = row["season"].orEmpty().trim()
            val kickoff = row["kickoff_utc"].orEmpty().trim().let { raw ->
                runCatching { Instant.parse(raw) }.getOrNull()
            }
            if (kickoff == null) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.INVALID_ROW, "невалидный kickoff_utc у события $eventId", season = season)
                return@parseFile
            }
            val date = LocalDate.ofInstant(kickoff, NBA_DATE_ZONE)
            val homeRaw = row["home_team"].orEmpty().trim()
            val awayRaw = row["away_team"].orEmpty().trim()
            if (homeRaw.isEmpty() || awayRaw.isEmpty()) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.IDENTITY_UNRESOLVED, "нет home_team/away_team у события $eventId", season = season)
                return@parseFile
            }
            val homeScore = parseIntOrNull(row["home_score"].orEmpty().trim())
            val awayScore = parseIntOrNull(row["away_score"].orEmpty().trim())
            if (homeScore == null || awayScore == null || homeScore < 0 || awayScore < 0) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.RESULT_INVALID, "нет/невалиден финальный счёт события $eventId", season = season)
                return@parseFile
            }
            val resultRaw = row["result"].orEmpty().trim()
            val expectedResult = when {
                homeScore > awayScore -> "home"
                homeScore < awayScore -> "away"
                else -> null
            }
            if (expectedResult == null || resultRaw != expectedResult) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.RESULT_INCONSISTENT, "result '$resultRaw' не совпадает со счётом $homeScore:$awayScore", season = season)
                return@parseFile
            }
            val shootout = parseBoolean(row["shootout"].orEmpty().trim())
            if (shootout == null) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.INVALID_ROW, "невалидный shootout у события $eventId", season = season)
                return@parseFile
            }
            if (shootout) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.SHOOTOUT_UNSUPPORTED, "shootout=true не поддерживается баскетбольным срезом", season = season)
                return@parseFile
            }
            val overtime = parseBoolean(row["overtime"].orEmpty().trim())
            if (overtime == null) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.INVALID_ROW, "невалидный overtime у события $eventId", season = season)
                return@parseFile
            }
            // regulation-счёт читается как необязательный и не используется для FT-расчёта
            listOf("home_score_regulation", "away_score_regulation").forEach { column ->
                val raw = row[column].orEmpty().trim()
                if (raw.isNotEmpty() && (parseIntOrNull(raw) == null || parseIntOrNull(raw)!! < 0)) {
                    quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.RESULT_INVALID, "невалидный $column у события $eventId", season = season)
                    return@parseFile
                }
            }
            val eventResolution = catalog.resolveEvent(eventId, season, date, homeRaw, awayRaw)
            if (eventResolution is BasketballEventResolution.Unresolved) {
                quarantines += BasketballQuarantine("events.csv", line, BasketballQuarantineReason.IDENTITY_UNRESOLVED, eventResolution.reason, season = season)
                return@parseFile
            }
            val resolved = eventResolution as BasketballEventResolution.Resolved
            val fixture = BasketballFixture(
                fixtureId = resolved.fixtureId,
                eventId = eventId,
                season = season,
                league = "NBA",
                date = date,
                homeTeamId = resolved.homeTeamId,
                awayTeamId = resolved.awayTeamId,
                kickoff = kickoff,
            )
            val result = BasketballResult(
                fixtureId = resolved.fixtureId,
                status = ResultStatus.FINISHED,
                homeScore = homeScore,
                awayScore = awayScore,
                overtime = overtime,
                shootout = false,
            )
            events += fixture
            results[fixture.fixtureId] = result
            parsedEvents[eventId] = ParsedEvent(fixture, result, homeScore, awayScore, expectedResult, homeRaw, awayRaw)
        }

        val quotes = mutableListOf<BasketballQuote>()
        val seenOddsKeys = HashSet<String>()
        val bookmakers = sortedSetOf<String>()
        parseFile(closingOddsCsv, "closing_odds.csv", ODDS_COLUMNS) { line, row ->
            if (!isNbaRow(row)) {
                filtered++
                return@parseFile
            }
            val eventId = row["event_id"].orEmpty().trim()
            val bookmakerRaw = row["bookmaker"].orEmpty().trim()
            if (bookmakerRaw.isNotEmpty()) bookmakers += bookmakerRaw
            val season = row["season"].orEmpty().trim()
            val marketType = marketTypeOrNull(row["market"].orEmpty().trim())
            fun quarantine(reason: BasketballQuarantineReason, detail: String) {
                quarantines += BasketballQuarantine(
                    sourceFile = "closing_odds.csv",
                    lineNumber = line,
                    reason = reason,
                    detail = detail,
                    season = parsedEvents[eventId]?.fixture?.season ?: season,
                    market = marketType,
                )
            }
            if (eventId.isEmpty()) {
                quarantine(BasketballQuarantineReason.INVALID_ROW, "пустой event_id")
                return@parseFile
            }
            val parsedEvent = parsedEvents[eventId]
            if (parsedEvent == null) {
                quarantine(BasketballQuarantineReason.UNKNOWN_EVENT, "событие $eventId отсутствует/не прошло валидацию")
                return@parseFile
            }
            if (bookmakerRaw.isEmpty()) {
                quarantine(BasketballQuarantineReason.INVALID_ROW, "пустой bookmaker")
                return@parseFile
            }
            val oddsKey = "$eventId|$bookmakerRaw|${row["market"].orEmpty().trim()}"
            if (!seenOddsKeys.add(oddsKey)) {
                quarantine(BasketballQuarantineReason.DUPLICATE_KEY, "дубликат ключа $oddsKey")
                return@parseFile
            }
            val kickoffRaw = row["kickoff_utc"].orEmpty().trim()
            val rowKickoff = runCatching { Instant.parse(kickoffRaw) }.getOrNull()
            if (rowKickoff == null || rowKickoff != parsedEvent.fixture.kickoff) {
                quarantine(BasketballQuarantineReason.RESULT_INCONSISTENT, "kickoff_utc не совпадает с events.csv у события $eventId")
                return@parseFile
            }
            val rowHome = parseIntOrNull(row["home_score"].orEmpty().trim())
            val rowAway = parseIntOrNull(row["away_score"].orEmpty().trim())
            val rowResult = row["result"].orEmpty().trim()
            if (rowHome != parsedEvent.homeScore || rowAway != parsedEvent.awayScore || rowResult != parsedEvent.resultRaw) {
                quarantine(BasketballQuarantineReason.RESULT_INCONSISTENT, "счёт/результат не совпадает с events.csv у события $eventId")
                return@parseFile
            }
            val marketRaw = row["market"].orEmpty().trim()
            if (marketType == null) {
                quarantine(BasketballQuarantineReason.INVALID_ROW, "неизвестный рынок '$marketRaw'")
                return@parseFile
            }
            val lineRaw = row["line"].orEmpty().trim()
            val key = when (marketType) {
                BasketballMarketType.ML -> {
                    if (lineRaw.isNotEmpty()) {
                        quarantine(BasketballQuarantineReason.UNEXPECTED_SELECTION, "ML не должен иметь line")
                        return@parseFile
                    }
                    BasketballMarketKey(BasketballMarketType.ML, Period.FT, null)
                }

                BasketballMarketType.SPREAD, BasketballMarketType.TOTALS -> {
                    if (lineRaw.isEmpty()) {
                        quarantine(BasketballQuarantineReason.UNSUPPORTED_LINE, "пустая линия $marketType")
                        return@parseFile
                    }
                    val line = runCatching { BigDecimal(lineRaw) }.getOrNull()
                    if (line == null || !BasketballMarketKey.isIntegerOrHalf(line)) {
                        quarantine(BasketballQuarantineReason.UNSUPPORTED_LINE, "линия '$lineRaw' не целая/.5")
                        return@parseFile
                    }
                    runCatching { BasketballMarketKey(marketType, Period.FT, line) }.getOrElse {
                        quarantine(BasketballQuarantineReason.UNSUPPORTED_LINE, "невалидная линия '$lineRaw'")
                        return@parseFile
                    }
                }
            }
            fun price(column: String): String = row[column].orEmpty().trim()
            val oddsBySelection: Map<Selection, BigDecimal> = when (marketType) {
                BasketballMarketType.ML, BasketballMarketType.SPREAD -> {
                    if (price("price_over").isNotEmpty() || price("price_under").isNotEmpty() || price("price_draw").isNotEmpty()) {
                        quarantine(BasketballQuarantineReason.UNEXPECTED_SELECTION, "лишняя ценовая колонка для $marketType")
                        return@parseFile
                    }
                    val homeText = price("price_home")
                    val awayText = price("price_away")
                    if (homeText.isEmpty() || awayText.isEmpty()) {
                        quarantine(BasketballQuarantineReason.INCOMPLETE_TWO_WAY_QUOTE, "неполная 2-way котировка $marketType")
                        return@parseFile
                    }
                    val home = parseOdds(homeText)
                    val away = parseOdds(awayText)
                    if (home == null || away == null) {
                        quarantine(BasketballQuarantineReason.INVALID_ODDS, "коэффициент не число у $marketType")
                        return@parseFile
                    }
                    if (home <= BigDecimal.ONE || away <= BigDecimal.ONE) {
                        quarantine(BasketballQuarantineReason.ODDS_OUT_OF_RANGE, "коэффициент ≤ 1.0 у $marketType")
                        return@parseFile
                    }
                    mapOf(Selection.HOME to home, Selection.AWAY to away)
                }

                BasketballMarketType.TOTALS -> {
                    if (price("price_home").isNotEmpty() || price("price_away").isNotEmpty() || price("price_draw").isNotEmpty()) {
                        quarantine(BasketballQuarantineReason.UNEXPECTED_SELECTION, "лишняя ценовая колонка для TOTALS")
                        return@parseFile
                    }
                    val overText = price("price_over")
                    val underText = price("price_under")
                    if (overText.isEmpty() || underText.isEmpty()) {
                        quarantine(BasketballQuarantineReason.INCOMPLETE_TWO_WAY_QUOTE, "неполная 2-way котировка TOTALS")
                        return@parseFile
                    }
                    val over = parseOdds(overText)
                    val under = parseOdds(underText)
                    if (over == null || under == null) {
                        quarantine(BasketballQuarantineReason.INVALID_ODDS, "коэффициент не число у TOTALS")
                        return@parseFile
                    }
                    if (over <= BigDecimal.ONE || under <= BigDecimal.ONE) {
                        quarantine(BasketballQuarantineReason.ODDS_OUT_OF_RANGE, "коэффициент ≤ 1.0 у TOTALS")
                        return@parseFile
                    }
                    mapOf(Selection.OVER to over, Selection.UNDER to under)
                }
            }
            val overround = oddsBySelection.values.sumOf { 1.0 / it.toDouble() }
            if (overround < 1.0 - 1e-9 || overround > 1.25 + 1e-9) {
                quarantine(BasketballQuarantineReason.OVERROUND_IMPLAUSIBLE, "overround=$overround вне 1.0–1.25")
                return@parseFile
            }
            val kickoff = parsedEvent.fixture.kickoff
            oddsBySelection.forEach { (selection, odds) ->
                quotes += BasketballQuote(
                    bookmakerId = BookmakerId(bookmakerRaw),
                    fixtureId = parsedEvent.fixture.fixtureId,
                    market = key,
                    selection = selection,
                    snapshot = Snapshot.CLOSING,
                    odds = odds,
                    kickoff = kickoff,
                    asOf = kickoff,
                    asOfKnown = true,
                    clvEligible = false,
                )
            }
        }

        val eligibleGroups = quotes.groupBy { it.fixtureId to it.market }
            .filter { (_, groupQuotes) ->
                val market = groupQuotes.first().market
                val bookmakersWithComplete = groupQuotes.groupBy { it.bookmakerId }
                    .count { (_, byBook) -> byBook.map { it.selection }.toSet() == market.selections }
                bookmakersWithComplete >= 3
            }.keys
        val finalQuotes = quotes.map { quote ->
            quote.copy(clvEligible = (quote.fixtureId to quote.market) in eligibleGroups)
        }.sortedWith(
            compareBy(
                { it.fixtureId.value },
                { it.market.type.ordinal },
                { it.market.line ?: BigDecimal.ZERO },
                { it.bookmakerId.value },
                { it.selection.ordinal },
            ),
        )

        return BasketballFeedLoadResult(
            fixtures = events.sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value })),
            quotes = finalQuotes,
            results = results,
            quarantines = quarantines,
            bookmakers = bookmakers.map { BookmakerId(it) }.toSet(),
            seasons = events.map { it.season }.distinct().sorted(),
            filteredRows = filtered,
            parserVersion = parserVersion,
            provenance = provenance,
        )
    }

    private data class ParsedEvent(
        val fixture: BasketballFixture,
        val result: BasketballResult,
        val homeScore: Int,
        val awayScore: Int,
        val resultRaw: String,
        val homeRaw: String,
        val awayRaw: String,
    )

    private fun parseFile(
        bytes: ByteArray,
        fileName: String,
        expectedColumns: List<String>,
        onRow: (Int, Map<String, String>) -> Unit,
    ) {
        val text = String(bytes, StandardCharsets.UTF_8)
        if (text.startsWith("﻿")) {
            // BOM не является частью имени первой колонки
            parseText(text.removePrefix("﻿"), fileName, expectedColumns, onRow)
        } else {
            parseText(text, fileName, expectedColumns, onRow)
        }
    }

    private fun parseText(
        text: String,
        fileName: String,
        expectedColumns: List<String>,
        onRow: (Int, Map<String, String>) -> Unit,
    ) {
        val format = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(true).build()
        CSVParser.parse(StringReader(text), format).use { parser ->
            val iterator = parser.iterator()
            if (!iterator.hasNext()) {
                throw BasketballArchiveSchemaException("$fileName: пустой файл, ожидался заголовок")
            }
            val headerRecord = iterator.next()
            val header = headerRecord.toList().map { it.trim() }
            if (header.size != header.distinct().size) {
                throw BasketballArchiveSchemaException("$fileName: дубликаты колонок в заголовке: $header")
            }
            if (header.toSet() != expectedColumns.toSet() || header.size != expectedColumns.size) {
                val missing = expectedColumns - header.toSet()
                val extra = header.toSet() - expectedColumns.toSet()
                throw BasketballArchiveSchemaException(
                    "$fileName: схема не соответствует data dictionary; missing=$missing, extra=$extra",
                )
            }
            var line = 1
            for (record in iterator) {
                line++
                if (record.size() != header.size) {
                    // Некорректная строка не должна ронять разбор: передаём пустые поля + отметку
                    val row = header.associateWith { "" }
                    onRow(line, row)
                    continue
                }
                val row = LinkedHashMap<String, String>(header.size)
                header.forEachIndexed { index, column -> row[column] = record.get(index).trim() }
                onRow(line, row)
            }
        }
    }

    private fun isNbaRow(row: Map<String, String>): Boolean =
        row["sport"].orEmpty().trim() == "Basketball" &&
            row["league"].orEmpty().trim() == "NBA" &&
            row["league_slug"].orEmpty().trim() == "usa-nba" &&
            row["season"].orEmpty().trim() == targetSeason

    private fun marketTypeOrNull(raw: String): BasketballMarketType? = when (raw) {
        "ML" -> BasketballMarketType.ML
        "Spread" -> BasketballMarketType.SPREAD
        "Totals" -> BasketballMarketType.TOTALS
        else -> null
    }

    private fun parseIntOrNull(raw: String): Int? =
        if (raw.isEmpty()) null else raw.toIntOrNull()

    private fun parseBoolean(raw: String): Boolean? = when (raw.lowercase()) {
        "true" -> true
        "false" -> false
        else -> null
    }

    private fun parseOdds(raw: String): BigDecimal? =
        runCatching { BigDecimal(raw) }.getOrNull()

    companion object {
        const val PARSER_VERSION = "basketball-odds-api-v1"
        const val TARGET_SEASON = "2025-26"
        private val NBA_DATE_ZONE: ZoneId = ZoneId.of("America/New_York")

        val EVENTS_COLUMNS = listOf(
            "event_id", "sport", "league", "league_slug", "season", "kickoff_utc",
            "home_team", "away_team", "home_score", "away_score",
            "home_score_regulation", "away_score_regulation", "overtime", "shootout", "result",
        )
        val ODDS_COLUMNS = listOf(
            "event_id", "sport", "league", "league_slug", "season", "kickoff_utc",
            "home_team", "away_team", "home_score", "away_score", "result",
            "bookmaker", "market", "line", "price_home", "price_draw", "price_away",
            "price_over", "price_under",
        )
    }
}
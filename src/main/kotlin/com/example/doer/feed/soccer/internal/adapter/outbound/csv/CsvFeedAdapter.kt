package com.example.doer.feed.soccer.internal.adapter.outbound.csv

import com.example.doer.feed.soccer.internal.configuration.FeedProperties
import com.example.doer.feed.QuarantineReason
import com.example.doer.feed.soccer.internal.domain.SchemaVariant
import com.example.doer.feed.soccer.internal.domain.SourceFile
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import com.example.doer.shared.soccer.selections
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVParser
import org.apache.commons.csv.CSVRecord
import java.io.StringReader
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Котировка до разрешения идентичности события через CAP-CATALOG. */
data class QuoteSeed(
    val bookmakerId: BookmakerId,
    val market: Market,
    val selection: Selection,
    val snapshot: Snapshot,
    val odds: BigDecimal,
    val asOf: Instant,
    val asOfKnown: Boolean,
    val lookbackHoursApplied: Int?,
    val clvEligible: Boolean,
)

data class RawResult(
    val status: ResultStatus,
    val goalsHome: Int? = null,
    val goalsAway: Int? = null,
)

/** Строка файла, прошедшая разбор схемы и валидацию значений (до резолва CATALOG). */
data class ParsedRow(
    val rowRef: String,
    val leagueCode: String,
    val season: String?,
    val date: LocalDate,
    val kickoff: Instant,
    /** В строке архива отсутствовал `Time`; kickoff взят как 23:59 `Europe/London` (Q-0040). */
    val kickoffTimeMissing: Boolean = false,
    val home: String,
    val away: String,
    val quoteSeeds: List<QuoteSeed>,
    val result: RawResult,
)

sealed interface RowOutcome {
    data class Parsed(val row: ParsedRow) : RowOutcome
    data class Rejected(
        val rowRef: String,
        val reason: QuarantineReason,
        val detail: String?,
    ) : RowOutcome
}

/**
 * CSV-адаптер архива (soccer-data.co.uk): нормализует `BbAv*` → `Avg*` в единый
 * контракт, формирует снимки PREMATCH/CLOSING, результаты и карантин (REQ-FEED-002/003/004/006).
 *
 * Время архива трактуется как локальное время Великобритании (Europe/London); при
 * отсутствии Time используется консервативный конец дня 23:59 — допущение скелета,
 * см. Q-0040. Внутриигровая история не создаётся и не интерполируется.
 */
class CsvFeedAdapter(private val properties: FeedProperties = FeedProperties()) {
    val parserVersion: String get() = properties.parserVersion

    fun detectSchema(bytes: ByteArray): SchemaVariant = SchemaVariants.detect(readHeader(bytes))

    fun parse(
        source: SourceFile,
        bytes: ByteArray,
        lookbackHours: Int = properties.prematchLookbackHours,
    ): List<RowOutcome> {
        val header = readHeader(bytes)
        val variant = SchemaVariants.detect(header)
        val mapping = ColumnMapping.forVariant(variant, header)
        val format = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setIgnoreEmptyLines(true)
            .setAllowMissingColumnNames(true)
            .build()
        val outcomes = mutableListOf<RowOutcome>()
        CSVParser.parse(StringReader(decode(bytes)), format).use { parser ->
            for (record in parser) {
                val rowRef = "row-${record.recordNumber + 1}"
                if (!record.isConsistent) {
                    outcomes += RowOutcome.Rejected(
                        rowRef,
                        QuarantineReason.MISSING_SELECTION,
                        "нарушена целостность строки: колонок ${record.size()}, ожидалось ${header.size}",
                    )
                    continue
                }
                outcomes += parseRow(record, rowRef, mapping, source, lookbackHours)
            }
        }
        return outcomes
    }

    private fun parseRow(
        record: CSVRecord,
        rowRef: String,
        mapping: ColumnMapping,
        source: SourceFile,
        lookbackHours: Int,
    ): RowOutcome {
        val structure = mapping.structure
        fun raw(column: String?): String? {
            if (column == null || !record.isMapped(column)) return null
            return record.get(column).trim().ifEmpty { null }
        }

        val rawDate = raw(structure.date)
            ?: return rejected(rowRef, QuarantineReason.DATE_UNPARSEABLE, "нет даты")
        val date = parseDate(rawDate)
            ?: return rejected(rowRef, QuarantineReason.DATE_UNPARSEABLE, "дата '$rawDate' не разобрана")
        val rawTime = raw(structure.time)
        val kickoffTimeMissing = rawTime == null
        val time = if (rawTime == null) {
            LocalTime.of(23, 59) // консервативный конец дня, Q-0040
        } else {
            parseTime(rawTime)
                ?: return rejected(rowRef, QuarantineReason.DATE_UNPARSEABLE, "время '$rawTime' не разобрано")
        }
        val kickoff = ZonedDateTime.of(date, time, ARCHIVE_ZONE).toInstant()
        val home = raw(structure.home)
            ?: return rejected(rowRef, QuarantineReason.IDENTITY_UNRESOLVED, "нет HomeTeam")
        val away = raw(structure.away)
            ?: return rejected(rowRef, QuarantineReason.IDENTITY_UNRESOLVED, "нет AwayTeam")
        val leagueCode = raw(structure.league) ?: source.leagueCode
            ?: return rejected(rowRef, QuarantineReason.IDENTITY_UNRESOLVED, "нет кода лиги")

        val acceptedGroups = mutableListOf<AcceptedGroup>()
        for (group in mapping.quotes) {
            val values = group.selections.mapValues { (_, column) -> raw(column) }
            val present = values.values.count { it != null }
            if (present == 0 && !group.required) continue
            if (present < values.size) {
                val missing = values.filterValues { it == null }.keys
                return rejected(
                    rowRef,
                    QuarantineReason.MISSING_SELECTION,
                    "неполный набор исходов ${group.market}/${group.snapshot}/${group.bookmakerId.value}: нет $missing",
                )
            }
            val odds = LinkedHashMap<Selection, BigDecimal>()
            for ((selection, text) in values) {
                val parsed = text?.toBigDecimalOrNull()
                    ?: return rejected(
                        rowRef,
                        QuarantineReason.ODDS_OUT_OF_RANGE,
                        "коэффициент не число: ${group.market}/${group.snapshot}/${group.bookmakerId.value}/$selection='$text'",
                    )
                if (parsed <= BigDecimal.ONE) {
                    return rejected(
                        rowRef,
                        QuarantineReason.ODDS_OUT_OF_RANGE,
                        "коэффициент ≤ 1.0: ${group.market}/${group.snapshot}/${group.bookmakerId.value}/$selection=$parsed",
                    )
                }
                odds[selection] = parsed
            }
            val overround = odds.values.fold(BigDecimal.ZERO) { acc, value ->
                acc + BigDecimal.ONE.divide(value, 10, RoundingMode.HALF_UP)
            }
            if (overround < BigDecimal.ONE || overround > MAX_OVERROUND) {
                return rejected(
                    rowRef,
                    QuarantineReason.OVERROUND_IMPLAUSIBLE,
                    "overround $overround вне 1.0–1.25: ${group.market}/${group.snapshot}/${group.bookmakerId.value}",
                )
            }
            acceptedGroups += AcceptedGroup(group, odds)
        }

        // CLV-пригодность — по рынку, а не по матчу целиком: эталон есть только для
        // рынка с полным набором закрывающих котировок Pinnacle (REQ-VALIDATE-006).
        val clvEligibleMarkets = acceptedGroups
            .filter { accepted ->
                accepted.group.bookmakerId == PINNACLE &&
                    accepted.group.snapshot == Snapshot.CLOSING &&
                    accepted.odds.keys == accepted.group.market.selections
            }
            .map { it.group.market }
            .toSet()
        val seeds = acceptedGroups.flatMap { accepted ->
            val group = accepted.group
            val asOf = when (group.snapshot) {
                Snapshot.PREMATCH -> kickoff.minusSeconds(lookbackHours.toLong() * 3600L)
                Snapshot.CLOSING -> kickoff
            }
            val asOfKnown = group.snapshot == Snapshot.CLOSING
            val appliedLookback = if (group.snapshot == Snapshot.PREMATCH) lookbackHours else null
            val clvEligible = group.market in clvEligibleMarkets
            accepted.odds.map { (selection, odds) ->
                QuoteSeed(
                    bookmakerId = group.bookmakerId,
                    market = group.market,
                    selection = selection,
                    snapshot = group.snapshot,
                    odds = odds,
                    asOf = asOf,
                    asOfKnown = asOfKnown,
                    lookbackHoursApplied = appliedLookback,
                    clvEligible = clvEligible,
                )
            }
        }

        val result = parseResult(structure) { column -> raw(column) }
        return RowOutcome.Parsed(
            ParsedRow(
                rowRef = rowRef,
                leagueCode = leagueCode,
                season = source.season,
                date = date,
                kickoff = kickoff,
                kickoffTimeMissing = kickoffTimeMissing,
                home = home,
                away = away,
                quoteSeeds = seeds,
                result = result,
            ),
        )
    }

    private fun parseResult(
        structure: StructuralColumns,
        raw: (String?) -> String?,
    ): RawResult {
        val ftr = raw(structure.result)?.uppercase(Locale.ROOT)
        val homeGoals = raw(structure.homeGoals)?.toIntOrNull()
        val awayGoals = raw(structure.awayGoals)?.toIntOrNull()
        return when {
            ftr == "V" -> RawResult(ResultStatus.VOID)
            homeGoals != null && awayGoals != null && homeGoals >= 0 && awayGoals >= 0 ->
                RawResult(ResultStatus.FINISHED, homeGoals, awayGoals)
            else -> RawResult(ResultStatus.PENDING)
        }
    }

    private fun readHeader(bytes: ByteArray): List<String> {
        val text = decode(bytes)
        CSVParser.parse(StringReader(text), CSVFormat.DEFAULT).use { parser ->
            val iterator = parser.iterator()
            if (!iterator.hasNext()) {
                throw UnknownSchemaException(emptyList(), SchemaVariants.required, "нераспознанная схема: пустой файл")
            }
            return iterator.next().toList().map { it.trim().removePrefix("\uFEFF") }
        }
    }

    private fun decode(bytes: ByteArray): String =
        String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")

    private fun parseDate(text: String): LocalDate? {
        for (formatter in DATE_FORMATS) {
            try {
                return LocalDate.parse(text, formatter)
            } catch (_: Exception) {
                // пробуем следующий формат
            }
        }
        return null
    }

    private fun parseTime(text: String): LocalTime? = try {
        LocalTime.parse(text, TIME_FORMAT)
    } catch (_: Exception) {
        null
    }

    private fun rejected(rowRef: String, reason: QuarantineReason, detail: String): RowOutcome.Rejected =
        RowOutcome.Rejected(rowRef, reason, detail)

    private data class AcceptedGroup(
        val group: QuoteColumns,
        val odds: Map<Selection, BigDecimal>,
    )

    companion object {
        private val ARCHIVE_ZONE: ZoneId = ZoneId.of("Europe/London")
        private val MAX_OVERROUND = BigDecimal("1.25")
        private val PINNACLE = BookmakerId("PINNACLE")

        private val DATE_FORMATS = listOf(
            DateTimeFormatter.ofPattern("d/M/yy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d/M/yyyy", Locale.ENGLISH),
            DateTimeFormatter.ISO_LOCAL_DATE,
        )
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm", Locale.ENGLISH)
    }
}

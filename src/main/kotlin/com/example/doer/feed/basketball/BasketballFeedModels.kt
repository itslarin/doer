package com.example.doer.feed.basketball

import com.example.doer.catalog.basketball.BasketballCatalog
import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.shared.basketball.BasketballResult
import com.example.doer.shared.basketball.Period
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.TeamId
import com.example.doer.shared.basketball.BasketballQuote
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** Провенанс и лицензия датасета (`REQ-FEED-013`, CC BY 4.0). */
data class DatasetProvenance(
    val name: String,
    val version: String,
    val sourceUrl: String,
    val license: String,
    val attribution: String,
) {
    init {
        require(name.isNotBlank()) { "name датасета не может быть пустым" }
        require(version.isNotBlank()) { "version датасета не может быть пустой" }
        require(sourceUrl.isNotBlank()) { "sourceUrl не может быть пустым" }
        require(license.isNotBlank()) { "license не может быть пустой" }
        require(attribution.isNotBlank()) { "attribution не может быть пустой" }
    }

    companion object {
        const val ODDS_API_IO_ATTRIBUTION =
            "Closing odds data from Odds-API.io (https://odds-api.io/historical-odds-api), licensed under CC BY 4.0."
        const val ODDS_API_IO_SOURCE_URL =
            "https://huggingface.co/datasets/odds-api-io/historical-closing-odds-sample"

        val ODDS_API_IO_2025_26 = DatasetProvenance(
            name = "Odds-API.io Historical Closing Odds Sample 2025-26",
            version = "1.1.0",
            sourceUrl = ODDS_API_IO_SOURCE_URL,
            license = "CC BY 4.0",
            attribution = ODDS_API_IO_ATTRIBUTION,
        )
    }
}

data class BasketballFixture(
    val fixtureId: FixtureId,
    val eventId: String,
    val season: String,
    val league: String,
    val date: LocalDate,
    val homeTeamId: TeamId,
    val awayTeamId: TeamId,
    val kickoff: Instant,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(eventId.isNotBlank()) { "eventId не может быть пустым" }
        require(season.isNotBlank()) { "season не может быть пустым" }
        require(league.isNotBlank()) { "league не может быть пустым" }
        require(homeTeamId != awayTeamId) { "команды события должны различаться" }
    }
}

enum class BasketballQuarantineReason {
    INVALID_ROW,
    INVALID_ODDS,
    ODDS_OUT_OF_RANGE,
    OVERROUND_IMPLAUSIBLE,
    INCOMPLETE_TWO_WAY_QUOTE,
    UNEXPECTED_SELECTION,
    UNSUPPORTED_LINE,
    SHOOTOUT_UNSUPPORTED,
    RESULT_INVALID,
    RESULT_INCONSISTENT,
    DUPLICATE_KEY,
    IDENTITY_UNRESOLVED,
    UNKNOWN_EVENT,
}

data class BasketballQuarantine(
    val sourceFile: String,
    val lineNumber: Int?,
    val reason: BasketballQuarantineReason,
    val detail: String,
    val season: String? = null,
    val market: BasketballMarketType? = null,
) {
    init {
        require(sourceFile.isNotBlank()) { "sourceFile не может быть пустым" }
        require(detail.isNotBlank()) { "detail карантина не может быть пустым" }
    }
}

data class BasketballFeedLoadResult(
    val fixtures: List<BasketballFixture>,
    val quotes: List<BasketballQuote>,
    val results: Map<FixtureId, BasketballResult>,
    val quarantines: List<BasketballQuarantine>,
    val bookmakers: Set<BookmakerId>,
    val seasons: List<String>,
    val filteredRows: Int,
    val parserVersion: String,
    val provenance: DatasetProvenance,
)

/**
 * Point-in-time доступ к нормализованному баскетбольному архиву
 * (`REQ-FEED-014`, `REQ-FEED-015`):
 * закрывающие котировки видны только при `asOf <= T`; результат раскрывается не
 * раньше `kickoff + settlement_offset_hours`. Счёт/результат из `closing_odds`
 * не попадают в котировки и не просвечивают через `quotes()`.
 */
class BasketballFeedStore(private val loaded: BasketballFeedLoadResult) {
    private val fixturesById = loaded.fixtures.associateBy { it.fixtureId }
    private val quotesByFixture = loaded.quotes.groupBy { it.fixtureId }

    fun loadResult(): BasketballFeedLoadResult = loaded

    fun fixtures(seasons: Set<String>? = null): List<BasketballFixture> =
        loaded.fixtures.filter { seasons == null || it.season in seasons }
            .sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value }))

    fun fixtureIds(seasons: List<String>): List<FixtureId> =
        fixtures(seasons.toSet()).map { it.fixtureId }

    fun fixture(fixtureId: FixtureId): BasketballFixture? = fixturesById[fixtureId]

    fun kickoff(fixtureId: FixtureId): Instant? = fixturesById[fixtureId]?.kickoff

    fun season(fixtureId: FixtureId): String? = fixturesById[fixtureId]?.season

    fun league(fixtureId: FixtureId): String? = fixturesById[fixtureId]?.league

    fun allQuotes(): List<BasketballQuote> = loaded.quotes

    /** PIT: котировки с `asOf <= T`; до kickoff закрытия нет, интерполяции нет. */
    fun quotes(fixtureId: FixtureId, asOf: Instant): List<BasketballQuote> =
        quotesByFixture[fixtureId].orEmpty()
            .filter { !it.asOf.isAfter(asOf) }
            .sortedWith(compareBy({ it.bookmakerId.value }, { it.market.type.ordinal }, { it.market.line ?: BigDecimal.ZERO }, { it.selection.ordinal }))

    /**
     * PIT результата: до `kickoff + settlementOffsetHours` возвращает `null`
     * (ожидание, не выигрыш/проигрыш); offset задаётся явно вызывающим.
     */
    fun result(fixtureId: FixtureId, asOf: Instant, settlementOffsetHours: Int): BasketballResult? {
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
        val fixture = fixturesById[fixtureId] ?: return null
        val revealAt = fixture.kickoff.plusSeconds(settlementOffsetHours.toLong() * 3600L)
        if (asOf.isBefore(revealAt)) return null
        return loaded.results[fixtureId]
    }

    /** Результат без PIT-фильтра — только для сверки/отчётов, не для replay-расчёта. */
    fun storedResult(fixtureId: FixtureId): BasketballResult? = loaded.results[fixtureId]

    companion object {
        fun from(loaded: BasketballFeedLoadResult): BasketballFeedStore = BasketballFeedStore(loaded)
    }
}

package com.example.doer.feed.soccer.internal.adapter.outbound.parquet

import com.example.doer.feed.LineHistoryQuery
import com.example.doer.feed.LineMarket
import com.example.doer.feed.LineQuery
import com.example.doer.feed.MarketLine
import com.example.doer.feed.MarketLineBatchSource
import com.example.doer.feed.MarketLinePort
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.Duration
import java.time.Instant
import java.util.Locale

/**
 * Исторический Parquet-адаптер `MarketLinePort` для `data/archive-movement/`
 * (ADR-0041, закрывает контрактную часть `Q-0045`).
 *
 * Читает обе части архива — срез в корне и `rest/`, если каталог существует;
 * поддерживает 1X2 (`odds_1x2.parquet`), азиатский гандикап (`odds_ah.parquet`)
 * и тотал (`odds_ou.parquet`). Нового хранилища нет: адаптер читает Parquet
 * через DuckDB JDBC по запросу.
 *
 * `FixtureId.value` — числовой `match_id` архива (архивный адаптер пока не
 * маппит его через `CAP-CATALOG`; будущий API-адаптер будет резолвить событие
 * каталогом до вызова порта). `at` тика = `ts_utc` — время исполнимой линии;
 * отдельного `observedAt` нет. `suspended != 0` и неполные/невалидные
 * коэффициенты отбрасываются; тики после `asOf`/`to` не возвращаются,
 * значения не интерполируются.
 */
class ParquetMarketLineAdapter(
    private val archiveRoot: Path = Path.of("data", "archive-movement"),
) : MarketLinePort, MarketLineBatchSource {

    init {
        require(Files.isDirectory(archiveRoot)) {
            "каталог архива движения линий не найден: $archiveRoot"
        }
    }

    override fun latest(query: LineQuery): List<MarketLine> {
        val candidates = readTicks(query.fixtureId, query.market)
            .filter { it.matches(query.bookmakerId, query.line) }
            .filter { !it.at.isAfter(query.asOf) }
            .filter { tick ->
                val maxAge = query.maxAge ?: return@filter true
                val age = Duration.between(tick.at, query.asOf)
                !age.isNegative && age <= maxAge
            }
        return candidates
            .groupBy { it.bookmakerId }
            .map { (_, ticks) ->
                val last = ticks.maxWithOrNull(compareBy<Tick>({ it.at }, { it.seq }))
                    ?: error("пустая группа тиков")
                last.toMarketLine(query.fixtureId, query.market)
            }
            .sortedBy { it.bookmakerId.value }
    }

    override fun history(query: LineHistoryQuery): List<MarketLine> =
        readTicks(query.fixtureId, query.market)
            .filter { it.matches(query.bookmakerId, query.line) }
            .filter { !it.at.isBefore(query.from) && !it.at.isAfter(query.to) }
            .sortedWith(compareBy<Tick>({ it.at }, { it.seq }, { it.bookmakerId.value }))
            .map { it.toMarketLine(query.fixtureId, query.market) }

    override fun historyBatch(
        fixtureIds: Collection<FixtureId>,
        market: LineMarket,
        from: Instant,
        to: Instant,
        line: BigDecimal?,
    ): Map<FixtureId, List<MarketLine>> {
        require(!to.isBefore(from)) { "to не может быть раньше from" }
        require(market != LineMarket.X1X2 || line == null) { "для X1X2 фильтр line не задаётся" }
        val matchIds = fixtureIds.mapNotNull { it.value.toLongOrNull() }.distinct()
        if (matchIds.isEmpty()) return emptyMap()
        val files = parquetFiles(market)
        if (files.isEmpty()) return emptyMap()
        val source = parquetSource(files)
        val sqlPrefix = when (market) {
            LineMarket.X1X2 ->
                "SELECT match_id, bookmaker, ts_utc, seq, home, draw, away"

            LineMarket.AH ->
                "SELECT match_id, bookmaker, ts_utc, seq, line, home_odds, away_odds, suspended"

            LineMarket.OU ->
                "SELECT match_id, bookmaker, ts_utc, seq, line, over_odds, under_odds, suspended"
        }
        val ticksByFixture = HashMap<FixtureId, MutableList<Tick>>()
        connection().use { connection ->
            for (chunk in matchIds.chunked(BATCH_SIZE)) {
                val placeholders = chunk.joinToString(",") { "?" }
                val sql = "$sqlPrefix FROM $source WHERE match_id IN ($placeholders)"
                connection.prepareStatement(sql).use { statement ->
                    chunk.forEachIndexed { index, matchId -> statement.setLong(index + 1, matchId) }
                    statement.executeQuery().use { rows ->
                        while (rows.next()) {
                            val matchId = rows.getLong("match_id")
                            val tick = parseTick(rows, market) ?: continue
                            if (tick.at.isBefore(from) || tick.at.isAfter(to)) continue
                            if (!tick.matches(null, line)) continue
                            ticksByFixture.getOrPut(FixtureId(matchId.toString())) { mutableListOf() } += tick
                        }
                    }
                }
            }
        }
        return ticksByFixture.mapValues { (fixtureId, ticks) ->
            ticks.sortedWith(compareBy<Tick>({ it.at }, { it.seq }, { it.bookmakerId.value }))
                .map { it.toMarketLine(fixtureId, market) }
        }
    }

    private data class Tick(
        val bookmakerId: BookmakerId,
        val at: Instant,
        val seq: Long,
        val line: BigDecimal?,
        val odds: Map<Selection, BigDecimal>,
    )

    private fun Tick.matches(bookmakerId: BookmakerId?, line: BigDecimal?): Boolean =
        (bookmakerId == null || canonicalBookmaker(bookmakerId.value) == this.bookmakerId.value) &&
            (line == null || this.line != null && this.line.compareTo(line) == 0)

    private fun Tick.toMarketLine(fixtureId: FixtureId, market: LineMarket): MarketLine =
        MarketLine(
            fixtureId = fixtureId,
            bookmakerId = bookmakerId,
            market = market,
            line = line,
            at = at,
            odds = odds,
        )

    private fun readTicks(fixtureId: FixtureId, market: LineMarket): List<Tick> {
        val matchId = fixtureId.value.toLongOrNull() ?: return emptyList()
        val files = parquetFiles(market)
        if (files.isEmpty()) return emptyList()
        val source = parquetSource(files)
        val sql = when (market) {
            LineMarket.X1X2 -> """
                SELECT match_id, bookmaker, ts_utc, seq, home, draw, away
                FROM $source
                WHERE match_id = ?
            """.trimIndent()

            LineMarket.AH -> """
                SELECT match_id, bookmaker, ts_utc, seq, line, home_odds, away_odds, suspended
                FROM $source
                WHERE match_id = ?
            """.trimIndent()

            LineMarket.OU -> """
                SELECT match_id, bookmaker, ts_utc, seq, line, over_odds, under_odds, suspended
                FROM $source
                WHERE match_id = ?
            """.trimIndent()
        }
        return connection().use { connection ->
            connection.prepareStatement(sql).use { statement ->
                statement.setLong(1, matchId)
                statement.executeQuery().use { rows ->
                    val ticks = mutableListOf<Tick>()
                    while (rows.next()) {
                        val tick = parseTick(rows, market) ?: continue
                        ticks += tick
                    }
                    ticks
                }
            }
        }
    }

    private fun parseTick(rows: ResultSet, market: LineMarket): Tick? {
        val rawTime = rows.getString("ts_utc") ?: return null
        val at = runCatching { Instant.parse(rawTime) }.getOrNull() ?: return null
        val rawBookmaker = rows.getString("bookmaker")?.trim().orEmpty()
        if (rawBookmaker.isEmpty()) return null
        val bookmaker = BookmakerId(canonicalBookmaker(rawBookmaker))
        val seq = rows.getLong("seq")
        return when (market) {
            LineMarket.X1X2 -> x1x2Tick(rows, bookmaker, at, seq)
            LineMarket.AH -> ahTick(rows, bookmaker, at, seq)
            LineMarket.OU -> ouTick(rows, bookmaker, at, seq)
        }
    }

    private fun x1x2Tick(
        rows: ResultSet,
        bookmaker: BookmakerId,
        at: Instant,
        seq: Long,
    ): Tick? {
        val home = rows.number("home") ?: return null
        val draw = rows.number("draw") ?: return null
        val away = rows.number("away") ?: return null
        return validOdds(
            mapOf(
                Selection.HOME to home,
                Selection.DRAW to draw,
                Selection.AWAY to away,
            ),
        )?.let { odds ->
            Tick(bookmaker, at, seq, null, odds)
        }
    }

    private fun ahTick(
        rows: ResultSet,
        bookmaker: BookmakerId,
        at: Instant,
        seq: Long,
    ): Tick? {
        if (rows.suspended()) return null
        val line = rows.number("line")?.let(::decimal) ?: return null
        val home = rows.number("home_odds") ?: return null
        val away = rows.number("away_odds") ?: return null
        return validOdds(
            mapOf(
                Selection.HOME to home,
                Selection.AWAY to away,
            ),
        )?.let { odds ->
            Tick(bookmaker, at, seq, line, odds)
        }
    }

    private fun ouTick(
        rows: ResultSet,
        bookmaker: BookmakerId,
        at: Instant,
        seq: Long,
    ): Tick? {
        if (rows.suspended()) return null
        val line = rows.number("line")?.let(::decimal) ?: return null
        val over = rows.number("over_odds") ?: return null
        val under = rows.number("under_odds") ?: return null
        return validOdds(
            mapOf(
                Selection.OVER to over,
                Selection.UNDER to under,
            ),
        )?.let { odds ->
            Tick(bookmaker, at, seq, line, odds)
        }
    }

    private fun validOdds(raw: Map<Selection, Double>): Map<Selection, BigDecimal>? {
        val odds = LinkedHashMap<Selection, BigDecimal>()
        for ((selection, value) in raw) {
            if (!value.isFinite() || value <= 1.0) return null
            odds[selection] = decimal(value)
        }
        return odds
    }

    private fun parquetFiles(market: LineMarket): List<Path> {
        val name = when (market) {
            LineMarket.X1X2 -> "odds_1x2.parquet"
            LineMarket.AH -> "odds_ah.parquet"
            LineMarket.OU -> "odds_ou.parquet"
        }
        return listOf(
            archiveRoot.resolve(name),
            archiveRoot.resolve("rest").resolve(name),
        ).filter { Files.isRegularFile(it) }
    }

    private fun parquetSource(files: List<Path>): String =
        files.joinToString(prefix = "read_parquet([", postfix = "])") { path ->
            "'" + path.toAbsolutePath().normalize().toString()
                .replace('\\', '/')
                .replace("'", "''") + "'"
        }

    private fun connection(): Connection {
        Class.forName("org.duckdb.DuckDBDriver")
        return DriverManager.getConnection("jdbc:duckdb:")
    }

    private fun ResultSet.number(column: String): Double? {
        val value = getObject(column) ?: return null
        return (value as? Number)?.toDouble()
    }

    private fun ResultSet.suspended(): Boolean {
        val value = getObject("suspended") ?: return false
        return (value as? Number)?.toInt() != 0
    }

    private fun decimal(value: Double): BigDecimal = BigDecimal.valueOf(value)

    private fun canonicalBookmaker(raw: String): String = raw.trim().uppercase(Locale.ROOT)

    companion object {
        private const val BATCH_SIZE = 500

        /** Числовой `match_id` архива в `FixtureId` (временная архивная идентичность, ADR-0041). */
        fun fixtureId(matchId: Long): FixtureId = FixtureId(matchId.toString())
    }
}

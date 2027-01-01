package com.example.doer.validate.soccer.internal.adapter.outbound.parquet

import com.example.doer.shared.FixtureId
import com.example.doer.validate.internal.hypothesis.application.LineMatch
import com.example.doer.validate.internal.hypothesis.application.LineMatchSource
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.Instant

/**
 * Источник событий/результатов `data/archive-movement/` для
 * `LineObservationSource` (ADR-0042). Читает `matches.parquet` из корня среза и
 * `rest/` (если есть) через DuckDB JDBC; фильтрует по `dataset.seasons`,
 * `dataset.tournaments` и `dataset.league` (лига = `comp_key`), сортирует по
 * `(kickoff, fixtureId)`. `FixtureId.value` — числовой `match_id` архива.
 */
class ParquetLineMatchSource(
    private val archiveRoot: Path = Path.of("data", "archive-movement"),
) : LineMatchSource {

    init {
        require(Files.isDirectory(archiveRoot)) {
            "каталог архива движения линий не найден: $archiveRoot"
        }
    }

    override fun matches(protocol: HypothesisProtocol): List<LineMatch> {
        val files = listOf(
            archiveRoot.resolve("matches.parquet"),
            archiveRoot.resolve("rest").resolve("matches.parquet"),
        ).filter { Files.isRegularFile(it) }
        if (files.isEmpty()) return emptyList()
        val source = files.joinToString(prefix = "read_parquet([", postfix = "])") { path ->
            "'" + path.toAbsolutePath().normalize().toString()
                .replace('\\', '/')
                .replace("'", "''") + "'"
        }
        val seasons = protocol.dataset.seasons.toSet()
        val tournaments = protocol.dataset.tournaments.toSet()
        val league = protocol.dataset.league
        val sql = """
            SELECT match_id, kickoff_utc, ft_home, ft_away, comp_key, season
            FROM $source
        """.trimIndent()
        val matches = mutableListOf<LineMatch>()
        connection().use { connection ->
            connection.prepareStatement(sql).use { statement ->
                statement.executeQuery().use { rows ->
                    while (rows.next()) {
                        val season = rows.getString("season") ?: continue
                        val compKey = rows.getString("comp_key") ?: continue
                        if (seasons.isNotEmpty() && season !in seasons) continue
                        if (tournaments.isNotEmpty() && compKey !in tournaments) continue
                        if (league != null && compKey != league) continue
                        val kickoffText = rows.getString("kickoff_utc") ?: continue
                        val kickoff = runCatching { Instant.parse(kickoffText) }.getOrNull() ?: continue
                        val fixtureId = FixtureId(rows.getLong("match_id").toString())
                        matches += LineMatch(
                            fixtureId = fixtureId,
                            kickoff = kickoff,
                            season = season,
                            tournament = compKey,
                            league = compKey,
                            homeGoals = rows.number("ft_home")?.toInt(),
                            awayGoals = rows.number("ft_away")?.toInt(),
                        )
                    }
                }
            }
        }
        return matches.sortedWith(compareBy({ it.kickoff }, { it.fixtureId.value }))
    }

    private fun connection(): Connection {
        Class.forName("org.duckdb.DuckDBDriver")
        return DriverManager.getConnection("jdbc:duckdb:")
    }

    private fun ResultSet.number(column: String): Int? {
        val value = getObject(column) ?: return null
        return (value as? Number)?.toInt()
    }
}

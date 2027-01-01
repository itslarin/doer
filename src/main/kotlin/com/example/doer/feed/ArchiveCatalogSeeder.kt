package com.example.doer.feed

import com.example.doer.catalog.CatalogEvent
import com.example.doer.catalog.CatalogNormalizer
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.CatalogResult
import com.example.doer.catalog.CatalogSnapshot
import com.example.doer.catalog.Team
import com.example.doer.feed.adapter.outbound.csv.CsvFeedAdapter
import com.example.doer.feed.adapter.outbound.csv.RowOutcome
import com.example.doer.feed.domain.SourceFile
import com.example.doer.shared.FixtureId
import com.example.doer.shared.TeamId
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** Входной CSV-файл архива для сидера каталога/раннера (`ADR-0030`). */
data class ArchiveCsvFile(
    val name: String,
    val bytes: ByteArray,
    val leagueCode: String? = null,
    val season: String? = null,
    val retrievedAt: Instant = Instant.EPOCH,
    val url: String? = null,
) {
    init {
        require(name.isNotBlank()) { "имя файла не может быть пустым" }
    }
}

data class CatalogSeedResult(
    val seededFixtures: Int,
    val seededTeams: Int,
    val rejectedRows: Int,
    val snapshot: CatalogSnapshot,
)

/**
 * Операционный bootstrap `CAP-CATALOG` для архива (`ADR-0030`): разбирает CSV
 * существующим `CsvFeedAdapter` (идентификационные поля), регистрирует команды
 * и события в `CatalogRegistry` с детерминированными UUID от нормализованного
 * ключа. Повтор идемпотентен; карантин `LoadArchive` не подменяется.
 */
class ArchiveCatalogSeeder(private val adapter: CsvFeedAdapter = CsvFeedAdapter()) {
    fun seed(registry: CatalogRegistry, files: List<ArchiveCsvFile>): CatalogSeedResult {
        val existingEvents = HashMap<String, FixtureId>()
        registry.events().forEach { event ->
            existingEvents[eventKey(event.leagueCode, event.date.toString(), event.homeTeamId, event.awayTeamId)] =
                event.fixtureId
        }
        var seededFixtures = 0
        var seededTeams = 0
        var rejectedRows = 0
        for (file in files) {
            val variant = runCatching { adapter.detectSchema(file.bytes) }.getOrNull()
            if (variant == null) {
                rejectedRows += 1
                continue
            }
            val source = SourceFile(
                fileId = file.name,
                url = file.url ?: "archive://${file.name}",
                sha256 = sha256(file.bytes),
                retrievedAt = file.retrievedAt,
                schemaVariant = variant,
                parserVersion = adapter.parserVersion,
                leagueCode = file.leagueCode,
                season = file.season,
            )
            val outcomes = runCatching { adapter.parse(source, file.bytes) }.getOrNull()
            if (outcomes == null) {
                rejectedRows += 1
                continue
            }
            for (outcome in outcomes) {
                when (outcome) {
                    is RowOutcome.Rejected -> rejectedRows += 1
                    is RowOutcome.Parsed -> {
                        val row = outcome.row
                        val home = ensureTeam(registry, row.home)
                        val away = ensureTeam(registry, row.away)
                        if (home.created) seededTeams += 1
                        if (away.created) seededTeams += 1
                        val key = eventKey(row.leagueCode, row.date.toString(), home.id, away.id)
                        if (existingEvents.containsKey(key)) continue
                        val fixtureId = deterministicFixtureId(key)
                        val event = CatalogEvent(
                            fixtureId = fixtureId,
                            leagueCode = row.leagueCode.trim(),
                            date = row.date,
                            homeTeamId = home.id,
                            awayTeamId = away.id,
                        )
                        when (val result = registry.registerEvent(event)) {
                            is CatalogResult.Ok -> {
                                existingEvents[key] = result.value.fixtureId
                                seededFixtures += 1
                            }
                            is CatalogResult.Rejected -> rejectedRows += 1
                        }
                    }
                }
            }
        }
        return CatalogSeedResult(
            seededFixtures = seededFixtures,
            seededTeams = seededTeams,
            rejectedRows = rejectedRows,
            snapshot = registry.snapshot(),
        )
    }

    private data class EnsuredTeam(val id: TeamId, val created: Boolean)

    private fun ensureTeam(registry: CatalogRegistry, name: String): EnsuredTeam {
        val normalized = CatalogNormalizer.normalize(name)
        val existing = registry.findTeamByNormalizedName(normalized)
        if (existing != null) return EnsuredTeam(existing.teamId, created = false)
        val teamId = TeamId(UUID.nameUUIDFromBytes("team|$normalized".toByteArray(StandardCharsets.UTF_8)).toString())
        return when (val result = registry.registerTeam(Team(teamId, name.trim()))) {
            is CatalogResult.Ok -> EnsuredTeam(result.value.teamId, created = true)
            is CatalogResult.Rejected ->
                error("не удалось зарегистрировать команду «$name»: ${result.code} ${result.detail}")
        }
    }

    private fun eventKey(leagueCode: String, date: String, home: TeamId, away: TeamId): String =
        "${CatalogNormalizer.normalize(leagueCode)}|$date|${home.value}|${away.value}"

    private fun deterministicFixtureId(key: String): FixtureId =
        FixtureId(UUID.nameUUIDFromBytes("fixture|$key".toByteArray(StandardCharsets.UTF_8)).toString())

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

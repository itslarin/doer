package com.example.doer.feed.soccer

import com.example.doer.catalog.CatalogEvent
import com.example.doer.shared.TeamId
import com.example.doer.catalog.CatalogNormalizer
import com.example.doer.shared.FixtureId
import com.example.doer.catalog.CatalogResult
import com.example.doer.shared.Ids

import com.example.doer.feed.soccer.internal.configuration.FeedProperties
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.internal.application.CatalogService
import com.example.doer.catalog.Team
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.CsvFeedAdapter
import com.example.doer.feed.soccer.internal.adapter.outbound.memory.InMemoryFeedStore
import com.example.doer.feed.soccer.internal.adapter.outbound.memory.InMemoryQuarantineSink
import com.example.doer.feed.soccer.internal.adapter.outbound.file.SourceFileStore
import com.example.doer.feed.soccer.internal.application.LoadArchive
import com.example.doer.feed.soccer.internal.domain.SchemaVariant
import com.example.doer.feed.soccer.internal.domain.SourceFile
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate

object FeedTestSupport {
    val T0: Instant = Instant.parse("2026-12-25T10:00:00Z")
    val AFTER_ALL: Instant = Instant.parse("2030-01-01T00:00:00Z")

    fun fixtureBytes(name: String): ByteArray =
        checkNotNull(FeedTestSupport::class.java.getResourceAsStream("/fixtures/$name")) {
            "нет фикстуры $name"
        }.use { it.readAllBytes() }

    fun withBom(bytes: ByteArray): ByteArray =
        byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + bytes

    fun csv(vararg lines: String): ByteArray =
        lines.joinToString("\n", postfix = "\n").toByteArray(StandardCharsets.UTF_8)

    fun source(
        fileId: String = "file-1",
        schemaVariant: SchemaVariant = SchemaVariant.AVG_2019_PLUS,
        season: String? = "2425",
        leagueCode: String? = "E0",
        parserVersion: String = "v1",
    ): SourceFile = SourceFile(
        fileId = fileId,
        url = "https://example.test/E0.csv",
        sha256 = "0".repeat(64),
        retrievedAt = T0,
        schemaVariant = schemaVariant,
        parserVersion = parserVersion,
        leagueCode = leagueCode,
        season = season,
    )

    private fun registerTeam(registry: CatalogRegistry, name: String): TeamId {
        val slug = CatalogNormalizer.normalize(name)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "team" }
        val teamId = TeamId("team-$slug")
        val result = registry.registerTeam(Team(teamId, name.trim()))
        if (result is CatalogResult.Rejected) {
            error("не удалось зарегистрировать команду $name: ${result.code} ${result.detail}")
        }
        return teamId
    }

    fun registerFixture(
        registry: CatalogRegistry,
        leagueCode: String,
        date: LocalDate,
        home: String,
        away: String,
    ): FixtureId {
        val homeId = registerTeam(registry, home)
        val awayId = registerTeam(registry, away)
        val normalizedLeague = CatalogNormalizer.normalize(leagueCode)
        val existing = registry.events().firstOrNull {
            it.sport == "soccer" &&
                CatalogNormalizer.normalizeOptional(it.leagueCode) == normalizedLeague &&
                it.date == date &&
                it.homeTeamId == homeId &&
                it.awayTeamId == awayId
        }
        if (existing != null) return existing.fixtureId
        val event = CatalogEvent(
            fixtureId = FixtureId(Ids.newId().toString()),
            sport = "soccer",
            leagueCode = leagueCode,
            date = date,
            homeTeamId = homeId,
            awayTeamId = awayId,
        )
        return when (val result = registry.registerEvent(event)) {
            is CatalogResult.Ok -> result.value.fixtureId
            is CatalogResult.Rejected ->
                error("не удалось зарегистрировать событие: ${result.code} ${result.detail}")
        }
    }

    fun registerAvgSample(registry: CatalogRegistry) {
        registerFixture(registry, "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")
        registerFixture(registry, "E0", LocalDate.of(2024, 8, 10), "Ipswich", "Liverpool")
        registerFixture(registry, "E0", LocalDate.of(2024, 8, 17), "Arsenal", "Wolves")
    }

    fun registerBbSample(registry: CatalogRegistry) {
        registerFixture(registry, "E0", LocalDate.of(2018, 8, 11), "Arsenal", "Man City")
        registerFixture(registry, "E0", LocalDate.of(2018, 8, 12), "Liverpool", "West Ham")
    }

    class Env(
        val registry: CatalogRegistry,
        val catalog: CatalogService,
        val sourceStore: SourceFileStore,
        val adapter: CsvFeedAdapter,
        val store: InMemoryFeedStore,
        val quarantine: InMemoryQuarantineSink,
        val loader: LoadArchive,
    )

    fun env(tempDir: Path, properties: FeedProperties = FeedProperties()): Env {
        val registry = CatalogRegistry()
        val catalog = CatalogService(registry)
        val sourceStore = SourceFileStore(tempDir)
        val adapter = CsvFeedAdapter(properties)
        val store = InMemoryFeedStore(properties)
        val quarantine = InMemoryQuarantineSink()
        val loader = LoadArchive(catalog, sourceStore, adapter, store, quarantine)
        return Env(registry, catalog, sourceStore, adapter, store, quarantine, loader)
    }
}

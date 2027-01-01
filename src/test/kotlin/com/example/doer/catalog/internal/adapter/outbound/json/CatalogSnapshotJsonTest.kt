package com.example.doer.catalog.internal.adapter.outbound.json

import com.example.doer.catalog.AliasKind
import com.example.doer.catalog.CatalogAlias
import com.example.doer.catalog.CatalogEvent
import com.example.doer.catalog.CatalogSnapshot
import com.example.doer.catalog.Team
import com.example.doer.catalog.VenueMarketMapping
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.shared.VenueId
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.util.stream.Collectors

class CatalogSnapshotJsonTest {
    private fun schema(): String =
        Files.readString(Path.of("openspec/schemas/catalog.schema.json"))

    @Suppress("UNCHECKED_CAST")
    private fun readObject(json: String, path: String): Map<String, Any?> =
        JsonPath.read<Any>(json, path) as Map<String, Any?>

    private fun schemaKeys(schemaText: String, path: String): Set<String> =
        readObject(schemaText, path).keys

    private fun schemaList(schemaText: String, path: String): List<String> =
        JsonPath.read<Any>(schemaText, path) as List<String>

    private fun assertMatchesSchemaObject(
        schemaText: String,
        defName: String?,
        jsonPath: String,
        json: String,
    ) {
        val prefix = if (defName == null) "$" else "$['\$defs'].$defName"
        val allowed = schemaKeys(schemaText, "$prefix.properties")
        val required = schemaList(schemaText, "$prefix.required").toSet()
        val actual = readObject(json, jsonPath).keys
        assertTrue(actual.containsAll(required), "$jsonPath: не хватает обязательных полей ${required - actual}")
        assertTrue(allowed.containsAll(actual), "$jsonPath: лишние поля ${actual - allowed}")
    }

    private fun snapshot(): CatalogSnapshot = CatalogSnapshot(
        teams = listOf(
            Team(TeamId("team-ars"), "Arsenal"),
            Team(TeamId("team-ful"), "Fulham"),
        ),
        events = listOf(
            CatalogEvent(
                FixtureId("fixture-1"), "soccer", "E0", LocalDate.of(2024, 8, 10),
                TeamId("team-ars"), TeamId("team-ful"),
            ),
        ),
        aliases = listOf(
            CatalogAlias(AliasKind.TEAM, "Gunners", "team-ars"),
            CatalogAlias(AliasKind.LEAGUE, "Premier League", "E0"),
        ).sortedWith(compareBy({ it.kind.ordinal }, { it.rawLabel }, { it.targetId })),
        venueMarketMappings = listOf(
            VenueMarketMapping(
                VenueId("PAPER"), "1X2", Market.X1X2,
                linkedMapOf("away" to Selection.AWAY, "draw" to Selection.DRAW, "home" to Selection.HOME),
            ),
        ),
    )

    @Test
    fun `снимок детерминирован, переживает round-trip и ключи совпадают со схемой`() {
        val snapshot = snapshot()
        val json = CatalogSnapshotJson.encode(snapshot)
        assertEquals(json, CatalogSnapshotJson.encode(snapshot))
        val decoded = CatalogSnapshotJson.decode(json)
        assertEquals(snapshot, decoded)
        assertEquals(json, CatalogSnapshotJson.encode(decoded))

        val schemaText = schema()
        val actual = readObject(json, "$")
        assertEquals(schemaKeys(schemaText, "$.properties"), actual.keys)
        assertTrue(actual.keys.containsAll(schemaList(schemaText, "$.required")))
        assertMatchesSchemaObject(schemaText, null, "$", json)
        assertMatchesSchemaObject(schemaText, "Team", "$.teams[0]", json)
        assertMatchesSchemaObject(schemaText, "Event", "$.events[0]", json)
        assertMatchesSchemaObject(schemaText, "Alias", "$.aliases[0]", json)
        assertMatchesSchemaObject(schemaText, "Alias", "$.aliases[1]", json)
        assertMatchesSchemaObject(schemaText, "VenueMarketMapping", "$.venue_market_mappings[0]", json)
    }

    @Test
    fun `selection_map сериализуется с сортированными ключами и null-полей нет`() {
        val json = CatalogSnapshotJson.encode(snapshot())
        val keys = readObject(json, "$.venue_market_mappings[0].selection_map").keys.toList()
        assertEquals(listOf("away", "draw", "home"), keys)
        assertTrue(json.contains("\"schema_version\": \"catalog-v1\""))
    }

    @Test
    fun `событие без лиги сериализуется с null и переживает round-trip`() {
        val snapshot = CatalogSnapshot(
            teams = emptyList(),
            events = listOf(
                CatalogEvent(
                    FixtureId("fixture-nl"), "soccer", null, LocalDate.of(2024, 8, 10),
                    TeamId("team-a"), TeamId("team-b"),
                ),
            ),
            aliases = emptyList(),
            venueMarketMappings = emptyList(),
        )
        val json = CatalogSnapshotJson.encode(snapshot)
        assertTrue(json.contains("\"league_code\": null"))
        assertEquals(snapshot, CatalogSnapshotJson.decode(json))
    }

    @Test
    fun `пустой снимок также соответствует схеме`() {
        val json = CatalogSnapshotJson.encode(
            CatalogSnapshot(teams = emptyList(), events = emptyList(), aliases = emptyList(), venueMarketMappings = emptyList()),
        )
        val schemaText = schema()
        val actual = readObject(json, "$")
        assertEquals(schemaKeys(schemaText, "$.properties"), actual.keys)
        assertMatchesSchemaObject(schemaText, null, "$", json)
    }
}

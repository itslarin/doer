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
import java.time.LocalDate

/**
 * Детерминированный JSON-кодек снимка справочника `catalog-v1` по контракту
 * `openspec/schemas/catalog.schema.json` (`ADR-0029`): массивы отсортированы канонически
 * (teams по teamId, events по fixtureId, aliases по kind/rawLabel/targetId,
 * venueMarketMappings по venueId/venueMarketType), ключи `selection_map`
 * отсортированы. `decode` — обратное преобразование для round-trip.
 */
object CatalogSnapshotJson {
    fun encode(snapshot: CatalogSnapshot): String = render(snapshot.toJson())

    fun decode(json: String): CatalogSnapshot {
        val root = Parser(json).parse().obj()
        return CatalogSnapshot(
            schemaVersion = root.str("schema_version"),
            teams = root.list("teams").map { it.obj().toTeam() },
            events = root.list("events").map { it.obj().toEvent() },
            aliases = root.list("aliases").map { it.obj().toAlias() },
            venueMarketMappings = root.list("venue_market_mappings").map { it.obj().toMapping() },
        )
    }

    private fun CatalogSnapshot.toJson(): Json.Obj = obj(
        "schema_version" to Json.Str(schemaVersion),
        "teams" to Json.Arr(
            teams.sortedBy { it.teamId.value }.map { team ->
                obj(
                    "team_id" to Json.Str(team.teamId.value),
                    "canonical_name" to Json.Str(team.canonicalName),
                )
            },
        ),
        "events" to Json.Arr(
            events.sortedBy { it.fixtureId.value }.map { event ->
                obj(
                    "fixture_id" to Json.Str(event.fixtureId.value),
                    "sport" to Json.Str(event.sport),
                    "league_code" to (event.leagueCode?.let { Json.Str(it) } ?: Json.Null),
                    "date" to Json.Str(event.date.toString()),
                    "home_team_id" to Json.Str(event.homeTeamId.value),
                    "away_team_id" to Json.Str(event.awayTeamId.value),
                )
            },
        ),
        "aliases" to Json.Arr(
            aliases.sortedWith(compareBy({ it.kind.ordinal }, { it.rawLabel }, { it.targetId }))
                .map { alias ->
                    obj(
                        "kind" to Json.Str(alias.kind.name),
                        "raw_label" to Json.Str(alias.rawLabel),
                        "target" to Json.Str(alias.targetId),
                    )
                },
        ),
        "venue_market_mappings" to Json.Arr(
            venueMarketMappings.sortedWith(
                compareBy({ it.venueId.value }, { it.venueMarketType }),
            ).map { mapping ->
                obj(
                    "venue_id" to Json.Str(mapping.venueId.value),
                    "venue_market_type" to Json.Str(mapping.venueMarketType),
                    "market" to Json.Str(mapping.market.name),
                    "selection_map" to Json.Obj(
                        mapping.selectionMap.entries.sortedBy { it.key }
                            .map { (code, selection) -> code to Json.Str(selection.name) },
                    ),
                )
            },
        ),
    )

    private fun Map<String, Any?>.toTeam(): Team = Team(
        teamId = TeamId(str("team_id")),
        canonicalName = str("canonical_name"),
    )

    private fun Map<String, Any?>.toEvent(): CatalogEvent = CatalogEvent(
        fixtureId = FixtureId(str("fixture_id")),
        sport = str("sport"),
        leagueCode = nullableStr("league_code"),
        date = LocalDate.parse(str("date")),
        homeTeamId = TeamId(str("home_team_id")),
        awayTeamId = TeamId(str("away_team_id")),
    )

    private fun Map<String, Any?>.toAlias(): CatalogAlias = CatalogAlias(
        kind = AliasKind.valueOf(str("kind")),
        rawLabel = str("raw_label"),
        targetId = str("target"),
    )

    private fun Map<String, Any?>.toMapping(): VenueMarketMapping = VenueMarketMapping(
        venueId = VenueId(str("venue_id")),
        venueMarketType = str("venue_market_type"),
        market = Market.valueOf(str("market")),
        selectionMap = obj("selection_map").mapValues { (_, value) -> Selection.valueOf(value.str()) },
    )

    private fun obj(vararg entries: Pair<String, Json>): Json.Obj = Json.Obj(entries.toList())

    private fun Map<String, Any?>.str(key: String): String =
        this[key] as? String ?: error("ожидалась строка '$key'")

    private fun Map<String, Any?>.nullableStr(key: String): String? {
        val value = this[key] ?: return null
        return value as? String ?: error("ожидалась строка или null для '$key'")
    }

    private fun Map<String, Any?>.obj(key: String): Map<String, Any?> = this[key].obj()

    private fun Map<String, Any?>.list(key: String): List<Any?> =
        this[key] as? List<Any?> ?: error("ожидался массив '$key'")

    private fun Any?.obj(): Map<String, Any?> =
        @Suppress("UNCHECKED_CAST")
        (this as? Map<String, Any?>) ?: error("ожидался объект")

    private fun Any?.str(): String = this as? String ?: error("ожидалась строка")

    private sealed interface Json {
        data class Obj(val entries: List<Pair<String, Json>>) : Json
        data class Arr(val items: List<Json>) : Json
        data class Str(val value: String) : Json
        data object Null : Json
    }

    private fun render(value: Json, level: Int = 0): String = when (value) {
        is Json.Obj -> if (value.entries.isEmpty()) {
            "{}"
        } else {
            val pad = indent(level + 1)
            value.entries.joinToString(",\n", prefix = "{\n", postfix = "\n${indent(level)}}") { (key, item) ->
                "$pad${quote(key)}: ${render(item, level + 1)}"
            }
        }

        is Json.Arr -> if (value.items.isEmpty()) {
            "[]"
        } else {
            val pad = indent(level + 1)
            value.items.joinToString(",\n", prefix = "[\n", postfix = "\n${indent(level)}]") {
                "$pad${render(it, level + 1)}"
            }
        }

        is Json.Str -> quote(value.value)
        Json.Null -> "null"
    }

    private fun indent(level: Int): String = "  ".repeat(level)

    private fun quote(value: String): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    private class Parser(private val text: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = value()
            skipWhitespace()
            require(pos == text.length) { "лишние символы в JSON на позиции $pos" }
            return value
        }

        private fun value(): Any? {
            skipWhitespace()
            require(pos < text.length) { "неожиданный конец JSON" }
            return when (val char = text[pos]) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> stringValue()
                'n' -> {
                    require(text.startsWith("null", pos)) { "неожиданное слово на позиции $pos" }
                    pos += 4
                    null
                }
                else -> error("неожиданный символ '$char' на позиции $pos")
            }
        }

        private fun objectValue(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val result = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = stringValue()
                skipWhitespace()
                expect(':')
                result[key] = value()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }

                    else -> error("ожидалась ',' или '}' на позиции $pos")
                }
            }
        }

        private fun arrayValue(): List<Any?> {
            expect('[')
            skipWhitespace()
            val result = mutableListOf<Any?>()
            if (peek() == ']') {
                pos++
                return result
            }
            while (true) {
                result += value()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return result
                    }

                    else -> error("ожидалась ',' или ']' на позиции $pos")
                }
            }
        }

        private fun stringValue(): String {
            expect('"')
            val result = StringBuilder()
            while (pos < text.length) {
                val char = text[pos++]
                when (char) {
                    '"' -> return result.toString()
                    '\\' -> {
                        require(pos < text.length) { "обрыв escape-последовательности" }
                        when (val escaped = text[pos++]) {
                            '"' -> result.append('"')
                            '\\' -> result.append('\\')
                            '/' -> result.append('/')
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                require(pos + 4 <= text.length) { "обрыв \\u escape" }
                                result.append(text.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }

                            else -> error("неизвестный escape '\\$escaped'")
                        }
                    }

                    else -> result.append(char)
                }
            }
            error("незакрытая строка")
        }

        private fun expect(char: Char) {
            require(pos < text.length && text[pos] == char) { "ожидалось '$char' на позиции $pos" }
            pos++
        }

        private fun peek(): Char? = if (pos < text.length) text[pos] else null

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}

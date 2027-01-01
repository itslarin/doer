package com.example.doer.feed.soccer.internal.adapter.outbound.json

import com.example.doer.feed.soccer.CoverageReport
import java.math.BigDecimal

/**
 * Детерминированная сериализация отчёта покрытия архива в контракт
 * `coverage-report-v1` (`ADR-0030`, `REQ-STRATEGY-008`).
 * Доли — decimal-строки; массивы сортируются канонически.
 */
object CoverageReportJsonCodec {
    const val SCHEMA_VERSION = "coverage-report-v1"

    fun encode(report: CoverageReport): String {
        val json = Json.Obj(
            listOf(
                "schema_version" to Json.Str(SCHEMA_VERSION),
                "rows" to Json.Arr(
                    report.rows.sortedWith(
                        compareBy(
                            { it.leagueCode },
                            { it.season },
                            { it.market.ordinal },
                            { it.bookmaker.value },
                            { it.snapshot.ordinal },
                        ),
                    ).map { row ->
                        Json.Obj(
                            listOf(
                                "league_code" to Json.Str(row.leagueCode),
                                "season" to Json.Str(row.season),
                                "market" to Json.Str(row.market.name),
                                "bookmaker" to Json.Str(row.bookmaker.value),
                                "snapshot" to Json.Str(row.snapshot.name),
                                "matches_total" to Json.Num(row.matchesTotal.toLong()),
                                "matches_with_quote" to Json.Num(row.matchesWithQuote.toLong()),
                                "share" to decimal(row.share),
                                "clv_eligible_share" to decimal(row.clvEligibleShare),
                            ),
                        )
                    },
                ),
                "season_clv" to Json.Arr(
                    report.seasonClv.sortedBy { it.season }.map { row ->
                        Json.Obj(
                            listOf(
                                "season" to Json.Str(row.season),
                                "matches_total" to Json.Num(row.matchesTotal.toLong()),
                                "matches_clv_eligible" to Json.Num(row.matchesClvEligible.toLong()),
                                "clv_eligible_share" to decimal(row.clvEligibleShare),
                                "excluded_from_clv_share" to decimal(row.excludedFromClvShare),
                            ),
                        )
                    },
                ),
                "season_market_clv" to Json.Arr(
                    report.seasonMarketClv.sortedWith(compareBy({ it.season }, { it.market.ordinal })).map { row ->
                        Json.Obj(
                            listOf(
                                "season" to Json.Str(row.season),
                                "market" to Json.Str(row.market.name),
                                "matches_total" to Json.Num(row.matchesTotal.toLong()),
                                "matches_clv_eligible" to Json.Num(row.matchesClvEligible.toLong()),
                                "clv_eligible_share" to decimal(row.clvEligibleShare),
                                "excluded_from_clv_share" to decimal(row.excludedFromClvShare),
                            ),
                        )
                    },
                ),
            ),
        )
        return render(json) + "\n"
    }

    private fun decimal(value: BigDecimal): Json.Str = Json.Str(value.toPlainString())

    private sealed interface Json {
        data class Obj(val entries: List<Pair<String, Json>>) : Json
        data class Arr(val items: List<Json>) : Json
        data class Str(val value: String) : Json
        data class Num(val value: Long) : Json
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
        is Json.Num -> value.value.toString()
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
}

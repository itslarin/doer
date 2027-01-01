package com.example.doer.feed.soccer.internal.adapter.outbound.csv

import com.example.doer.feed.soccer.internal.domain.SchemaVariant
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot

data class StructuralColumns(
    val date: String,
    val time: String?,
    val league: String,
    val home: String,
    val away: String,
    val homeGoals: String,
    val awayGoals: String,
    val result: String,
)

data class QuoteColumns(
    val bookmakerId: BookmakerId,
    val market: Market,
    val snapshot: Snapshot,
    val selections: Map<Selection, String>,
    val required: Boolean,
)

/** Маппинг колонок распознанной схемы в единый контракт FEED. */
data class ColumnMapping(
    val structure: StructuralColumns,
    val quotes: List<QuoteColumns>,
) {
    companion object {
        private val MARKET_AVG = BookmakerId("MARKET_AVG")
        private val PINNACLE = BookmakerId("PINNACLE")

        fun forVariant(variant: SchemaVariant, header: List<String>): ColumnMapping {
            val columns = header.map { it.trim().removePrefix("\uFEFF") }.toSet()
            val structure = StructuralColumns(
                date = "Date",
                time = if ("Time" in columns) "Time" else null,
                league = "Div",
                home = "HomeTeam",
                away = "AwayTeam",
                homeGoals = "FTHG",
                awayGoals = "FTAG",
                result = "FTR",
            )
            val quoteGroups = mutableListOf<QuoteColumns>()
            when (variant) {
                SchemaVariant.BB_2015_2019 -> {
                    quoteGroups += QuoteColumns(
                        MARKET_AVG, Market.X1X2, Snapshot.PREMATCH,
                        mapOf(
                            Selection.HOME to "BbAvH",
                            Selection.DRAW to "BbAvD",
                            Selection.AWAY to "BbAvA",
                        ),
                        required = true,
                    )
                    quoteGroups += QuoteColumns(
                        MARKET_AVG, Market.OU_2_5, Snapshot.PREMATCH,
                        mapOf(
                            Selection.OVER to "BbAv>2.5",
                            Selection.UNDER to "BbAv<2.5",
                        ),
                        required = true,
                    )
                }

                SchemaVariant.AVG_2019_PLUS -> {
                    quoteGroups += QuoteColumns(
                        MARKET_AVG, Market.X1X2, Snapshot.PREMATCH,
                        mapOf(
                            Selection.HOME to "AvgH",
                            Selection.DRAW to "AvgD",
                            Selection.AWAY to "AvgA",
                        ),
                        required = true,
                    )
                    quoteGroups += QuoteColumns(
                        MARKET_AVG, Market.X1X2, Snapshot.CLOSING,
                        mapOf(
                            Selection.HOME to "AvgCH",
                            Selection.DRAW to "AvgCD",
                            Selection.AWAY to "AvgCA",
                        ),
                        required = true,
                    )
                    quoteGroups += QuoteColumns(
                        MARKET_AVG, Market.OU_2_5, Snapshot.PREMATCH,
                        mapOf(
                            Selection.OVER to "Avg>2.5",
                            Selection.UNDER to "Avg<2.5",
                        ),
                        required = true,
                    )
                    quoteGroups += QuoteColumns(
                        MARKET_AVG, Market.OU_2_5, Snapshot.CLOSING,
                        mapOf(
                            Selection.OVER to "AvgC>2.5",
                            Selection.UNDER to "AvgC<2.5",
                        ),
                        required = true,
                    )
                    if (columns.containsAll(setOf("PSCH", "PSCD", "PSCA"))) {
                        quoteGroups += QuoteColumns(
                            PINNACLE, Market.X1X2, Snapshot.CLOSING,
                            mapOf(
                                Selection.HOME to "PSCH",
                                Selection.DRAW to "PSCD",
                                Selection.AWAY to "PSCA",
                            ),
                            required = false,
                        )
                    }
                    if (columns.containsAll(setOf("PC>2.5", "PC<2.5"))) {
                        quoteGroups += QuoteColumns(
                            PINNACLE, Market.OU_2_5, Snapshot.CLOSING,
                            mapOf(
                                Selection.OVER to "PC>2.5",
                                Selection.UNDER to "PC<2.5",
                            ),
                            required = false,
                        )
                    }
                }
            }
            return ColumnMapping(structure, quoteGroups)
        }
    }
}

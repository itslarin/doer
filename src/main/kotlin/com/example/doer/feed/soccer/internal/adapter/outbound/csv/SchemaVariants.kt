package com.example.doer.feed.soccer.internal.adapter.outbound.csv

import com.example.doer.feed.soccer.internal.domain.SchemaVariant

class UnknownSchemaException(
    /** Колонки, которые не удалось распознать (или полный набор при частичном совпадении). */
    val columns: List<String>,
    /** Чего не хватает каждому зарегистрированному варианту. */
    val missing: Map<SchemaVariant, Set<String>>,
    message: String,
) : RuntimeException(message)

/**
 * Реестр вариантов схемы архива (REQ-FEED-002).
 * Неизвестный набор колонок — явный отказ, а не догадка.
 */
object SchemaVariants {
    private val structural = setOf(
        "Div", "Date", "HomeTeam", "AwayTeam", "FTHG", "FTAG", "FTR",
    )

    val required: Map<SchemaVariant, Set<String>> = mapOf(
        SchemaVariant.BB_2015_2019 to structural + setOf(
            "BbAvH", "BbAvD", "BbAvA", "BbAv>2.5", "BbAv<2.5",
        ),
        SchemaVariant.AVG_2019_PLUS to structural + setOf(
            "AvgH", "AvgD", "AvgA", "AvgCH", "AvgCD", "AvgCA",
            "Avg>2.5", "Avg<2.5", "AvgC>2.5", "AvgC<2.5",
        ),
    )

    private val knownColumns: Set<String> = required.values.flatten().toSet() + "Time"

    private val pinnacleClosing = setOf("PSCH", "PSCD", "PSCA")
    private val pinnacleOuClosing = setOf("PC>2.5", "PC<2.5")

    fun detect(header: List<String>): SchemaVariant {
        val columns = header.map { it.trim().removePrefix("\uFEFF") }.filter { it.isNotEmpty() }.toSet()
        if (columns.isEmpty()) {
            throw UnknownSchemaException(emptyList(), required, "нераспознанная схема: пустой заголовок")
        }

        val missing = required.mapValues { (_, requiredColumns) -> requiredColumns - columns }
        val matched = required.filter { (_, requiredColumns) -> requiredColumns.all { it in columns } }.keys

        if (matched.size == 1) {
            val variant = matched.single()
            if (variant == SchemaVariant.AVG_2019_PLUS) {
                val partialPinnacle = pinnacleClosing.filter { it in columns }
                if (partialPinnacle.isNotEmpty() && partialPinnacle.size != pinnacleClosing.size) {
                    val absent = pinnacleClosing - columns
                    throw UnknownSchemaException(
                        columns.sorted(),
                        mapOf(variant to absent),
                        "нераспознанная схема: неполный набор Pinnacle closing, не хватает ${absent.sorted()}",
                    )
                }
                val partialPinnacleOu = pinnacleOuClosing.filter { it in columns }
                if (partialPinnacleOu.isNotEmpty() && partialPinnacleOu.size != pinnacleOuClosing.size) {
                    val absent = pinnacleOuClosing - columns
                    throw UnknownSchemaException(
                        columns.sorted(),
                        mapOf(variant to absent),
                        "нераспознанная схема: неполный набор Pinnacle closing OU 2.5, не хватает ${absent.sorted()}",
                    )
                }
            }
            return variant
        }

        val unknown = columns - knownColumns
        val detail = when {
            unknown.isNotEmpty() -> "нераспознанные колонки: ${unknown.sorted()}"
            matched.size > 1 -> "схема неоднозначна: подходят ${matched.joinToString()}"
            else -> "неизвестная схема; не хватает обязательных колонок: " +
                missing.entries.joinToString("; ") { "${it.key}: ${it.value.sorted()}" }
        }
        throw UnknownSchemaException(unknown.sorted(), missing, detail)
    }
}

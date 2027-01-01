package com.example.doer.feed.soccer.internal.domain

import java.time.Instant

/** Зарегистрированные варианты схемы архива (REQ-FEED-002). */
enum class SchemaVariant {
    BB_2015_2019,
    AVG_2019_PLUS,
}

/**
 * Неизменяемое сырьё и provenance (REQ-FEED-001).
 * Один и тот же URL может иметь несколько версий с разными sha256 и retrieved_at.
 */
data class SourceFile(
    val fileId: String,
    val url: String,
    val sha256: String,
    val retrievedAt: Instant,
    val schemaVariant: SchemaVariant,
    val parserVersion: String,
    val leagueCode: String? = null,
    val season: String? = null,
)

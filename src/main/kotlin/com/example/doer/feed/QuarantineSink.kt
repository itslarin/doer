package com.example.doer.feed

/** Причины карантина — enum контракта `feed-records.schema.json`. */
enum class QuarantineReason {
    ODDS_OUT_OF_RANGE,
    MISSING_SELECTION,
    OVERROUND_IMPLAUSIBLE,
    IDENTITY_UNRESOLVED,
    DATE_UNPARSEABLE,
    DUPLICATE_FIXTURE,
    SCHEMA_UNKNOWN,
}

data class QuarantineEntry(
    val fileId: String,
    val rowRef: String,
    val reason: QuarantineReason,
    val detail: String? = null,
)

/** Карантин некорректных записей: тихое исправление запрещено (REQ-FEED-006). */
interface QuarantineSink {
    fun record(entry: QuarantineEntry)
}

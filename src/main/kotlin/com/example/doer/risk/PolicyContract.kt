package com.example.doer.risk

import com.example.doer.shared.MarketKey

/** Страта допуска политики: рынок × лига. Канонический тип `risk` (ADR-0027). */
data class Stratum(
    val market: MarketKey,
    val league: String,
) {
    init {
        require(league.isNotBlank()) { "league не может быть пустой" }
    }
}

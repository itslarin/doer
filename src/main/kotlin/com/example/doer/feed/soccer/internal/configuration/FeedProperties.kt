package com.example.doer.feed.soccer.internal.configuration

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * Параметры чтения архива. Значения по умолчанию — консервативные допущения скелета:
 * lookback 72ч (`Q-0026`), settlement offset 48ч (`Q-0029`, до калибровки в CAP-VALIDATE).
 */
@ConfigurationProperties(prefix = "doer.feed")
data class FeedProperties(
    val prematchLookbackHours: Int = 72,
    val settlementOffsetHours: Int = 48,
    val parserVersion: String = "feed-csv-v2",
    /** Корень Parquet-архива для `MarketLinePort` (ADR-0044). */
    val archiveMovementRoot: String = "data/archive-movement",
) {
    init {
        require(prematchLookbackHours >= 0) { "prematchLookbackHours не может быть отрицательным" }
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
        require(parserVersion.isNotBlank()) { "parserVersion обязателен" }
        require(archiveMovementRoot.isNotBlank()) { "archiveMovementRoot обязателен" }
    }
}

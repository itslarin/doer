package com.example.doer.feed.soccer

import com.example.doer.catalog.CatalogSnapshot
import java.time.Instant

/** Входной CSV-файл архива для сидера каталога/раннера (`ADR-0030`). */
data class ArchiveCsvFile(
    val name: String,
    val bytes: ByteArray,
    val leagueCode: String? = null,
    val season: String? = null,
    val retrievedAt: Instant = Instant.EPOCH,
    val url: String? = null,
) {
    init {
        require(name.isNotBlank()) { "имя файла не может быть пустым" }
    }
}

data class CatalogSeedResult(
    val seededFixtures: Int,
    val seededTeams: Int,
    val rejectedRows: Int,
    val snapshot: CatalogSnapshot,
)

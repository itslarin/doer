package com.example.doer.catalog

import com.example.doer.shared.FixtureId
import com.example.doer.shared.Ids
import java.time.LocalDate

/**
 * Минимальный резолв идентичности события для тонкого скелета.
 *
 * CAP-FEED не подставляет собственное сопоставление (REQ-FEED-006): сюда передаются
 * сырые метки из архива, а решение об идентичности остаётся за CATALOG.
 */
interface CatalogApi {
    fun resolve(leagueCode: String, date: LocalDate, home: String, away: String): FixtureId?
}

/**
 * Точное совпадение по явно зарегистрированным событиям. Алиасы и fuzzy-разрешение —
 * зона CAP-CATALOG позже; здесь только минимальный детерминированный резолв.
 */
class ExactMatchCatalog : CatalogApi {
    private data class Key(
        val leagueCode: String,
        val date: LocalDate,
        val home: String,
        val away: String,
    )

    private val fixtures = HashMap<Key, FixtureId>()

    @Synchronized
    fun register(
        leagueCode: String,
        date: LocalDate,
        home: String,
        away: String,
    ): FixtureId {
        val key = key(leagueCode, date, home, away)
        return fixtures.getOrPut(key) { FixtureId(Ids.newId().toString()) }
    }

    @Synchronized
    override fun resolve(
        leagueCode: String,
        date: LocalDate,
        home: String,
        away: String,
    ): FixtureId? = fixtures[key(leagueCode, date, home, away)]

    private fun key(
        leagueCode: String,
        date: LocalDate,
        home: String,
        away: String,
    ) = Key(leagueCode.trim(), date, home.trim(), away.trim())
}

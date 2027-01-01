package com.example.doer.feed.soccer

import com.example.doer.feed.QuarantineReason

import com.example.doer.feed.soccer.internal.application.LoadResult
import com.example.doer.feed.soccer.internal.application.LoadStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.LocalDate

class QuarantineTest {

    @TempDir
    lateinit var tempDir: Path

    private val columns = listOf(
        "Div", "Date", "Time", "HomeTeam", "AwayTeam", "FTHG", "FTAG", "FTR",
        "AvgH", "AvgD", "AvgA", "AvgCH", "AvgCD", "AvgCA",
        "Avg>2.5", "Avg<2.5", "AvgC>2.5", "AvgC<2.5", "PSCH", "PSCD", "PSCA",
    )
    private val base = listOf(
        "E0", "10/08/24", "15:00", "Alpha", "Beta", "1", "0", "H",
        "2.00", "3.50", "4.00", "2.10", "3.40", "3.80",
        "1.90", "1.90", "1.95", "1.85", "2.05", "3.50", "4.00",
    )

    private fun row(overrides: Map<String, String?> = emptyMap()): String {
        val values = base.toMutableList()
        overrides.forEach { (column, value) ->
            val index = columns.indexOf(column)
            check(index >= 0) { "нет колонки $column" }
            values[index] = value ?: ""
        }
        return values.joinToString(",")
    }

    private fun env(name: String): FeedTestSupport.Env =
        FeedTestSupport.env(tempDir.resolve(name)).also { env ->
            FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        }

    private fun loadRows(env: FeedTestSupport.Env, vararg rows: String): LoadResult =
        env.loader.load(
            url = "https://example.test/E0.csv",
            bytes = FeedTestSupport.csv(columns.joinToString(","), *rows),
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

    private fun assertOnlyQuarantine(
        env: FeedTestSupport.Env,
        result: LoadResult,
        reason: QuarantineReason,
        acceptedFixtures: Int = 0,
        status: LoadStatus = LoadStatus.LOADED,
    ) {
        assertEquals(status, result.status)
        assertEquals(acceptedFixtures, result.acceptedFixtures)
        assertEquals(1, result.quarantined)
        val entry = env.quarantine.entries().single()
        assertEquals(reason, entry.reason)
    }

    @Test
    fun `коэффициент вне диапазона - ODDS_OUT_OF_RANGE, запись не в основном наборе`() {
        val env = env("odds")
        val result = loadRows(env, row(mapOf("AvgH" to "1.00")))
        assertOnlyQuarantine(env, result, QuarantineReason.ODDS_OUT_OF_RANGE)
        assertTrue(env.store.fixtures("2425").isEmpty())
    }

    @Test
    fun `нечисловой коэффициент - ODDS_OUT_OF_RANGE`() {
        val env = env("odds-text")
        val result = loadRows(env, row(mapOf("AvgA" to "abc")))
        assertOnlyQuarantine(env, result, QuarantineReason.ODDS_OUT_OF_RANGE)
        assertTrue(env.store.fixtures("2425").isEmpty())
    }

    @Test
    fun `отсутствует один исход - MISSING_SELECTION`() {
        val env = env("missing")
        val result = loadRows(env, row(mapOf("AvgA" to null)))
        assertOnlyQuarantine(env, result, QuarantineReason.MISSING_SELECTION)
        assertTrue(env.store.fixtures("2425").isEmpty())
    }

    @Test
    fun `overround вне 1_0-1_25 - OVERROUND_IMPLAUSIBLE`() {
        val env = env("overround")
        val result = loadRows(
            env,
            row(mapOf("AvgH" to "1.10", "AvgD" to "1.10", "AvgA" to "1.10")),
        )
        assertOnlyQuarantine(env, result, QuarantineReason.OVERROUND_IMPLAUSIBLE)
        assertTrue(env.store.fixtures("2425").isEmpty())
    }

    @Test
    fun `неразобранная дата - DATE_UNPARSEABLE`() {
        val env = env("date")
        val result = loadRows(env, row(mapOf("Date" to "not-a-date")))
        assertOnlyQuarantine(env, result, QuarantineReason.DATE_UNPARSEABLE)
        assertTrue(env.store.fixtures("2425").isEmpty())
    }

    @Test
    fun `идентичность не разрешена CATALOG - IDENTITY_UNRESOLVED, FEED не подставляет своё`() {
        val env = env("identity")
        val result = loadRows(env, row(mapOf("HomeTeam" to "Unknown")))
        assertOnlyQuarantine(env, result, QuarantineReason.IDENTITY_UNRESOLVED)
        assertTrue(env.store.fixtures("2425").isEmpty())
    }

    @Test
    fun `повтор события в файле - DUPLICATE_FIXTURE, первый остаётся`() {
        val env = env("duplicate")
        val result = loadRows(env, row(), row())
        assertOnlyQuarantine(env, result, QuarantineReason.DUPLICATE_FIXTURE, acceptedFixtures = 1)
        assertEquals(1, env.store.fixtures("2425").size)
        assertEquals("row-3", env.quarantine.entries().single().rowRef)
    }

    @Test
    fun `неизвестная схема - SCHEMA_UNKNOWN`() {
        val env = FeedTestSupport.env(tempDir.resolve("schema"))
        val result = env.loader.load(
            "https://example.test/E0.csv",
            FeedTestSupport.csv("Div,Date,HomeTeam,AwayTeam,FTHG,FTAG,FTR,FooOdds", "E0,10/08/24,Alpha,Beta,1,0,H,2.00"),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        assertOnlyQuarantine(env, result, QuarantineReason.SCHEMA_UNKNOWN, status = LoadStatus.SCHEMA_REJECTED)
        assertTrue(env.store.fixtures("2425").isEmpty())
    }
}

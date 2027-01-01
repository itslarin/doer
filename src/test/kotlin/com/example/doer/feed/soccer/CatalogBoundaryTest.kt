package com.example.doer.feed.soccer

import com.example.doer.catalog.EventSimilarityScorer
import com.example.doer.catalog.MatchingConfig
import com.example.doer.feed.soccer.internal.application.LoadStatus

import com.example.doer.feed.QuarantineReason
import com.example.doer.catalog.internal.application.CatalogService
import com.example.doer.feed.soccer.internal.adapter.outbound.file.SourceFileStore
import com.example.doer.feed.soccer.internal.application.LoadArchive
import com.example.doer.feed.soccer.internal.application.LoadResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.LocalDate

class CatalogBoundaryTest {
    @TempDir
    lateinit var tempDir: Path

    private val columns = listOf(
        "Div", "Date", "Time", "HomeTeam", "AwayTeam", "FTHG", "FTAG", "FTR",
        "AvgH", "AvgD", "AvgA", "AvgCH", "AvgCD", "AvgCA",
        "Avg>2.5", "Avg<2.5", "AvgC>2.5", "AvgC<2.5", "PSCH", "PSCD", "PSCA",
    )
    private val base = listOf(
        "E0", "10/08/24", "15:00", "Unknown", "Other", "1", "0", "H",
        "2.00", "3.50", "4.00", "2.10", "3.40", "3.80",
        "1.90", "1.90", "1.95", "1.85", "2.05", "3.50", "4.00",
    )

    private fun csv(): ByteArray =
        FeedTestSupport.csv(columns.joinToString(","), base.joinToString(","))

    private fun load(env: FeedTestSupport.Env, catalog: CatalogService): LoadResult =
        LoadArchive(catalog, SourceFileStore(tempDir.resolve("files")), env.adapter, env.store, env.quarantine)
            .load(
                url = "https://example.test/E0.csv",
                bytes = csv(),
                retrievedAt = FeedTestSupport.T0,
                leagueCode = "E0",
                season = "2425",
            )

    @Test
    fun `Ambiguous от каталога уходит в карантин IDENTITY_UNRESOLVED и не меняет справочник`() {
        val env = FeedTestSupport.env(tempDir.resolve("env"))
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Gamma", "Delta")
        val before = env.registry.snapshot()
        val catalog = CatalogService(
            env.registry,
            MatchingConfig(fuzzyThreshold = BigDecimal("0.80"), ambiguityMargin = BigDecimal("0.05")),
            fuzzyScorer = EventSimilarityScorer { _, _ -> BigDecimal("0.90") },
        )
        val result = load(env, catalog)
        assertEquals(LoadStatus.LOADED, result.status)
        assertEquals(0, result.acceptedFixtures)
        assertEquals(1, result.quarantined)
        val entry = env.quarantine.entries().single()
        assertEquals(QuarantineReason.IDENTITY_UNRESOLVED, entry.reason)
        assertTrue(entry.detail.orEmpty().contains("неоднозначно"))
        assertTrue(env.store.fixtures("2425").isEmpty())
        assertEquals(before, env.registry.snapshot())
    }

    @Test
    fun `NotFound от каталога уходит в карантин IDENTITY_UNRESOLVED без резолва FEED`() {
        val env = FeedTestSupport.env(tempDir.resolve("env-notfound"))
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        val before = env.registry.snapshot()
        val result = load(env, env.catalog)
        assertEquals(QuarantineReason.IDENTITY_UNRESOLVED, env.quarantine.entries().single().reason)
        assertEquals(1, result.quarantined)
        assertEquals(0, result.acceptedFixtures)
        assertEquals(before, env.registry.snapshot())
    }
}

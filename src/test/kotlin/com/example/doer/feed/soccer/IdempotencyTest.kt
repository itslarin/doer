package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.adapter.outbound.csv.CsvFeedAdapter
import com.example.doer.feed.soccer.internal.configuration.FeedProperties
import com.example.doer.feed.soccer.internal.application.LoadArchive
import com.example.doer.feed.soccer.internal.domain.SchemaVariant

import com.example.doer.feed.soccer.internal.application.LoadStatus
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant

class IdempotencyTest {

    @TempDir
    lateinit var tempDir: Path

    private val url = "https://example.test/E0.csv"

    @Test
    fun `повторная загрузка того же sha256 идемпотентна - дубликаты не создаются`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        val bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv")

        val first = env.loader.load(url, bytes, FeedTestSupport.T0, "E0", "2425")
        val sourcesAfterFirst = env.store.sources().size
        val quotesAfterFirst = env.store.quotes(
            env.catalog.resolve("soccer", "E0", java.time.LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!,
            FeedTestSupport.AFTER_ALL,
        ).size

        val second = env.loader.load(url, bytes, FeedTestSupport.T0.plusSeconds(3600), "E0", "2425")

        assertEquals(LoadStatus.LOADED, first.status)
        assertEquals(LoadStatus.IDEMPOTENT, second.status)
        assertEquals(0, second.acceptedFixtures)
        assertEquals(1, env.sourceStore.versions(url).size)
        assertEquals(sourcesAfterFirst, env.store.sources().size)
        assertEquals(
            quotesAfterFirst,
            env.store.quotes(
                env.catalog.resolve("soccer", "E0", java.time.LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!,
                FeedTestSupport.AFTER_ALL,
            ).size,
        )
        assertTrue(env.quarantine.entries().isEmpty())
    }

    @Test
    fun `изменённый файл того же URL - обе версии сырья сохранены, прежняя не перезаписана`() {
        val store = FeedTestSupport.env(tempDir).sourceStore
        val bytesV1 = FeedTestSupport.fixtureBytes("E0-2425-sample.csv")
        val bytesV2 = bytesV1 + "\n".toByteArray()
        val retrievedV1 = Instant.parse("2026-12-25T10:00:00Z")
        val retrievedV2 = Instant.parse("2026-12-26T10:00:00Z")

        val first = store.save(url, bytesV1, retrievedV1, SchemaVariant.AVG_2019_PLUS, "v1", "E0", "2425")
        val same = store.save(url, bytesV1, retrievedV2, SchemaVariant.AVG_2019_PLUS, "v1", "E0", "2425")
        val second = store.save(url, bytesV2, retrievedV2, SchemaVariant.AVG_2019_PLUS, "v1", "E0", "2425")

        assertEquals(first, same)
        assertEquals(first.sha256, same.sha256)
        assertNotEquals(first.fileId, second.fileId)
        assertNotEquals(first.sha256, second.sha256)
        val versions = store.versions(url)
        assertEquals(2, versions.size)
        assertEquals(listOf(retrievedV1, retrievedV2), versions.map { it.retrievedAt })
        assertArrayEquals(bytesV1, store.load(first.fileId))
        assertArrayEquals(bytesV2, store.load(second.fileId))
    }

    @Test
    fun `повторный разбор из сохранённого сырья новой версией парсера - прежние производные сохраняются`() {
        val env = FeedTestSupport.env(tempDir, FeedProperties(parserVersion = "v1"))
        FeedTestSupport.registerAvgSample(env.registry)
        val bytes = FeedTestSupport.fixtureBytes("E0-2425-sample.csv")
        val first = env.loader.load(url, bytes, FeedTestSupport.T0, "E0", "2425")
        val fileId = first.source!!.fileId

        val adapterV2 = CsvFeedAdapter(FeedProperties(parserVersion = "v2"))
        val loaderV2 = LoadArchive(env.catalog, env.sourceStore, adapterV2, env.store, env.quarantine)
        val reparse = loaderV2.reparse(fileId, "v2")

        assertEquals(LoadStatus.LOADED, reparse.status)
        assertEquals(3, reparse.acceptedFixtures)
        val versions = env.store.sources().map { it.parserVersion }.toSet()
        assertEquals(setOf("v1", "v2"), versions)
        assertEquals(3, env.store.fixtures("2425").size)
        assertTrue(env.quarantine.entries().isEmpty())

        val again = loaderV2.reparse(fileId, "v2")
        assertEquals(LoadStatus.IDEMPOTENT, again.status)
        assertEquals(2, env.store.sources().size)
    }
}

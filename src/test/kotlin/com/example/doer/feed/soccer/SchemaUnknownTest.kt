package com.example.doer.feed.soccer

import com.example.doer.feed.soccer.internal.application.LoadStatus

import com.example.doer.feed.QuarantineReason
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.SchemaVariants
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.UnknownSchemaException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class SchemaUnknownTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `неизвестная схема - явный отказ с колонками, без догадки`() {
        val header = listOf("Div", "Date", "HomeTeam", "AwayTeam", "FTHG", "FTAG", "FTR", "FooOdds")
        val error = assertThrows(UnknownSchemaException::class.java) {
            SchemaVariants.detect(header)
        }
        assertTrue(error.columns.contains("FooOdds"), "ожидалась нераспознанная колонка FooOdds: ${error.columns}")
        assertTrue(error.message.orEmpty().contains("FooOdds"), "сообщение должно называть колонку: ${error.message}")
    }

    @Test
    fun `частичный набор PC 2 5 closing колонок отклоняется как неизвестная схема`() {
        val header = listOf(
            "Div", "Date", "Time", "HomeTeam", "AwayTeam", "FTHG", "FTAG", "FTR",
            "AvgH", "AvgD", "AvgA", "AvgCH", "AvgCD", "AvgCA",
            "Avg>2.5", "Avg<2.5", "AvgC>2.5", "AvgC<2.5",
            "PSCH", "PSCD", "PSCA", "PC>2.5",
        )
        val error = assertThrows(UnknownSchemaException::class.java) {
            SchemaVariants.detect(header)
        }
        assertTrue(error.message.orEmpty().contains("Pinnacle closing OU 2.5"))
        assertTrue(error.message.orEmpty().contains("PC<2.5"))
    }

    @Test
    fun `неизвестная схема - ни одна запись не попадает в основной набор, файл не сохраняется`() {
        val env = FeedTestSupport.env(tempDir)
        val bytes = FeedTestSupport.csv(
            "Div,Date,HomeTeam,AwayTeam,FTHG,FTAG,FTR,FooOdds",
            "E0,10/08/24,Alpha,Beta,1,0,H,2.00",
        )

        val result = env.loader.load(
            url = "https://example.test/E0-unknown.csv",
            bytes = bytes,
            retrievedAt = FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        assertEquals(LoadStatus.SCHEMA_REJECTED, result.status)
        assertEquals(listOf("FooOdds"), result.unknownColumns)
        assertEquals(0, result.acceptedFixtures)
        assertTrue(env.store.sources().isEmpty())
        assertTrue(env.sourceStore.versions("https://example.test/E0-unknown.csv").isEmpty())
        val quarantine = env.quarantine.entries().single()
        assertEquals(QuarantineReason.SCHEMA_UNKNOWN, quarantine.reason)
        assertEquals("*", quarantine.rowRef)
    }
}

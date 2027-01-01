package com.example.doer.feed.soccer

import com.example.doer.shared.soccer.Market
import com.example.doer.feed.PricePort
import com.example.doer.shared.Snapshot
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

class PointInTimeTest {

    @TempDir
    lateinit var tempDir: Path

    private val kickoff: Instant = Instant.parse("2024-08-10T14:00:00Z") // 15:00 Europe/London
    private val prematchAsOf: Instant = kickoff.minusSeconds(72 * 3600)
    private val marketAvg = BookmakerId("MARKET_AVG")

    private fun loadedEnv(): Pair<FeedTestSupport.Env, com.example.doer.shared.FixtureId> {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            "https://example.test/E0.csv",
            FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )
        val fixture = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!
        return env to fixture
    }

    @Test
    fun `CLOSING не отдаётся раньше закрытия, PREMATCH доступен с его as_of`() {
        val (env, fixture) = loadedEnv()

        assertTrue(env.store.quotes(fixture, prematchAsOf.minusSeconds(1)).isEmpty())

        val atPrematch = env.store.quotes(fixture, prematchAsOf)
        assertEquals(5, atPrematch.size)
        assertTrue(atPrematch.all { it.snapshot == Snapshot.PREMATCH })
        assertTrue(atPrematch.all { !it.asOfKnown })

        val beforeClose = env.store.quotes(fixture, kickoff.minusSeconds(1))
        assertTrue(beforeClose.none { it.snapshot == Snapshot.CLOSING })

        val atClose = env.store.quotes(fixture, kickoff)
        assertTrue(atClose.any { it.snapshot == Snapshot.CLOSING })
        assertTrue(atClose.all { !it.asOf.isAfter(kickoff) })
    }

    @Test
    fun `PricePort latest - до закрытия PREMATCH, после закрытия CLOSING, as_of_known пробрасывается`() {
        val (env, fixture) = loadedEnv()

        assertTrue(env.store.latest(marketAvg, fixture, Market.X1X2, prematchAsOf.minusSeconds(1)).isEmpty())

        val beforeClose = env.store.latest(marketAvg, fixture, Market.X1X2, kickoff.minusSeconds(1))
        assertEquals(listOf(Selection.HOME, Selection.DRAW, Selection.AWAY), beforeClose.map { it.selection })
        assertTrue(beforeClose.all { it.snapshot == Snapshot.PREMATCH })
        assertTrue(beforeClose.all { !it.asOfKnown })
        assertEquals(0, BigDecimal("2.00").compareTo(beforeClose.first { it.selection == Selection.HOME }.odds))

        val afterClose = env.store.latest(marketAvg, fixture, Market.X1X2, kickoff)
        assertEquals(listOf(Selection.HOME, Selection.DRAW, Selection.AWAY), afterClose.map { it.selection })
        assertTrue(afterClose.all { it.snapshot == Snapshot.CLOSING })
        assertTrue(afterClose.all { it.asOfKnown })
        assertEquals(0, BigDecimal("2.10").compareTo(afterClose.first { it.selection == Selection.HOME }.odds))
    }

    @Test
    fun `maxAge отсекает устаревшую котировку`() {
        val (env, fixture) = loadedEnv()

        val oneHourLater = prematchAsOf.plusSeconds(3600)
        val withoutAge = env.store.latest(marketAvg, fixture, Market.X1X2, oneHourLater)
        assertEquals(3, withoutAge.size)

        val withAge = env.store.latest(marketAvg, fixture, Market.X1X2, oneHourLater, Duration.ofMinutes(30))
        assertTrue(withAge.isEmpty())
    }

    @Test
    fun `результат не виден до kickoff + settlement offset`() {
        val (env, fixture) = loadedEnv()
        val offsetHours = 48L

        assertNull(env.store.result(fixture, kickoff.plusSeconds(offsetHours * 3600 - 1)))
        val result = env.store.result(fixture, kickoff.plusSeconds(offsetHours * 3600))
        assertEquals(ResultStatus.FINISHED, result?.status)
        assertEquals(Selection.HOME, result?.outcome1x2)
        assertFalse(result?.outcome1x2 == null)
    }

    @Test
    fun `таблица offset - результат недоступен до kickoff + offset для 24, 48, 72 и 120 часов`() {
        val (env, fixture) = loadedEnv()
        for (offsetHours in listOf(24L, 48L, 72L, 120L)) {
            val availableAt = kickoff.plusSeconds(offsetHours * 3600L)
            assertNull(
                env.store.result(fixture, availableAt.minusSeconds(1), offsetHours.toInt()),
                "до срока offset=$offsetHours результат должен отсутствовать",
            )
            val result = env.store.result(fixture, availableAt, offsetHours.toInt())
            assertEquals(ResultStatus.FINISHED, result?.status)
            assertEquals(Selection.HOME, result?.outcome1x2)
        }
        // Без явного offset действует консервативное значение из FeedProperties (48 ч).
        assertNull(env.store.result(fixture, kickoff.plusSeconds(24L * 3600L)))
        assertEquals(
            ResultStatus.FINISHED,
            env.store.result(fixture, kickoff.plusSeconds(48L * 3600L))?.status,
        )
    }
}

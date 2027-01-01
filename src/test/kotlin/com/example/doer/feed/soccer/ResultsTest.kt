package com.example.doer.feed.soccer

import com.example.doer.shared.Selection

import com.example.doer.shared.ResultStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.LocalDate

class ResultsTest {

    @TempDir
    lateinit var tempDir: Path

    private val settlementOffsetSeconds = 48L * 3600

    private fun settlementOf(env: FeedTestSupport.Env, fixtureId: com.example.doer.shared.FixtureId): java.time.Instant =
        env.store.kickoff(fixtureId)!!.plusSeconds(settlementOffsetSeconds)

    @Test
    fun `результаты и производные исходы сохраняются для всех матчей, включая непоставленные`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerAvgSample(env.registry)
        env.loader.load(
            "https://example.test/E0.csv",
            FeedTestSupport.fixtureBytes("E0-2425-sample.csv"),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        val manUtd = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")!!
        val manResult = env.store.result(manUtd, settlementOf(env, manUtd))!!
        assertEquals(ResultStatus.FINISHED, manResult.status)
        assertEquals(Selection.HOME, manResult.outcome1x2)
        assertEquals(Selection.UNDER, manResult.outcomeOu25)

        val ipswich = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Ipswich", "Liverpool")!!
        val ipswichResult = env.store.result(ipswich, settlementOf(env, ipswich))!!
        assertEquals(ResultStatus.FINISHED, ipswichResult.status)
        assertEquals(Selection.AWAY, ipswichResult.outcome1x2)
        assertEquals(Selection.OVER, ipswichResult.outcomeOu25)

        val arsenal = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 17), "Arsenal", "Wolves")!!
        val pending = env.store.result(arsenal, settlementOf(env, arsenal))!!
        assertEquals(ResultStatus.PENDING, pending.status)
        assertNull(pending.outcome1x2)
        assertNull(pending.outcomeOu25)
    }

    @Test
    fun `VOID не получает исходов, PENDING не считается поражением`() {
        val env = FeedTestSupport.env(tempDir)
        FeedTestSupport.registerFixture(env.registry, "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")
        val header = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR,AvgH,AvgD,AvgA,AvgCH,AvgCD,AvgCA,Avg>2.5,Avg<2.5,AvgC>2.5,AvgC<2.5,PSCH,PSCD,PSCA"
        val row = "E0,10/08/24,15:00,Alpha,Beta,,,V,2.00,3.50,4.00,2.10,3.40,3.80,1.90,1.90,1.95,1.85,2.05,3.50,4.00"
        env.loader.load(
            "https://example.test/E0-void.csv",
            FeedTestSupport.csv(header, row),
            FeedTestSupport.T0,
            leagueCode = "E0",
            season = "2425",
        )

        val fixture = env.catalog.resolve("soccer", "E0", LocalDate.of(2024, 8, 10), "Alpha", "Beta")!!
        val void = env.store.result(fixture, settlementOf(env, fixture))!!
        assertEquals(ResultStatus.VOID, void.status)
        assertNull(void.goalsHome)
        assertNull(void.goalsAway)
        assertNull(void.outcome1x2)
        assertNull(void.outcomeOu25)
    }
}

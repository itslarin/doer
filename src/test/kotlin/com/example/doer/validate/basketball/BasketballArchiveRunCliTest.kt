package com.example.doer.validate.basketball

import com.example.doer.feed.basketball.BasketballTestData
import com.example.doer.feed.basketball.DatasetProvenance
import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.RiskConstitutionJson
import com.example.doer.shared.AccountId
import com.example.doer.shared.MarketKey
import com.example.doer.shared.VenueId
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path

class BasketballArchiveRunCliTest {
    @TempDir
    lateinit var tempDir: Path

    private val strategyJson = """{"descriptor":{"name":"stub-basketball-home-ml","version":"v0"},"quote_bookmaker":"Bet365","params":{}}"""
    private val constitution = RiskConstitution(
        accountId = AccountId("acc-bb"),
        version = "c-v1",
        maxStakeFractionOfAvailable = BigDecimal("0.2"),
        maxEventExposureFraction = BigDecimal("0.5"),
        maxDrawdownFraction = BigDecimal("0.5"),
        maxConcurrentOrders = 5,
        allowedVenues = setOf(VenueId("PAPER")),
        allowedMarkets = setOf(MarketKey("basketball:ml:ft")),
    )

    private fun args(
        archiveDir: Path,
        outputDir: Path,
        strategyPath: Path,
    ): Array<String> {
        val constitutionPath = tempDir.resolve("constitution.json")
        Files.writeString(constitutionPath, RiskConstitutionJson.encode(constitution))
        return arrayOf(
            "--archive-dir", archiveDir.toString(),
            "--output-dir", outputDir.toString(),
            "--strategy-config", strategyPath.toString(),
            "--constitution", constitutionPath.toString(),
            "--staking-policy", "fixed-flat-fraction",
            "--staking-version", "v1",
            "--staking-param", "fraction_of_available=0.1",
            "--account-id", "acc-bb",
            "--bankroll", "1000",
            "--genesis-at", "2026-01-09T00:00:00Z",
            "--seasons", "2025-26",
            "--settlement-offset-hours", "48",
            "--bootstrap-seed", "0",
            "--bootstrap-replicates", "20",
            "--policy-version", "policy-v1",
            "--constitution-version", "c-v1",
            "--report-id", "report-cli",
        )
    }

    @Test
    fun `CLI пишет отчёты и source с sha256, невалидный конфиг не создаёт output-dir`() {
        val archiveDir = tempDir.resolve("archive")
        Files.createDirectories(archiveDir)
        Files.write(
            archiveDir.resolve("events.csv"),
            BasketballTestData.eventsCsv(BasketballTestData.event(eventId = "1001")),
        )
        Files.write(
            archiveDir.resolve("closing_odds.csv"),
            BasketballTestData.oddsCsv(
                BasketballTestData.odds(eventId = "1001", bookmaker = "Bet365"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "1xbet"),
                BasketballTestData.odds(eventId = "1001", bookmaker = "888Sport"),
            ),
        )
        val strategyPath = tempDir.resolve("strategy.json")
        Files.writeString(strategyPath, strategyJson)
        val outputDir = tempDir.resolve("out")
        val output = BasketballArchiveRunCli.run(args(archiveDir, outputDir, strategyPath))
        assertTrue(Files.isRegularFile(outputDir.resolve("basketball-validation-report.json")))
        assertTrue(Files.isRegularFile(outputDir.resolve("basketball-coverage-report.json")))
        assertTrue(Files.isRegularFile(outputDir.resolve("source/events.csv")))
        assertTrue(Files.isRegularFile(outputDir.resolve("source/closing_odds.csv")))
        assertTrue(Files.isRegularFile(outputDir.resolve("source/sha256sums.txt")))
        val validationJson = Files.readString(outputDir.resolve("basketball-validation-report.json"))
        assertEquals("basketball-validation-report-v1", JsonPath.read(validationJson, "$.schema_version"))
        assertEquals("RESEARCH_CONSENSUS", JsonPath.read(validationJson, "$.clv_basis"))
        assertEquals(false, JsonPath.read(validationJson, "$.gate_m1_evidence"))
        assertEquals("report-cli", JsonPath.read(validationJson, "$.report_id"))
        assertEquals(DatasetProvenance.ODDS_API_IO_ATTRIBUTION, JsonPath.read(validationJson, "$.dataset.attribution"))
        assertEquals(1, (JsonPath.read<Any>(validationJson, "$.replay.bets_placed") as Number).toInt())
        assertEquals(1, output.result.replay.summary.won)

        // Невалидная конфигурация отклоняется до загрузки архива и до создания каталога
        val badStrategy = tempDir.resolve("bad-strategy.json")
        Files.writeString(badStrategy, strategyJson.replace("stub-basketball-home-ml", "unknown"))
        val badOut = tempDir.resolve("out-bad")
        assertThrows(IllegalArgumentException::class.java) {
            BasketballArchiveRunCli.run(args(archiveDir, badOut, badStrategy))
        }
        assertFalse(Files.exists(badOut))
    }
}

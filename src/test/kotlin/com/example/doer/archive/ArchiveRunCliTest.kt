package com.example.doer.archive

import com.example.doer.feed.FeedTestSupport
import com.example.doer.validate.ArchiveRunCli
import com.example.doer.validate.adapter.out.json.ValidationReportJson
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class ArchiveRunCliTest {
    @TempDir
    lateinit var tempDir: Path

    private val accountId = "0190f5e0-0000-7000-8000-000000000001"

    private fun writeConfig(path: Path) {
        val json = """
            {
              "schema_version": "strategy-config-v1",
              "account_id": "$accountId",
              "descriptor": { "name": "baseline-elo-form", "version": "v-archive" },
              "params": {
                "elo_initial_rating": "1500",
                "elo_k_factor": "20",
                "elo_home_advantage": "60",
                "form_window": 5,
                "form_weight": "0.3",
                "rest_days_cap": 7,
                "rest_weight": "0.1",
                "draw_probability": "0.25",
                "min_edge": "0.05",
                "quote_bookmaker": "MARKET_AVG"
              }
            }
        """.trimIndent()
        // UTF-8 с BOM: CLI обязан снять BOM перед строгим JSON-разбором.
        Files.write(
            path,
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
                json.toByteArray(StandardCharsets.UTF_8),
        )
    }

    private fun prepareArchive(): Path {
        val archive = tempDir.resolve("archive")
        Files.createDirectories(archive.resolve("1819"))
        Files.createDirectories(archive.resolve("2425"))
        Files.write(archive.resolve("1819/E0.csv"), FeedTestSupport.fixtureBytes("E0-1819-sample.csv"))
        Files.write(archive.resolve("2425/E0.csv"), FeedTestSupport.fixtureBytes("E0-2425-sample.csv"))
        return archive
    }

    private fun runCli(archive: Path, output: Path, config: Path) {
        ArchiveRunCli.main(
            arrayOf(
                "--archive-dir", archive.toString(),
                "--output-dir", output.toString(),
                "--strategy-config", config.toString(),
                "--generated-at", "2026-12-25T12:00:00Z",
                "--report-id", "archive-report-1",
                "--seasons", "1819,2425",
                "--league", "E0",
                "--account-id", accountId,
                "--genesis-at", "2018-07-01T00:00:00Z",
                "--bankroll", "300000",
                "--staking-fraction", "0.015",
                "--lookback-hours", "72",
                "--settlement-offset-hours", "48",
                "--policy-version", "flat-archive-v1",
                "--constitution-version", "minimal-v1",
                "--seed", "0",
                "--replicates", "10",
            ),
        )
    }

    @Test
    fun `пакетный прогон пишет детерминированные отчёты по нескольким сезонам`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("strategy-config.json")
        writeConfig(config)
        val out1 = tempDir.resolve("out-1")
        val out2 = tempDir.resolve("out-2")

        runCli(archive, out1, config)
        runCli(archive, out2, config)

        listOf("replay-summary.json", "validation-report.json", "coverage-report.json").forEach { name ->
            val first = Files.readString(out1.resolve(name))
            val second = Files.readString(out2.resolve(name))
            assertEquals(first, second, "$name должен быть детерминирован")
            assertTrue(first.isNotBlank())
        }

        val summary = Files.readString(out1.resolve("replay-summary.json"))
        val seasons = JsonPath.read<List<String>>(summary, "$.seasons")
        assertEquals(listOf("1819", "2425"), seasons)

        val validationJson = Files.readString(out1.resolve("validation-report.json"))
        val report = ValidationReportJson.decode(validationJson)
        assertEquals(listOf("1819", "2425"), report.input.seasons)
        assertEquals("v-archive", report.input.strategyVersion)
        assertTrue(report.producesEvidence)

        val coverageJson = Files.readString(out1.resolve("coverage-report.json"))
        assertEquals("coverage-report-v1", JsonPath.read<String>(coverageJson, "$.schema_version"))
        val coveredSeasons = JsonPath.read<List<String>>(coverageJson, "$.season_clv[*].season")
        assertEquals(listOf("1819", "2425"), coveredSeasons)

        val rawFiles = Files.list(out1.resolve("source/raw")).use { it.toList() }
        assertEquals(2, rawFiles.size)
    }
}

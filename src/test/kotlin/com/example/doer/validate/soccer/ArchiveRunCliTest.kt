package com.example.doer.validate.soccer

import com.example.doer.feed.soccer.FeedTestSupport
import com.example.doer.validate.soccer.ArchiveRunCli
import com.example.doer.validate.internal.adapter.outbound.json.ValidationReportJson
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit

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

    private fun writeTotalsConfig(path: Path) {
        val json = """
            {
              "schema_version": "strategy-config-v1",
              "account_id": "$accountId",
              "descriptor": { "name": "totals-poisson-ou25", "version": "v-totals-archive" },
              "params": {
                "window_matches": 10,
                "smoothing_matches": "5",
                "home_factor": "1.10",
                "min_edge": "0.05",
                "quote_bookmaker": "MARKET_AVG"
              }
            }
        """.trimIndent()
        Files.writeString(path, json, StandardCharsets.UTF_8)
    }

    private fun prepareArchive(): Path {
        val archive = tempDir.resolve("archive")
        Files.createDirectories(archive.resolve("1819"))
        Files.createDirectories(archive.resolve("2425"))
        Files.write(archive.resolve("1819/E0.csv"), FeedTestSupport.fixtureBytes("E0-1819-sample.csv"))
        Files.write(archive.resolve("2425/E0.csv"), FeedTestSupport.fixtureBytes("E0-2425-sample.csv"))
        return archive
    }

    private fun runCli(
        archive: Path,
        output: Path,
        config: Path,
        outputFlag: String = "--output-dir",
        stakingPolicy: String = "flat-fraction",
        stakingVersion: String = "archive-v1",
        fraction: String = "0.015",
    ) {
        ArchiveRunCli.main(
            arrayOf(
                "--archive-dir", archive.toString(),
                outputFlag, output.toString(),
                "--strategy-config", config.toString(),
                "--report-id", "archive-report-1",
                "--seasons", "1819,2425",
                "--league", "E0",
                "--account-id", accountId,
                "--genesis-at", "2018-07-01T00:00:00Z",
                "--bankroll", "300000",
                "--staking-policy", stakingPolicy,
                "--staking-version", stakingVersion,
                "--staking-param", "fraction_of_available=$fraction",
                "--lookback-hours", "72",
                "--settlement-offset-hours", "48",
                "--policy-version", "flat-archive-v1",
                "--constitution-version", "minimal-v1",
                "--seed", "0",
                "--replicates", "10",
            ),
        )
    }

    private fun withoutGeneratedAt(json: String): String =
        json.replace(Regex("\"generated_at\": \"[^\"]+\""), "\"generated_at\": \"<system>\"")

    @Test
    fun `пакетный прогон пишет детерминированные отчёты по нескольким сезонам`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("strategy-config.json")
        writeConfig(config)
        val out1 = tempDir.resolve("out-1")
        val out2 = tempDir.resolve("out-2")

        val before = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        runCli(archive, out1, config)
        runCli(archive, out2, config)
        val after = Instant.now().truncatedTo(ChronoUnit.SECONDS)

        listOf("replay-summary.json", "coverage-report.json").forEach { name ->
            val first = Files.readString(out1.resolve(name))
            val second = Files.readString(out2.resolve(name))
            assertEquals(first, second, "$name должен быть детерминирован")
            assertTrue(first.isNotBlank())
        }
        assertEquals(
            withoutGeneratedAt(Files.readString(out1.resolve("validation-report.json"))),
            withoutGeneratedAt(Files.readString(out2.resolve("validation-report.json"))),
            "validation-report.json должен совпадать кроме системного generated_at",
        )

        val summary = Files.readString(out1.resolve("replay-summary.json"))
        val seasons = JsonPath.read<List<String>>(summary, "$.seasons")
        assertEquals(listOf("1819", "2425"), seasons)

        val validationJson = Files.readString(out1.resolve("validation-report.json"))
        val report = ValidationReportJson.decode(validationJson)
        assertEquals(listOf("1819", "2425"), report.input.seasons)
        assertEquals("v-archive", report.input.strategyVersion)
        assertTrue(report.producesEvidence)
        assertFalse(report.generatedAt.isBefore(before))
        assertFalse(report.generatedAt.isAfter(after))

        val coverageJson = Files.readString(out1.resolve("coverage-report.json"))
        assertEquals("coverage-report-v1", JsonPath.read<String>(coverageJson, "$.schema_version"))
        val coveredSeasons = JsonPath.read<List<String>>(coverageJson, "$.season_clv[*].season")
        assertEquals(listOf("1819", "2425"), coveredSeasons)

        val rawFiles = Files.list(out1.resolve("source/raw")).use { it.toList() }
        assertEquals(2, rawFiles.size)
    }

    @Test
    fun `режим runs-dir создаёт уникальные версии с системной датой и временем в имени`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("strategy-config.json")
        writeConfig(config)
        val runsDir = tempDir.resolve("runs")

        val before = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        runCli(archive, runsDir, config, outputFlag = "--runs-dir")
        runCli(archive, runsDir, config, outputFlag = "--runs-dir")
        val after = Instant.now().truncatedTo(ChronoUnit.SECONDS)

        val names = Files.list(runsDir).use { stream ->
            stream.filter { Files.isDirectory(it) }
                .map { it.fileName.toString() }
                .sorted()
                .toList()
        }
        assertEquals(2, names.size, "две версии должны сохраняться отдельно")
        val pattern = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}-\\d{2}-\\d{2}Z(-\\d+)?$")
        names.forEach { assertTrue(pattern.matches(it), "имя версии без системной даты/времени: $it") }
        val first = runsDir.resolve(names[0])
        val second = runsDir.resolve(names[1])
        listOf(
            "replay-summary.json",
            "validation-report.json",
            "coverage-report.json",
            "strategy-config.json",
            "run-manifest.json",
        ).forEach { name ->
            assertTrue(Files.exists(first.resolve(name)), "нет $name в первой версии")
            assertTrue(Files.exists(second.resolve(name)), "нет $name во второй версии")
        }
        assertTrue(Files.notExists(first.resolve("source")), "raw-сырьё не дублируется в runs-dir")
        assertEquals(
            withoutGeneratedAt(Files.readString(first.resolve("validation-report.json"))),
            withoutGeneratedAt(Files.readString(second.resolve("validation-report.json"))),
        )

        val manifest = Files.readString(first.resolve("run-manifest.json"))
        assertEquals("archive-run-manifest-v2", JsonPath.read<String>(manifest, "$.schema_version"))
        assertEquals(listOf("1819", "2425"), JsonPath.read<List<String>>(manifest, "$.seasons"))
        assertEquals("flat-fraction", JsonPath.read<String>(manifest, "$.staking_policy.name"))
        assertEquals("archive-v1", JsonPath.read<String>(manifest, "$.staking_policy.version"))
        assertEquals(
            "0.015",
            JsonPath.read<String>(manifest, "$.staking_policy.params.fraction_of_available"),
        )
        assertEquals(2, JsonPath.read<List<Any>>(manifest, "$.inputs").size)
        assertEquals(
            listOf("coverage-report.json", "replay-summary.json", "strategy-config.json", "validation-report.json"),
            JsonPath.read<List<String>>(manifest, "$.outputs"),
        )
        val manifestTime = Instant.parse(JsonPath.read<String>(manifest, "$.generated_at"))
        assertFalse(manifestTime.isBefore(before))
        assertFalse(manifestTime.isAfter(after))
        val base = names[0].replace(Regex("-\\d+$"), "")
        assertEquals(base, manifestTime.toString().replace(":", "-"))
    }

    @Test
    fun `устаревший флаг generated-at отклоняется`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("strategy-config.json")
        writeConfig(config)
        val error = assertThrows(IllegalArgumentException::class.java) {
            ArchiveRunCli.main(
                arrayOf(
                    "--archive-dir", archive.toString(),
                    "--output-dir", tempDir.resolve("out").toString(),
                    "--strategy-config", config.toString(),
                    "--generated-at", "2026-12-25T12:00:00Z",
                    "--season", "2425",
                    "--account-id", accountId,
                    "--genesis-at", "2018-07-01T00:00:00Z",
                    "--bankroll", "300000",
                    "--staking-policy", "flat-fraction",
                    "--staking-param", "fraction_of_available=0.015",
                    "--lookback-hours", "72",
                    "--settlement-offset-hours", "48",
                    "--policy-version", "flat-archive-v1",
                    "--constitution-version", "minimal-v1",
                ),
            )
        }
        assertTrue(error.message.orEmpty().contains("--generated-at"))
    }

    private fun stakingArgs(
        archive: Path,
        config: Path,
        policy: String,
        params: List<String>,
    ): Array<String> = buildList {
        addAll(
            listOf(
                "--archive-dir", archive.toString(),
                "--output-dir", tempDir.resolve("staking-out").toString(),
                "--strategy-config", config.toString(),
                "--seasons", "2425",
                "--account-id", accountId,
                "--genesis-at", "2018-07-01T00:00:00Z",
                "--bankroll", "300000",
                "--staking-policy", policy,
                "--lookback-hours", "72",
                "--settlement-offset-hours", "48",
                "--policy-version", "flat-archive-v1",
                "--constitution-version", "minimal-v1",
            ),
        )
        params.forEach { add("--staking-param"); add(it) }
    }.toTypedArray()

    @Test
    fun `staking policy задаётся по имени, неизвестная политика и невалидные параметры отклоняются`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("strategy-config.json")
        writeConfig(config)

        val unknown = assertThrows(IllegalArgumentException::class.java) {
            ArchiveRunCli.main(stakingArgs(archive, config, "martingale", listOf("multiplier=2.0")))
        }
        assertTrue(unknown.message.orEmpty().contains("неизвестная StakingPolicy"))

        val invalid = assertThrows(IllegalArgumentException::class.java) {
            ArchiveRunCli.main(
                stakingArgs(archive, config, "flat-fraction", listOf("fraction_of_available=1.5")),
            )
        }
        assertTrue(invalid.message.orEmpty().contains("fraction_of_available"))

        val oldFlag = assertThrows(IllegalArgumentException::class.java) {
            ArchiveRunCli.main(
                stakingArgs(archive, config, "flat-fraction", emptyList()) +
                    arrayOf("--staking-fraction", "0.015"),
            )
        }
        assertTrue(oldFlag.message.orEmpty().contains("--staking-fraction"))
        assertTrue(Files.notExists(tempDir.resolve("staking-out")), "неудачный запуск не создаёт output-dir")
    }

    @Test
    fun `totals стратегия выбирается по имени конфигурации в runs-dir`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("totals-config.json")
        writeTotalsConfig(config)
        val runsDir = tempDir.resolve("runs-totals")

        runCli(archive, runsDir, config, outputFlag = "--runs-dir")

        val runDir = Files.list(runsDir).use { it.toList() }.single()
        val summary = Files.readString(runDir.resolve("replay-summary.json"))
        assertEquals("totals-poisson-ou25", JsonPath.read<String>(summary, "$.strategy"))
        assertEquals("v-totals-archive", JsonPath.read<String>(summary, "$.strategy_version"))
        assertEquals(true, JsonPath.read<Boolean>(summary, "$.produces_evidence"))

        val validation = ValidationReportJson.decode(
            Files.readString(runDir.resolve("validation-report.json")),
        )
        assertEquals("v-totals-archive", validation.input.strategyVersion)
        assertTrue(validation.producesEvidence)

        val manifest = Files.readString(runDir.resolve("run-manifest.json"))
        assertEquals("totals-poisson-ou25", JsonPath.read<String>(manifest, "$.strategy.name"))
        assertEquals("v-totals-archive", JsonPath.read<String>(manifest, "$.strategy.version"))
        assertEquals("strategy-config-v1", JsonPath.read<String>(manifest, "$.strategy.config_schema_version"))

        val storedConfig = Files.readString(runDir.resolve("strategy-config.json"))
        assertEquals("totals-poisson-ou25", JsonPath.read<String>(storedConfig, "$.descriptor.name"))
        assertEquals("5", JsonPath.read<String>(storedConfig, "$.params.smoothing_matches"))
    }

    @Test
    fun `неизвестная стратегия отклоняется до создания runs-dir`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("unknown-config.json")
        Files.writeString(
            config,
            """
                {
                  "schema_version": "strategy-config-v1",
                  "account_id": "$accountId",
                  "descriptor": { "name": "unknown-strategy", "version": "v1" },
                  "params": {}
                }
            """.trimIndent(),
            StandardCharsets.UTF_8,
        )
        val runsDir = tempDir.resolve("runs-unknown")
        val error = assertThrows(IllegalArgumentException::class.java) {
            runCli(archive, runsDir, config, outputFlag = "--runs-dir")
        }
        assertTrue(error.message.orEmpty().contains("неизвестная стратегия"))
        assertTrue(Files.notExists(runsDir), "неудачный запуск не создаёт runs-dir")
    }

    @Test
    fun `политика fixed-flat-fraction выбирается по имени в runs-dir`() {
        val archive = prepareArchive()
        val config = tempDir.resolve("strategy-config.json")
        writeConfig(config)
        val runsDir = tempDir.resolve("runs-fixed")

        runCli(
            archive,
            runsDir,
            config,
            outputFlag = "--runs-dir",
            stakingPolicy = "fixed-flat-fraction",
            stakingVersion = "archive-v2",
            fraction = "0.02",
        )

        val runDir = Files.list(runsDir).use { it.toList() }.single()
        val summary = Files.readString(runDir.resolve("replay-summary.json"))
        assertEquals("fixed-flat-fraction", JsonPath.read<String>(summary, "$.staking_policy"))
        assertEquals("archive-v2", JsonPath.read<String>(summary, "$.staking_policy_version"))
        val manifest = Files.readString(runDir.resolve("run-manifest.json"))
        assertEquals("fixed-flat-fraction", JsonPath.read<String>(manifest, "$.staking_policy.name"))
        assertEquals("archive-v2", JsonPath.read<String>(manifest, "$.staking_policy.version"))
        assertEquals(
            "0.02",
            JsonPath.read<String>(manifest, "$.staking_policy.params.fraction_of_available"),
        )
    }
}

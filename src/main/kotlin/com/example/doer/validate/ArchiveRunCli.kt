package com.example.doer.validate

import com.example.doer.feed.ArchiveCsvFile
import com.example.doer.feed.CoverageReportJson
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import com.example.doer.shared.Money
import com.example.doer.strategy.BaselineStrategyConfigJson
import com.example.doer.validate.adapter.out.json.ValidationReportJson
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/**
 * Тонкий CLI архивного paper-прогона (`ADR-0030`, `ADR-0031`): читает CSV-файлы
 * архива, `strategy-config-v1` JSON и явные параметры прогона, пишет
 * `replay-summary.json`, `validation-report.json` и `coverage-report.json`.
 *
 * Поддерживаются два режима входа:
 * - `--season <id>` — плоский каталог `--archive-dir` с CSV (один сезон);
 * - `--seasons a,b,...` — подкаталоги сезонов `<archive-dir>/<id>` с CSV.
 * Полные архивные CSV предоставляются пользователем.
 */
object ArchiveRunCli {
    @JvmStatic
    fun main(args: Array<String>) {
        val values = parseArgs(args)
        val archiveDir = Path.of(values.getValue("archive-dir"))
        val outputDir = Path.of(values.getValue("output-dir"))
        Files.createDirectories(outputDir)
        val config = BaselineStrategyConfigJson.decode(
            Files.readString(Path.of(values.getValue("strategy-config"))).removePrefix("\uFEFF"),
        )
        val generatedAt = Instant.parse(values.getValue("generated-at"))
        val league = values["league"]
        val seasonArg = values["season"]
        val seasonsArg = values["seasons"]
        require((seasonArg == null) != (seasonsArg == null)) {
            "укажите ровно один из --season или --seasons"
        }
        val seasons: List<String>
        val files: List<ArchiveCsvFile>
        if (seasonArg != null) {
            val season = seasonArg.trim()
            require(season.isNotEmpty()) { "сезон не может быть пустым" }
            val csvFiles = csvFilesIn(archiveDir)
            require(csvFiles.isNotEmpty()) { "в $archiveDir нет CSV-файлов" }
            seasons = listOf(season)
            files = csvFiles.map { fileFor(it, season, league, generatedAt) }
        } else {
            val requested = seasonsArg!!.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            require(requested.isNotEmpty()) { "--seasons не содержит сезонов" }
            seasons = requested.sorted()
            files = seasons.flatMap { season ->
                require(!season.contains('/') && !season.contains('\\')) {
                    "некорректный идентификатор сезона: $season"
                }
                val seasonDir = archiveDir.resolve(season)
                require(Files.isDirectory(seasonDir)) { "нет каталога сезона: $seasonDir" }
                val csvFiles = csvFilesIn(seasonDir)
                require(csvFiles.isNotEmpty()) { "в $seasonDir нет CSV-файлов" }
                csvFiles.map { fileFor(it, season, league, generatedAt) }
            }
        }
        val request = ArchiveRunRequest(
            files = files,
            seasons = seasons,
            leagueCode = league,
            accountId = AccountId(values.getValue("account-id")),
            genesisAt = Instant.parse(values.getValue("genesis-at")),
            bankroll = Money(BigDecimal(values.getValue("bankroll"))),
            strategyConfig = config,
            stakingFraction = BigDecimal(values.getValue("staking-fraction")),
            lookbackHours = values.getValue("lookback-hours").toInt(),
            settlementOffsetHours = values.getValue("settlement-offset-hours").toInt(),
            reportId = values["report-id"] ?: Ids.newId().toString(),
            generatedAt = generatedAt,
            policyVersion = values.getValue("policy-version"),
            constitutionVersion = values.getValue("constitution-version"),
            sourceFilesDir = outputDir.resolve("source"),
            bootstrapSeed = values["seed"]?.toLong() ?: 0L,
            bootstrapReplicates = values["replicates"]?.toInt() ?: 30,
        )
        val result = ArchiveRunner().run(request)
        val validation = result.validation
        val summary = buildString {
            appendLine("{")
            appendLine("  \"seasons\": [${seasons.joinToString(", ") { quote(it) }}],")
            appendLine("  \"seeded_fixtures\": ${result.seed.seededFixtures},")
            appendLine("  \"seeded_teams\": ${result.seed.seededTeams},")
            appendLine("  \"seeded_rejected_rows\": ${result.seed.rejectedRows},")
            appendLine("  \"loaded_fixtures\": ${result.loadedFixtures},")
            appendLine("  \"quarantined\": ${result.loadQuarantined},")
            appendLine("  \"strategy\": ${quote(result.replay.strategy.name)},")
            appendLine("  \"strategy_version\": ${quote(result.replay.strategy.version)},")
            appendLine("  \"produces_evidence\": ${result.replay.producesEvidence},")
            appendLine("  \"bets_placed\": ${result.replay.betsPlaced},")
            appendLine("  \"bets_settled\": ${result.replay.betsSettled},")
            appendLine("  \"turnover\": ${quote(result.replay.turnover.units.toPlainString())},")
            appendLine("  \"pnl\": ${quote(result.replay.pnl.units.toPlainString())},")
            appendLine("  \"validation_status\": ${validation?.decision?.status?.let { quote(it.name) } ?: "null"},")
            appendLine(
                "  \"validation_strategy_version\": " +
                    "${validation?.input?.strategyVersion?.let { quote(it) } ?: "null"}",
            )
            appendLine("}")
        }
        Files.writeString(outputDir.resolve("replay-summary.json"), summary)
        if (validation != null) {
            Files.writeString(
                outputDir.resolve("validation-report.json"),
                ValidationReportJson.encode(validation) + "\n",
            )
        }
        Files.writeString(
            outputDir.resolve("coverage-report.json"),
            CoverageReportJson.encode(result.coverage),
        )
        println(summary)
    }

    private fun csvFilesIn(dir: Path): List<Path> {
        require(Files.isDirectory(dir)) { "нет каталога архива: $dir" }
        return Files.list(dir).use { stream ->
            stream.filter { it.fileName.toString().lowercase().endsWith(".csv") }
                .sorted()
                .toList()
        }
    }

    private fun fileFor(
        path: Path,
        season: String,
        league: String?,
        generatedAt: Instant,
    ): ArchiveCsvFile = ArchiveCsvFile(
        name = path.fileName.toString(),
        bytes = Files.readAllBytes(path),
        leagueCode = league,
        season = season,
        retrievedAt = generatedAt,
        url = "archive://$season/${path.fileName}",
    )

    private fun quote(value: String): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    private fun parseArgs(args: Array<String>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var index = 0
        while (index < args.size) {
            val key = args[index]
            require(key.startsWith("--")) { "ожидался флаг --key, получено $key" }
            require(index + 1 < args.size) { "нет значения для $key" }
            result[key.removePrefix("--")] = args[index + 1]
            index += 2
        }
        return result
    }
}

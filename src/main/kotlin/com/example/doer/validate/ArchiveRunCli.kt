package com.example.doer.validate

import com.example.doer.feed.ArchiveCsvFile
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import com.example.doer.shared.Money
import com.example.doer.strategy.BaselineStrategyConfigJson
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/**
 * Тонкий CLI архивного paper-прогона (`ADR-0030`): читает CSV-файлы каталога,
 * `strategy-config-v1` JSON и явные параметры прогона, пишет сводку
 * `replay-summary.json`. Полные архивные CSV предоставляются пользователем.
 */
object ArchiveRunCli {
    @JvmStatic
    fun main(args: Array<String>) {
        val values = parseArgs(args)
        val archiveDir = Path.of(values.getValue("archive-dir"))
        val outputDir = Path.of(values.getValue("output-dir"))
        Files.createDirectories(outputDir)
        val config = BaselineStrategyConfigJson.decode(
            Files.readString(Path.of(values.getValue("strategy-config"))),
        )
        val generatedAt = Instant.parse(values.getValue("generated-at"))
        val league = values["league"]
        val season = values.getValue("season")
        val files = Files.list(archiveDir).use { stream ->
            stream.filter { it.fileName.toString().lowercase().endsWith(".csv") }
                .sorted()
                .map { path ->
                    ArchiveCsvFile(
                        name = path.fileName.toString(),
                        bytes = Files.readAllBytes(path),
                        leagueCode = league,
                        season = season,
                        retrievedAt = generatedAt,
                        url = "archive://${path.fileName}",
                    )
                }
                .toList()
        }
        val request = ArchiveRunRequest(
            files = files,
            seasons = listOf(season),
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
            appendLine("  \"seeded_fixtures\": ${result.seed.seededFixtures},")
            appendLine("  \"loaded_fixtures\": ${result.loadedFixtures},")
            appendLine("  \"quarantined\": ${result.loadQuarantined},")
            appendLine("  \"strategy\": \"${result.replay.strategy.name}\",")
            appendLine("  \"strategy_version\": \"${result.replay.strategy.version}\",")
            appendLine("  \"produces_evidence\": ${result.replay.producesEvidence},")
            appendLine("  \"bets_placed\": ${result.replay.betsPlaced},")
            appendLine("  \"bets_settled\": ${result.replay.betsSettled},")
            appendLine("  \"turnover\": \"${result.replay.turnover.units.toPlainString()}\",")
            appendLine("  \"pnl\": \"${result.replay.pnl.units.toPlainString()}\",")
            appendLine("  \"validation_status\": ${validation?.decision?.status?.let { "\"$it\"" } ?: "null"},")
            appendLine("  \"validation_strategy_version\": ${validation?.input?.strategyVersion?.let { "\"$it\"" } ?: "null"}")
            appendLine("}")
        }
        Files.writeString(outputDir.resolve("replay-summary.json"), summary)
        println(summary)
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

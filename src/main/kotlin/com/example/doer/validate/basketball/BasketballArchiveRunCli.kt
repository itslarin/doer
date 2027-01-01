package com.example.doer.validate.basketball

import com.example.doer.validate.basketball.internal.adapter.outbound.json.BasketballValidationReportJson
import com.example.doer.feed.basketball.BasketballCoverageReportJson
import com.example.doer.strategy.basketball.BasketballStrategyConfigs
import com.example.doer.risk.RiskConstitutionJson
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.StakingDescriptor
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant

/**
 * CLI бумажного прогона `MVP-0b` (`REQ-VALIDATE-016`): явные
 * аргументы, системное UTC-время генерации, запись отчётов и копий сырья с sha256.
 * Невалидная конфигурация отклоняется до загрузки архива и создания output-dir.
 */
object BasketballArchiveRunCli {
    data class Output(
        val result: BasketballArchiveRunResult,
        val outputDir: Path,
    )

    fun run(args: Array<String>): Output {
        val options = parse(args)
        val archiveDir = Path.of(options.require("--archive-dir"))
        val outputDir = Path.of(options.require("--output-dir"))
        val strategyConfig = BasketballStrategyConfigs.decode(
            Files.readString(Path.of(options.require("--strategy-config"))),
        )
        val constitution = RiskConstitutionJson.decode(
            Files.readString(Path.of(options.require("--constitution"))),
        )
        val accountId = AccountId(options.require("--account-id"))
        val stakingPolicy = AccountStakingPolicyConfig(
            accountId = accountId,
            descriptor = StakingDescriptor(
                name = options.require("--staking-policy"),
                version = options.require("--staking-version"),
            ),
            params = options.params("--staking-param").ifEmpty {
                throw IllegalArgumentException("нужен хотя бы один --staking-param key=value")
            }.associate { entry ->
                val parts = entry.split('=', limit = 2)
                require(parts.size == 2) { "параметр политики должен быть key=value: $entry" }
                parts[0] to parts[1]
            },
        )
        val generatedAt = Instant.now()
        val eventsPath = archiveDir.resolve("events.csv")
        val oddsPath = archiveDir.resolve("closing_odds.csv")
        require(Files.isRegularFile(eventsPath)) { "нет файла $eventsPath" }
        require(Files.isRegularFile(oddsPath)) { "нет файла $oddsPath" }
        val request = BasketballArchiveRunRequest(
            reportId = options.get("--report-id") ?: "basketball-$generatedAt",
            generatedAt = generatedAt,
            accountId = accountId,
            bankroll = Money.of(options.require("--bankroll")),
            genesisAt = Instant.parse(options.require("--genesis-at")),
            seasons = options.require("--seasons").split(',').map { it.trim() }.filter { it.isNotEmpty() },
            strategyConfig = strategyConfig,
            stakingPolicy = stakingPolicy,
            constitution = constitution,
            settlementOffsetHours = options.require("--settlement-offset-hours").toInt(),
            bootstrapSeed = options.get("--bootstrap-seed")?.toLong() ?: 0L,
            bootstrapReplicates = options.get("--bootstrap-replicates")?.toInt() ?: 1_000,
            policyVersion = options.require("--policy-version"),
            constitutionVersion = options.require("--constitution-version"),
        )
        val result = BasketballArchiveRunner().run(
            eventsCsv = Files.readAllBytes(eventsPath),
            closingOddsCsv = Files.readAllBytes(oddsPath),
            request = request,
        )
        Files.createDirectories(outputDir)
        Files.writeString(
            outputDir.resolve("basketball-validation-report.json"),
            BasketballValidationReportJson.encode(result.report),
        )
        Files.writeString(
            outputDir.resolve("basketball-coverage-report.json"),
            BasketballCoverageReportJson.encode(result.coverage),
        )
        val sourceDir = outputDir.resolve("source")
        Files.createDirectories(sourceDir)
        val hashes = mutableListOf<String>()
        Files.list(archiveDir).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.fileName.toString() != "sha256sums.txt" }
                .sorted()
                .forEach { file ->
                    val target = sourceDir.resolve(file.fileName)
                    val bytes = Files.readAllBytes(file)
                    Files.write(target, bytes)
                    hashes += "${sha256(bytes)}  ${file.fileName}"
                }
        }
        Files.writeString(sourceDir.resolve("sha256sums.txt"), hashes.joinToString("\n") + "\n")
        return Output(result, outputDir)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val output = run(args)
            val report = output.result.report
            println(
                "basketball MVP-0b: bets=${report.replay.betsPlaced}, settled=${report.replay.betsSettled}, " +
                    "push=${report.replay.push}, ROI=${report.replay.roi ?: "null"}, " +
                    "research_only=true, gate_m1_evidence=false, output=${output.outputDir}",
            )
        } catch (error: Exception) {
            System.err.println("ошибка basketball run: ${error.message}")
            kotlin.system.exitProcess(1)
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private class ParsedOptions(private val single: Map<String, String>, private val repeated: Map<String, List<String>>) {
        fun get(name: String): String? = single[name]
        fun require(name: String): String = single[name] ?: throw IllegalArgumentException("не задан обязательный аргумент $name")
        fun params(name: String): List<String> = repeated[name].orEmpty()
    }

    private fun parse(args: Array<String>): ParsedOptions {
        val single = LinkedHashMap<String, String>()
        val repeated = LinkedHashMap<String, MutableList<String>>()
        var index = 0
        while (index < args.size) {
            val name = args[index]
            require(name.startsWith("--")) { "ожидался аргумент --name, получено '$name'" }
            require(index + 1 < args.size) { "нет значения для $name" }
            val value = args[index + 1]
            if (name == "--staking-param") {
                repeated.getOrPut(name) { mutableListOf() } += value
            } else {
                require(single.put(name, value) == null) { "дублирующийся аргумент $name" }
            }
            index += 2
        }
        return ParsedOptions(single, repeated)
    }
}

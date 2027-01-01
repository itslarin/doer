package com.example.doer.validate.football

import com.example.doer.feed.football.ArchiveCsvFile
import com.example.doer.feed.football.CoverageReportJson
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import com.example.doer.shared.Money
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.DefaultStakingPolicyFactory
import com.example.doer.staking.StakingDescriptor
import com.example.doer.strategy.football.StrategyConfig
import com.example.doer.strategy.football.StrategyConfigJson
import com.example.doer.validate.adapter.outbound.json.ValidationReportJson
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Тонкий CLI архивного paper-прогона (`ADR-0030`): читает CSV-файлы архива, `strategy-config-v1` JSON
 * (`baseline-elo-form` или `totals-poisson-ou25`), явные параметры
 * `StakingPolicy` и прогона, пишет `replay-summary.json`,
 * `validation-report.json` и `coverage-report.json`.
 *
 * Режимы входа:
 * - `--season <id>` — плоский каталог `--archive-dir` с CSV (один сезон);
 * - `--seasons a,b,...` — подкаталоги сезонов `<archive-dir>/<id>` с CSV.
 * Режимы выхода:
 * - `--output-dir <dir>` — явный каталог (legacy, пишет `source/` с сырьём);
 * - `--runs-dir <dir>` — версионируемый репозиторий прогонов: создаётся
 *   подкаталог с системными датой и временем UTC `<timestamp>` (при совпадении —
 *   суффикс `-2`, `-3`, …), в нём — отчёты, копия `strategy-config.json` и
 *   `run-manifest.json`; сырьё не дублируется (архив и sha256 — в репо).
 * Время генерации всегда системное (`Instant.now()`); `--generated-at` удалён.
 * StakingPolicy задаётся по имени: `--staking-policy <name>`,
 * `--staking-version <ver>` (опционально, по умолчанию `archive`) и повторяемые
 * `--staking-param key=value`; политика создаётся штатной
 * `DefaultStakingPolicyFactory` и валидируется до загрузки архива.
 * Полные архивные CSV предоставляются пользователем.
 */
object ArchiveRunCli {
    const val RUN_MANIFEST_SCHEMA = "archive-run-manifest-v2"
    private val RUN_DIR_TIME: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH-mm-ss'Z'").withZone(ZoneOffset.UTC)

    @JvmStatic
    fun main(args: Array<String>) {
        val values = parseArgs(args)
        require("generated-at" !in values) {
            "--generated-at удалён: время генерации берётся системное (UTC)"
        }
        require("staking-fraction" !in values) {
            "--staking-fraction удалён: используйте --staking-policy flat-fraction " +
                "--staking-param fraction_of_available=<доля>"
        }
        val archiveDirValue = values.required("archive-dir")
        val archiveDir = Path.of(archiveDirValue)
        // Время фиксируется один раз на прогон: отчёты, retrievedAt, манифест и
        // имя каталога версии используют одно и то же системное UTC-время.
        val generatedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val outputDirArg = values.single("output-dir")
        val runsDirArg = values.single("runs-dir")
        require((outputDirArg == null) != (runsDirArg == null)) {
            "укажите ровно один из --output-dir или --runs-dir"
        }
        val configPath = Path.of(values.required("strategy-config"))
        val configText = Files.readString(configPath).removePrefix("\uFEFF")
        val config = StrategyConfigJson.decode(configText)
        val league = values.single("league")
        val seasonArg = values.single("season")
        val seasonsArg = values.single("seasons")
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
        val accountId = AccountId(values.required("account-id"))
        val stakingPolicy = stakingPolicy(
            values = values,
            accountId = accountId,
        )
        // Fail fast до создания каталога версии и загрузки архива.
        DefaultStakingPolicyFactory().create(stakingPolicy)

        val reportId = values.single("report-id") ?: Ids.newId().toString()
        val seed = values.single("seed")?.toLong() ?: 0L
        val replicates = values.single("replicates")?.toInt() ?: 30
        val runsMode = runsDirArg != null
        val outputDir: Path
        if (runsMode) {
            val runsDir = Path.of(runsDirArg!!)
            Files.createDirectories(runsDir)
            outputDir = createRunDir(runsDir, generatedAt)
        } else {
            outputDir = Path.of(outputDirArg!!)
            Files.createDirectories(outputDir)
        }
        val sourceDir = if (runsMode) {
            Files.createTempDirectory("doer-archive-source-")
        } else {
            outputDir.resolve("source")
        }
        val request = ArchiveRunRequest(
            files = files,
            seasons = seasons,
            leagueCode = league,
            accountId = accountId,
            genesisAt = Instant.parse(values.required("genesis-at")),
            bankroll = Money(BigDecimal(values.required("bankroll"))),
            strategyConfig = config,
            stakingPolicy = stakingPolicy,
            lookbackHours = values.required("lookback-hours").toInt(),
            settlementOffsetHours = values.required("settlement-offset-hours").toInt(),
            reportId = reportId,
            generatedAt = generatedAt,
            policyVersion = values.required("policy-version"),
            constitutionVersion = values.required("constitution-version"),
            sourceFilesDir = sourceDir,
            bootstrapSeed = seed,
            bootstrapReplicates = replicates,
        )
        val result = try {
            ArchiveRunner().run(request)
        } finally {
            if (runsMode) deleteRecursively(sourceDir)
        }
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
            appendLine("  \"staking_policy\": ${quote(stakingPolicy.descriptor.name)},")
            appendLine("  \"staking_policy_version\": ${quote(stakingPolicy.descriptor.version)},")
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
        if (runsMode) {
            Files.writeString(outputDir.resolve("strategy-config.json"), configText)
            Files.writeString(
                outputDir.resolve("run-manifest.json"),
                manifestJson(
                    generatedAt = generatedAt,
                    reportId = reportId,
                    archiveDir = archiveDirValue,
                    seasons = seasons,
                    league = league,
                    config = config,
                    stakingPolicy = stakingPolicy,
                    values = values,
                    files = files,
                    seed = seed,
                    replicates = replicates,
                ),
            )
        }
        println(summary)
    }

    private fun stakingPolicy(
        values: Map<String, List<String>>,
        accountId: AccountId,
    ): AccountStakingPolicyConfig {
        val name = values.required("staking-policy").trim()
        val version = values.single("staking-version")?.trim() ?: "archive"
        val rawParams = values["staking-param"].orEmpty()
        val params = LinkedHashMap<String, String>()
        for (raw in rawParams) {
            require(raw.contains('=')) {
                "--staking-param должен быть key=value: '$raw'"
            }
            val key = raw.substringBefore('=').trim()
            val value = raw.substringAfter('=').trim()
            require(key.isNotEmpty() && value.isNotEmpty()) {
                "--staking-param должен быть key=value: '$raw'"
            }
            require(!params.containsKey(key)) {
                "--staking-param '$key' указан несколько раз"
            }
            params[key] = value
        }
        return AccountStakingPolicyConfig(
            accountId = accountId,
            descriptor = StakingDescriptor(name = name, version = version),
            params = params,
        )
    }

    private fun createRunDir(runsDir: Path, generatedAt: Instant): Path {
        val base = RUN_DIR_TIME.format(generatedAt)
        var attempt = 1
        while (true) {
            val name = if (attempt == 1) base else "$base-${attempt}"
            val candidate = runsDir.resolve(name)
            try {
                return Files.createDirectory(candidate)
            } catch (_: java.nio.file.FileAlreadyExistsException) {
                attempt++
            }
        }
    }

    private fun manifestJson(
        generatedAt: Instant,
        reportId: String,
        archiveDir: String,
        seasons: List<String>,
        league: String?,
        config: StrategyConfig,
        stakingPolicy: AccountStakingPolicyConfig,
        values: Map<String, List<String>>,
        files: List<ArchiveCsvFile>,
        seed: Long,
        replicates: Int,
    ): String = buildString {
        appendLine("{")
        appendLine("  \"schema_version\": ${quote(RUN_MANIFEST_SCHEMA)},")
        appendLine("  \"generated_at\": ${quote(generatedAt.toString())},")
        appendLine("  \"report_id\": ${quote(reportId)},")
        appendLine("  \"archive_dir\": ${quote(archiveDir)},")
        appendLine("  \"seasons\": [${seasons.joinToString(", ") { quote(it) }}],")
        appendLine("  \"league\": ${league?.let { quote(it) } ?: "null"},")
        appendLine("  \"strategy\": {")
        appendLine("    \"name\": ${quote(config.descriptor.name)},")
        appendLine("    \"version\": ${quote(config.descriptor.version)},")
        appendLine("    \"config_schema_version\": ${quote(config.schemaVersion)},")
        appendLine("    \"config_file\": ${quote("strategy-config.json")}")
        appendLine("  },")
        appendLine("  \"staking_policy\": {")
        appendLine("    \"name\": ${quote(stakingPolicy.descriptor.name)},")
        appendLine("    \"version\": ${quote(stakingPolicy.descriptor.version)},")
        appendLine("    \"params\": {")
        val paramEntries = stakingPolicy.params.toSortedMap().entries.toList()
        paramEntries.forEachIndexed { index, (key, value) ->
            val comma = if (index == paramEntries.lastIndex) "" else ","
            appendLine("      ${quote(key)}: ${quote(value)}$comma")
        }
        appendLine("    }")
        appendLine("  },")
        appendLine("  \"parameters\": {")
        appendLine("    \"account_id\": ${quote(values.required("account-id"))},")
        appendLine("    \"genesis_at\": ${quote(values.required("genesis-at"))},")
        appendLine("    \"bankroll\": ${quote(values.required("bankroll"))},")
        appendLine("    \"lookback_hours\": ${values.required("lookback-hours").toInt()},")
        appendLine("    \"settlement_offset_hours\": ${values.required("settlement-offset-hours").toInt()},")
        appendLine("    \"policy_version\": ${quote(values.required("policy-version"))},")
        appendLine("    \"constitution_version\": ${quote(values.required("constitution-version"))},")
        appendLine("    \"bootstrap_seed\": $seed,")
        appendLine("    \"bootstrap_replicates\": $replicates")
        appendLine("  },")
        appendLine("  \"inputs\": [")
        files.forEachIndexed { index, file ->
            val comma = if (index == files.lastIndex) "" else ","
            appendLine(
                "    {\"season\": ${quote(file.season.orEmpty())}, " +
                    "\"file\": ${quote(file.name)}, " +
                    "\"sha256\": ${quote(sha256(file.bytes))}}$comma",
            )
        }
        appendLine("  ],")
        appendLine(
            "  \"outputs\": [" +
                listOf(
                    "coverage-report.json",
                    "replay-summary.json",
                    "strategy-config.json",
                    "validation-report.json",
                ).joinToString(", ") { quote(it) } + "]",
        )
        appendLine("}")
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

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { path ->
                runCatching { Files.deleteIfExists(path) }
            }
        }
    }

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

    private fun parseArgs(args: Array<String>): Map<String, List<String>> {
        val result = LinkedHashMap<String, MutableList<String>>()
        var index = 0
        while (index < args.size) {
            val key = args[index]
            require(key.startsWith("--")) { "ожидался флаг --key, получено $key" }
            require(index + 1 < args.size) { "нет значения для $key" }
            result.getOrPut(key.removePrefix("--")) { mutableListOf() } += args[index + 1]
            index += 2
        }
        return result
    }

    private fun Map<String, List<String>>.single(key: String): String? {
        val list = this[key] ?: return null
        require(list.size == 1) { "флаг --$key указан несколько раз" }
        return list.single()
    }

    private fun Map<String, List<String>>.required(key: String): String =
        single(key) ?: throw IllegalArgumentException("не передан обязательный флаг --$key")
}

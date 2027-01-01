package com.example.doer.validate.internal.adapter.outbound.json

import com.example.doer.risk.PolicyCertificate
import com.example.doer.risk.Stratum
import com.example.doer.shared.AccountId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.MarketKey
import com.example.doer.validate.internal.domain.CalibrationEntry
import com.example.doer.validate.internal.domain.ClvEntry
import com.example.doer.validate.internal.domain.CoverageEntry
import com.example.doer.validate.internal.domain.DecisionStatus
import com.example.doer.validate.internal.domain.LookbackSensitivityEntry
import com.example.doer.validate.internal.domain.MarginMethod
import com.example.doer.validate.internal.domain.MetricSummary
import com.example.doer.validate.internal.domain.OffsetSensitivityEntry
import com.example.doer.validate.internal.domain.RefusalCode
import com.example.doer.validate.internal.domain.RefusalReason
import com.example.doer.validate.internal.domain.RoiEntry
import com.example.doer.validate.internal.domain.RoiScope
import com.example.doer.validate.internal.domain.SensitivityReport
import com.example.doer.validate.internal.domain.SizingMetrics
import com.example.doer.validate.internal.domain.StressEntry
import com.example.doer.validate.internal.domain.StressScenario
import com.example.doer.validate.internal.domain.ValidationConfiguration
import com.example.doer.validate.internal.domain.ValidationDecision
import com.example.doer.validate.internal.domain.ValidationInput
import com.example.doer.validate.internal.domain.ValidationReport
import java.math.BigDecimal
import java.time.Instant

/**
 * Детерминированная сериализация отчёта валидации в контракт
 * `validate-report.schema.json` (JSON Schema 2020-12, `validate-report-v1`).
 *
 * Дробные значения и деньги — строки `BigDecimal` в plain-нотации; массивы
 * упорядочены канонически (страта/метод/сезон/параметр/сценарий), поэтому
 * одинаковый отчёт даёт одинаковый JSON. `decode` — обратное преобразование для
 * round-trip проверки контракта.
 */
object ValidationReportJson {

    fun encode(report: ValidationReport): String = render(report.toJson())

    fun decode(json: String): ValidationReport {
        val root = Parser(json).parse().obj()
        val configuration = root.obj("configuration")
        val input = root.obj("input")
        return ValidationReport(
            schemaVersion = root.str("schema_version"),
            reportId = root.str("report_id"),
            generatedAt = Instant.parse(root.str("generated_at")),
            configuration = ValidationConfiguration(
                lookbackHours = configuration.int("lookback_hours"),
                settlementOffsetHours = configuration.int("settlement_offset_hours"),
                bootstrapSeed = configuration.long("bootstrap_seed"),
                bootstrapReplicates = configuration.int("bootstrap_replicates"),
            ),
            input = ValidationInput(
                accountId = AccountId(input.str("account_id")),
                policyVersion = input.str("policy_version"),
                constitutionVersion = input.str("constitution_version"),
                bankroll = input.decimal("bankroll"),
                strategyVersion = input.str("strategy_version"),
                seasons = input.list("seasons").map { it.str() },
                timezone = input.str("timezone"),
                missingTimeFixtures = input.int("missing_time_fixtures"),
            ),
            producesEvidence = root.bool("produces_evidence"),
            notice = root.str("notice"),
            calibration = root.list("calibration").map { it.obj().toCalibration() },
            clv = root.list("clv").map { it.obj().toClv() },
            roi = root.list("roi").map { it.obj().toRoi() },
            coverage = root.list("coverage").map { it.obj().toCoverage() },
            sensitivity = root.obj("sensitivity").toSensitivity(),
            sizing = root.obj("sizing").toSizing(),
            stress = root.list("stress").map { it.obj().toStress() },
            decision = root.obj("decision").toDecision(),
        )
    }

    // ---------- domain -> JSON tree (канонический порядок) ----------

    private fun ValidationReport.toJson(): Json.Obj = obj(
        "schema_version" to Json.Str(schemaVersion),
        "report_id" to Json.Str(reportId),
        "generated_at" to Json.Str(generatedAt.toString()),
        "configuration" to obj(
            "lookback_hours" to Json.Num(configuration.lookbackHours.toLong()),
            "settlement_offset_hours" to Json.Num(configuration.settlementOffsetHours.toLong()),
            "bootstrap_seed" to Json.Num(configuration.bootstrapSeed),
            "bootstrap_replicates" to Json.Num(configuration.bootstrapReplicates.toLong()),
        ),
        "input" to obj(
            "account_id" to Json.Str(input.accountId.value),
            "policy_version" to Json.Str(input.policyVersion),
            "constitution_version" to Json.Str(input.constitutionVersion),
            "bankroll" to decimal(input.bankroll),
            "strategy_version" to Json.Str(input.strategyVersion),
            "seasons" to Json.Arr(input.seasons.distinct().sorted().map { Json.Str(it) }),
            "timezone" to Json.Str(input.timezone),
            "missing_time_fixtures" to Json.Num(input.missingTimeFixtures.toLong()),
        ),
        "produces_evidence" to Json.Bool(producesEvidence),
        "notice" to Json.Str(notice),
        "calibration" to Json.Arr(
            calibration.sortedWith(compareBy({ it.market.ordinal }, { it.league }))
                .map { it.toJson() },
        ),
        "clv" to Json.Arr(
            clv.sortedWith(compareBy({ it.market.ordinal }, { it.league }, { it.method.ordinal }))
                .map { it.toJson() },
        ),
        "roi" to Json.Arr(
            roi.sortedWith(
                compareBy(
                    { it.market?.ordinal ?: -1 },
                    { it.league.orEmpty() },
                    { it.scope.ordinal },
                ),
            ).map { it.toJson() },
        ),
        "coverage" to Json.Arr(
            coverage.sortedWith(compareBy({ it.season }, { it.market.ordinal }))
                .map { it.toJson() },
        ),
        "sensitivity" to sensitivity.toJson(),
        "sizing" to sizing.toJson(),
        "stress" to Json.Arr(
            stress.sortedBy { it.scenario.ordinal }.map { it.toJson() },
        ),
        "decision" to decision.toJson(),
    )

    private fun CalibrationEntry.toJson(): Json.Obj = Json.Obj(
        listOfNotNull(
            "market" to Json.Str(market.name),
            "league" to Json.Str(league),
            "strategy_log_loss" to decimal(strategyLogLoss),
            "market_log_loss" to decimal(marketLogLoss),
            "n_bets" to Json.Num(nBets.toLong()),
            "calibration_failed" to Json.Bool(calibrationFailed),
            note?.let { "note" to Json.Str(it) },
        ),
    )

    private fun ClvEntry.toJson(): Json.Obj = obj(
        "market" to Json.Str(market.name),
        "league" to Json.Str(league),
        "method" to Json.Str(method.name),
        "summary" to summary.toJson(),
        "coverage_limited" to Json.Bool(coverageLimited),
    )

    private fun MetricSummary.toJson(): Json.Obj = obj(
        "mean" to decimal(mean),
        "ci_low" to decimal(ciLow),
        "ci_high" to decimal(ciHigh),
        "n_bets" to Json.Num(nBets.toLong()),
        "n_events" to Json.Num(nEvents.toLong()),
    )

    private fun RoiEntry.toJson(): Json.Obj = obj(
        "market" to (market?.let { Json.Str(it.name) } ?: Json.Null),
        "league" to (league?.let { Json.Str(it) } ?: Json.Null),
        "scope" to Json.Str(scope.name),
        "roi_net" to decimal(roiNet),
        "turnover" to decimal(turnover),
        "pnl" to decimal(pnl),
        "n_bets" to Json.Num(nBets.toLong()),
        "reference_only" to Json.Bool(referenceOnly),
    )

    private fun CoverageEntry.toJson(): Json.Obj = obj(
        "season" to Json.Str(season),
        "market" to Json.Str(market.name),
        "matches_total" to Json.Num(matchesTotal.toLong()),
        "matches_clv_eligible" to Json.Num(matchesClvEligible.toLong()),
        "clv_eligible_share" to decimal(clvEligibleShare),
        "excluded_from_clv_share" to decimal(excludedFromClvShare),
        "limited_coverage" to Json.Bool(limitedCoverage),
    )

    private fun SensitivityReport.toJson(): Json.Obj = obj(
        "lookback" to Json.Arr(
            lookback.sortedBy { it.hours }.map { it.toJson() },
        ),
        "settlement_offset" to Json.Arr(
            settlementOffset.sortedBy { it.hours }.map { it.toJson() },
        ),
    )

    private fun LookbackSensitivityEntry.toJson(): Json.Obj = obj(
        "hours" to Json.Num(hours.toLong()),
        "clv_shin" to clvShin.toJson(),
        "clv_proportional" to clvProportional.toJson(),
        "roi_net" to decimal(roiNet),
        "leak_suspected" to Json.Bool(leakSuspected),
        "baseline" to Json.Bool(baseline),
        "conservative" to Json.Bool(conservative),
    )

    private fun OffsetSensitivityEntry.toJson(): Json.Obj = obj(
        "hours" to Json.Num(hours.toLong()),
        "roi_net" to decimal(roiNet),
        "pnl" to decimal(pnl),
        "pending_bets" to Json.Num(pendingBets.toLong()),
        "leak_suspected" to Json.Bool(leakSuspected),
        "baseline" to Json.Bool(baseline),
        "conservative" to Json.Bool(conservative),
    )

    private fun SizingMetrics.toJson(): Json.Obj = obj(
        "prob_ruin" to decimal(probRuin),
        "prob_drawdown_gt_threshold" to decimal(probDrawdownGtThreshold),
        "drawdown_threshold" to decimal(drawdownThreshold),
        "max_required_stake" to decimal(maxRequiredStake),
        "cvar" to decimal(cvar),
        "n_simulations" to Json.Num(nSimulations.toLong()),
        "seed" to Json.Num(seed),
    )

    private fun StressEntry.toJson(): Json.Obj = obj(
        "scenario" to Json.Str(scenario.name),
        "metrics" to metrics.toJson(),
    )

    private fun ValidationDecision.toJson(): Json.Obj = obj(
        "status" to Json.Str(status.name),
        "reasons" to Json.Arr(
            reasons.sortedBy { it.code.ordinal }.map { it.toJson() },
        ),
        "certificate" to (certificate?.toJson() ?: Json.Null),
    )

    private fun RefusalReason.toJson(): Json.Obj = obj(
        "code" to Json.Str(code.name),
        "detail" to Json.Str(detail),
    )

    private fun PolicyCertificate.toJson(): Json.Obj = obj(
        "account_id" to Json.Str(accountId.value),
        "policy_version" to Json.Str(policyVersion),
        "constitution_version" to Json.Str(constitutionVersion),
        "bankroll" to decimal(bankroll),
        "issued_at" to Json.Str(issuedAt.toString()),
        "report_id" to Json.Str(reportId),
        "admitted_strata" to Json.Arr(
            admittedStrata.sortedWith(compareBy({ it.market.value }, { it.league }))
                .map { stratum ->
                    obj(
                        "market" to Json.Str(stratum.market.value),
                        "league" to Json.Str(stratum.league),
                    )
                },
        ),
    )

    // ---------- JSON tree -> domain ----------

    private fun Map<String, Any?>.toCalibration(): CalibrationEntry = CalibrationEntry(
        market = Market.valueOf(str("market")),
        league = str("league"),
        strategyLogLoss = decimal("strategy_log_loss"),
        marketLogLoss = decimal("market_log_loss"),
        nBets = int("n_bets"),
        calibrationFailed = bool("calibration_failed"),
        note = optStr("note"),
    )

    private fun Map<String, Any?>.toClv(): ClvEntry = ClvEntry(
        market = Market.valueOf(str("market")),
        league = str("league"),
        method = MarginMethod.valueOf(str("method")),
        summary = obj("summary").toMetricSummary(),
        coverageLimited = bool("coverage_limited"),
    )

    private fun Map<String, Any?>.toMetricSummary(): MetricSummary = MetricSummary(
        mean = decimal("mean"),
        ciLow = decimal("ci_low"),
        ciHigh = decimal("ci_high"),
        nBets = int("n_bets"),
        nEvents = int("n_events"),
    )

    private fun Map<String, Any?>.toRoi(): RoiEntry = RoiEntry(
        market = optStr("market")?.let { Market.valueOf(it) },
        league = optStr("league"),
        scope = RoiScope.valueOf(str("scope")),
        roiNet = decimal("roi_net"),
        turnover = decimal("turnover"),
        pnl = decimal("pnl"),
        nBets = int("n_bets"),
        referenceOnly = bool("reference_only"),
    )

    private fun Map<String, Any?>.toCoverage(): CoverageEntry = CoverageEntry(
        season = str("season"),
        market = Market.valueOf(str("market")),
        matchesTotal = int("matches_total"),
        matchesClvEligible = int("matches_clv_eligible"),
        clvEligibleShare = decimal("clv_eligible_share"),
        excludedFromClvShare = decimal("excluded_from_clv_share"),
        limitedCoverage = bool("limited_coverage"),
    )

    private fun Map<String, Any?>.toSensitivity(): SensitivityReport = SensitivityReport(
        lookback = list("lookback").map { it.obj().toLookback() },
        settlementOffset = list("settlement_offset").map { it.obj().toOffset() },
    )

    private fun Map<String, Any?>.toLookback(): LookbackSensitivityEntry = LookbackSensitivityEntry(
        hours = int("hours"),
        clvShin = obj("clv_shin").toMetricSummary(),
        clvProportional = obj("clv_proportional").toMetricSummary(),
        roiNet = decimal("roi_net"),
        leakSuspected = bool("leak_suspected"),
        baseline = bool("baseline"),
        conservative = bool("conservative"),
    )

    private fun Map<String, Any?>.toOffset(): OffsetSensitivityEntry = OffsetSensitivityEntry(
        hours = int("hours"),
        roiNet = decimal("roi_net"),
        pnl = decimal("pnl"),
        pendingBets = int("pending_bets"),
        leakSuspected = bool("leak_suspected"),
        baseline = bool("baseline"),
        conservative = bool("conservative"),
    )

    private fun Map<String, Any?>.toSizing(): SizingMetrics = SizingMetrics(
        probRuin = decimal("prob_ruin"),
        probDrawdownGtThreshold = decimal("prob_drawdown_gt_threshold"),
        drawdownThreshold = decimal("drawdown_threshold"),
        maxRequiredStake = decimal("max_required_stake"),
        cvar = decimal("cvar"),
        nSimulations = int("n_simulations"),
        seed = long("seed"),
    )

    private fun Map<String, Any?>.toStress(): StressEntry = StressEntry(
        scenario = StressScenario.valueOf(str("scenario")),
        metrics = obj("metrics").toSizing(),
    )

    private fun Map<String, Any?>.toDecision(): ValidationDecision = ValidationDecision(
        status = DecisionStatus.valueOf(str("status")),
        reasons = list("reasons").map { it.obj().toRefusalReason() },
        certificate = optObj("certificate")?.toCertificate(),
    )

    private fun Map<String, Any?>.toRefusalReason(): RefusalReason = RefusalReason(
        code = RefusalCode.valueOf(str("code")),
        detail = str("detail"),
    )

    private fun Map<String, Any?>.toCertificate(): PolicyCertificate = PolicyCertificate(
        accountId = AccountId(str("account_id")),
        policyVersion = str("policy_version"),
        constitutionVersion = str("constitution_version"),
        bankroll = decimal("bankroll"),
        issuedAt = Instant.parse(str("issued_at")),
        reportId = str("report_id"),
        admittedStrata = list("admitted_strata").map { item ->
            val map = item.obj()
            Stratum(
                market = MarketKey.concrete(map.str("market")),
                league = map.str("league"),
            )
        },
    )

    // ---------- helper-конструкторы ----------

    private fun decimal(value: BigDecimal): Json.Str = Json.Str(value.toPlainString())

    private fun obj(vararg entries: Pair<String, Json>): Json.Obj = Json.Obj(entries.toList())

    private fun Map<String, Any?>.str(key: String): String =
        this[key] as? String ?: error("ожидалась строка '$key'")

    private fun Map<String, Any?>.optStr(key: String): String? = when (val value = this[key]) {
        null -> null
        is String -> value
        else -> error("ожидалась строка или null '$key'")
    }

    private fun Map<String, Any?>.int(key: String): Int = long(key).toInt()

    private fun Map<String, Any?>.long(key: String): Long =
        (this[key] as? Number)?.toLong() ?: error("ожидалось целое '$key'")

    private fun Map<String, Any?>.bool(key: String): Boolean =
        this[key] as? Boolean ?: error("ожидался boolean '$key'")

    private fun Map<String, Any?>.decimal(key: String): BigDecimal =
        BigDecimal(str(key))

    private fun Map<String, Any?>.obj(key: String): Map<String, Any?> = this[key].obj()

    private fun Map<String, Any?>.optObj(key: String): Map<String, Any?>? = when (val value = this[key]) {
        null -> null
        else -> value.obj()
    }

    private fun Map<String, Any?>.list(key: String): List<Any?> =
        this[key] as? List<Any?> ?: error("ожидался массив '$key'")

    private fun Any?.obj(): Map<String, Any?> =
        @Suppress("UNCHECKED_CAST")
        (this as? Map<String, Any?>) ?: error("ожидался объект")

    private fun Any?.str(): String = this as? String ?: error("ожидалась строка")

    // ---------- представление JSON ----------

    private sealed interface Json {
        data class Obj(val entries: List<Pair<String, Json>>) : Json
        data class Arr(val items: List<Json>) : Json
        data class Str(val value: String) : Json
        data class Bool(val value: Boolean) : Json
        data class Num(val value: Long) : Json
        data object Null : Json
    }

    private fun render(value: Json, level: Int = 0): String = when (value) {
        is Json.Obj -> if (value.entries.isEmpty()) {
            "{}"
        } else {
            val pad = indent(level + 1)
            value.entries.joinToString(",\n", prefix = "{\n", postfix = "\n${indent(level)}}") { (key, item) ->
                "$pad${quote(key)}: ${render(item, level + 1)}"
            }
        }

        is Json.Arr -> if (value.items.isEmpty()) {
            "[]"
        } else {
            val pad = indent(level + 1)
            value.items.joinToString(",\n", prefix = "[\n", postfix = "\n${indent(level)}]") {
                "$pad${render(it, level + 1)}"
            }
        }

        is Json.Str -> quote(value.value)
        is Json.Bool -> value.value.toString()
        is Json.Num -> value.value.toString()
        Json.Null -> "null"
    }

    private fun indent(level: Int): String = "  ".repeat(level)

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

    /** Минимальный рекурсивный парсер JSON-контракта для round-trip. */
    private class Parser(private val text: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = value()
            skipWhitespace()
            require(pos == text.length) { "лишние символы в JSON на позиции $pos" }
            return value
        }

        private fun value(): Any? {
            skipWhitespace()
            require(pos < text.length) { "неожиданный конец JSON" }
            return when (val char = text[pos]) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> stringValue()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (char == '-' || char in '0'..'9') numberValue() else error("неожиданный символ '$char' на позиции $pos")
            }
        }

        private fun objectValue(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val result = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = stringValue()
                skipWhitespace()
                expect(':')
                result[key] = value()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }

                    else -> error("ожидалась ',' или '}' на позиции $pos")
                }
            }
        }

        private fun arrayValue(): List<Any?> {
            expect('[')
            skipWhitespace()
            val result = mutableListOf<Any?>()
            if (peek() == ']') {
                pos++
                return result
            }
            while (true) {
                result += value()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return result
                    }

                    else -> error("ожидалась ',' или ']' на позиции $pos")
                }
            }
        }

        private fun stringValue(): String {
            expect('"')
            val result = StringBuilder()
            while (pos < text.length) {
                val char = text[pos++]
                when (char) {
                    '"' -> return result.toString()
                    '\\' -> {
                        require(pos < text.length) { "обрыв escape-последовательности" }
                        when (val escaped = text[pos++]) {
                            '"' -> result.append('"')
                            '\\' -> result.append('\\')
                            '/' -> result.append('/')
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                require(pos + 4 <= text.length) { "обрыв \\u escape" }
                                result.append(text.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }

                            else -> error("неизвестный escape '\\$escaped'")
                        }
                    }

                    else -> result.append(char)
                }
            }
            error("незакрытая строка")
        }

        private fun numberValue(): Long {
            val start = pos
            if (peek() == '-') pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
            require(pos > start) { "пустое число на позиции $start" }
            return text.substring(start, pos).toLong()
        }

        private fun literal(token: String, result: Any?): Any? {
            require(text.startsWith(token, pos)) { "ожидалось '$token' на позиции $pos" }
            pos += token.length
            return result
        }

        private fun expect(char: Char) {
            require(pos < text.length && text[pos] == char) { "ожидалось '$char' на позиции $pos" }
            pos++
        }

        private fun peek(): Char? = if (pos < text.length) text[pos] else null

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}
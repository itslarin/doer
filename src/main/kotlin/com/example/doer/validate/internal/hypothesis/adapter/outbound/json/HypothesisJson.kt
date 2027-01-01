package com.example.doer.validate.internal.hypothesis.adapter.outbound.json

import com.example.doer.shared.soccer.Market
import com.example.doer.validate.internal.domain.CalibrationEntry
import com.example.doer.validate.internal.domain.MetricSummary
import com.example.doer.validate.internal.hypothesis.domain.ComparatorEvaluation
import com.example.doer.validate.internal.hypothesis.domain.ComparatorSpec
import com.example.doer.validate.internal.hypothesis.domain.DatasetSelector
import com.example.doer.validate.internal.hypothesis.domain.Decision
import com.example.doer.validate.internal.hypothesis.domain.DecisionRule
import com.example.doer.validate.internal.hypothesis.domain.EvaluationMetrics
import com.example.doer.validate.internal.hypothesis.domain.EvaluationSource
import com.example.doer.validate.internal.hypothesis.domain.FamilyCorrection
import com.example.doer.validate.internal.hypothesis.domain.FamilyCorrectionEntry
import com.example.doer.validate.internal.hypothesis.domain.HypothesisEvaluation
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRule
import com.example.doer.validate.internal.hypothesis.domain.HypothesisVersion
import com.example.doer.validate.internal.hypothesis.domain.MetricDefinition
import com.example.doer.validate.internal.hypothesis.domain.OosSplit
import com.example.doer.validate.internal.hypothesis.domain.PrimaryMetric
import com.example.doer.validate.internal.hypothesis.domain.SplitDimension
import com.example.doer.validate.internal.hypothesis.domain.SplitEvaluation
import com.example.doer.validate.internal.hypothesis.domain.SplitMetrics
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant

/**
 * Детерминированная сериализация протокола `hypothesis-protocol-v1` и отчёта
 * `hypothesis-evaluation-v1` (REQ-VALIDATE-008..011, ADR-0040).
 *
 * Дробные значения — строки `BigDecimal` в plain-нотации; массивы-множества
 * (`seasons`, `in_sample`, `out_of_sample`) и словари упорядочены канонически,
 * поэтому одинаковые входы дают одинаковый JSON и одинаковый `protocol_hash`.
 */
object HypothesisJson {

    fun protocolHash(protocol: HypothesisProtocol): String =
        sha256(encodeProtocol(protocol))

    // ---------- protocol: domain <-> JSON ----------

    fun encodeProtocol(protocol: HypothesisProtocol): String =
        render(
            obj(
                "schema_version" to Json.Str(protocol.schemaVersion),
                "id" to Json.Str(protocol.id),
                "version" to Json.Num(protocol.version.value.toLong()),
                "family_id" to Json.Str(protocol.familyId),
                "family_size" to Json.Num(protocol.familySize.toLong()),
                "rule" to obj(
                    "description" to Json.Str(protocol.rule.description),
                    "parameters" to Json.Obj(
                        protocol.rule.parameters.toSortedMap().map { (key, value) ->
                            key to Json.Str(value)
                        },
                    ),
                ),
                "dataset" to protocol.dataset.toJson(),
                "split" to protocol.split.toJson(),
                "comparator" to obj(
                    "name" to Json.Str(protocol.comparator.name),
                    "description" to Json.Str(protocol.comparator.description),
                ),
                "primary_metric" to Json.Str(protocol.primaryMetric.name),
                "decision_rule" to obj(
                    "alpha" to decimal(protocol.decisionRule.alpha),
                    "min_oos_events" to Json.Num(protocol.decisionRule.minOosEvents.toLong()),
                    "min_oos_bets" to Json.Num(protocol.decisionRule.minOosBets.toLong()),
                    "min_clv_coverage" to decimal(protocol.decisionRule.minClvCoverage),
                ),
                "metric_definition" to obj(
                    "description" to Json.Str(protocol.metricDefinition.description),
                    "reference" to nullableStr(protocol.metricDefinition.reference),
                    "direction" to nullableStr(protocol.metricDefinition.direction),
                ),
                "seed" to Json.Num(protocol.seed),
                "sources" to Json.Arr(protocol.sources.map { Json.Str(it) }),
            ),
        )

    fun decodeProtocol(json: String): HypothesisProtocol {
        val root = Parser(json).parse().obj()
        val rule = root.obj("rule")
        val decisionRule = root.obj("decision_rule")
        val metricDefinition = root.obj("metric_definition")
        return HypothesisProtocol(
            schemaVersion = root.str("schema_version"),
            id = root.str("id"),
            version = HypothesisVersion(root.int("version")),
            familyId = root.str("family_id"),
            familySize = root.int("family_size"),
            rule = HypothesisRule(
                description = rule.str("description"),
                parameters = rule.obj("parameters").mapValues { (_, value) -> value.str() },
            ),
            dataset = root.obj("dataset").toDataset(),
            split = root.obj("split").toSplit(),
            comparator = root.obj("comparator").toComparatorSpec(),
            primaryMetric = PrimaryMetric.valueOf(root.str("primary_metric")),
            decisionRule = DecisionRule(
                alpha = decisionRule.decimal("alpha"),
                minOosEvents = decisionRule.int("min_oos_events"),
                minOosBets = decisionRule.int("min_oos_bets"),
                minClvCoverage = decisionRule.decimal("min_clv_coverage"),
            ),
            metricDefinition = MetricDefinition(
                description = metricDefinition.str("description"),
                reference = metricDefinition.optStr("reference"),
                direction = metricDefinition.optStr("direction"),
            ),
            seed = root.long("seed"),
            sources = root.list("sources").map { it.str() },
        )
    }

    // ---------- evaluation: domain <-> JSON ----------

    fun encodeEvaluation(evaluation: HypothesisEvaluation): String =
        render(
            obj(
                "schema_version" to Json.Str(evaluation.schemaVersion),
                "protocol_id" to Json.Str(evaluation.protocolId),
                "protocol_version" to Json.Num(evaluation.protocolVersion.value.toLong()),
                "protocol_hash" to Json.Str(evaluation.protocolHash),
                "family_id" to Json.Str(evaluation.familyId),
                "family_size" to Json.Num(evaluation.familySize.toLong()),
                "generated_at" to Json.Str(evaluation.generatedAt.toString()),
                "source" to obj(
                    "dataset" to evaluation.source.dataset.toJson(),
                    "input_hash" to Json.Str(evaluation.source.inputHash),
                    "source_version" to nullableStr(evaluation.source.sourceVersion),
                ),
                "splits" to evaluation.splits.toJson(),
                "comparator" to (evaluation.comparator?.toJson() ?: Json.Null),
                "calibration" to (
                    evaluation.calibration?.let { entries ->
                        Json.Arr(
                            entries
                                .sortedWith(compareBy({ it.market.ordinal }, { it.league }))
                                .map { it.toJson() },
                        )
                    } ?: Json.Null
                    ),
                "family" to evaluation.family.toJson(),
                "decision" to Json.Str(evaluation.decision.name),
                "reasons" to Json.Arr(evaluation.reasons.map { Json.Str(it) }),
                "gate_m1_evidence" to Json.Bool(evaluation.gateM1Evidence),
                "notice" to Json.Str(evaluation.notice),
            ),
        )

    fun decodeEvaluation(json: String): HypothesisEvaluation {
        val root = Parser(json).parse().obj()
        val source = root.obj("source")
        return HypothesisEvaluation(
            schemaVersion = root.str("schema_version"),
            protocolId = root.str("protocol_id"),
            protocolVersion = HypothesisVersion(root.int("protocol_version")),
            protocolHash = root.str("protocol_hash"),
            familyId = root.str("family_id"),
            familySize = root.int("family_size"),
            generatedAt = Instant.parse(root.str("generated_at")),
            source = EvaluationSource(
                dataset = source.obj("dataset").toDataset(),
                inputHash = source.str("input_hash"),
                sourceVersion = source.optStr("source_version"),
            ),
            splits = root.obj("splits").toSplitEvaluation(),
            comparator = root.optObj("comparator")?.toComparatorEvaluation(),
            calibration = root.optList("calibration")?.map { it.obj().toCalibration() },
            family = root.obj("family").toFamilyCorrection(),
            decision = Decision.valueOf(root.str("decision")),
            reasons = root.list("reasons").map { it.str() },
            gateM1Evidence = root.bool("gate_m1_evidence"),
            notice = root.str("notice"),
        )
    }

    // ---------- domain -> JSON ----------

    private fun DatasetSelector.toJson(): Json.Obj = obj(
        "source" to Json.Str(source),
        "seasons" to Json.Arr(seasons.distinct().sorted().map { Json.Str(it) }),
        "tournaments" to Json.Arr(tournaments.distinct().sorted().map { Json.Str(it) }),
        "league" to nullableStr(league),
        "extra" to Json.Obj(extra.toSortedMap().map { (key, value) -> key to Json.Str(value) }),
    )

    private fun OosSplit.toJson(): Json.Obj = obj(
        "dimension" to Json.Str(dimension.name.lowercase()),
        "in_sample" to Json.Arr(inSample.distinct().sorted().map { Json.Str(it) }),
        "out_of_sample" to Json.Arr(outOfSample.distinct().sorted().map { Json.Str(it) }),
    )

    private fun SplitEvaluation.toJson(): Json.Obj = obj(
        "dimension" to Json.Str(dimension.name.lowercase()),
        "in_sample" to inSample.toJson(),
        "out_of_sample" to outOfSample.toJson(),
    )

    private fun SplitMetrics.toJson(): Json.Obj = obj(
        "labels" to Json.Arr(labels.distinct().sorted().map { Json.Str(it) }),
        "metrics" to metrics.toJson(),
    )

    private fun EvaluationMetrics.toJson(): Json.Obj = obj(
        "n_bets" to Json.Num(nBets.toLong()),
        "n_events" to Json.Num(nEvents.toLong()),
        "n_settled_bets" to Json.Num(nSettledBets.toLong()),
        "n_clv_bets" to Json.Num(nClvBets.toLong()),
        "clv_coverage" to decimal(clvCoverage),
        "turnover" to decimal(turnover),
        "pnl" to decimal(pnl),
        "roi_net" to decimal(roiNet),
        "clv_shin" to (clvShin?.toJson() ?: Json.Null),
        "clv_proportional" to (clvProportional?.toJson() ?: Json.Null),
        "roi_bootstrap" to (roiBootstrap?.toJson() ?: Json.Null),
    )

    private fun MetricSummary.toJson(): Json.Obj = obj(
        "mean" to decimal(mean),
        "ci_low" to decimal(ciLow),
        "ci_high" to decimal(ciHigh),
        "n_bets" to Json.Num(nBets.toLong()),
        "n_events" to Json.Num(nEvents.toLong()),
    )

    private fun ComparatorEvaluation.toJson(): Json.Obj = obj(
        "name" to Json.Str(name),
        "metrics" to metrics.toJson(),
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

    private fun FamilyCorrection.toJson(): Json.Obj = obj(
        "family_id" to Json.Str(familyId),
        "family_size" to Json.Num(familySize.toLong()),
        "raw_p" to decimal(rawP),
        "adjusted_p" to decimal(adjustedP),
        "alpha" to decimal(alpha),
        "entries" to Json.Arr(
            entries
                .sortedWith(compareBy({ it.hypothesisId }, { it.version.value }))
                .map { it.toJson() },
        ),
    )

    private fun FamilyCorrectionEntry.toJson(): Json.Obj = obj(
        "hypothesis_id" to Json.Str(hypothesisId),
        "version" to Json.Num(version.value.toLong()),
        "raw_p" to (rawP?.let { decimal(it) } ?: Json.Null),
        "adjusted_p" to decimal(adjustedP),
        "missing" to Json.Bool(missing),
        "target" to Json.Bool(target),
    )

    // ---------- JSON -> domain ----------

    private fun Map<String, Any?>.toDataset(): DatasetSelector = DatasetSelector(
        source = str("source"),
        seasons = list("seasons").map { it.str() },
        tournaments = list("tournaments").map { it.str() },
        league = optStr("league"),
        extra = obj("extra").mapValues { (_, value) -> value.str() },
    )

    private fun Map<String, Any?>.toSplit(): OosSplit = OosSplit(
        dimension = dimension("dimension"),
        inSample = list("in_sample").map { it.str() },
        outOfSample = list("out_of_sample").map { it.str() },
    )

    private fun Map<String, Any?>.toComparatorSpec(): ComparatorSpec = ComparatorSpec(
        name = str("name"),
        description = str("description"),
    )

    private fun Map<String, Any?>.toSplitEvaluation(): SplitEvaluation = SplitEvaluation(
        dimension = dimension("dimension"),
        inSample = obj("in_sample").toSplitMetrics(),
        outOfSample = obj("out_of_sample").toSplitMetrics(),
    )

    private fun Map<String, Any?>.toSplitMetrics(): SplitMetrics = SplitMetrics(
        labels = list("labels").map { it.str() },
        metrics = obj("metrics").toEvaluationMetrics(),
    )

    private fun Map<String, Any?>.toEvaluationMetrics(): EvaluationMetrics = EvaluationMetrics(
        nBets = int("n_bets"),
        nEvents = int("n_events"),
        nSettledBets = int("n_settled_bets"),
        nClvBets = int("n_clv_bets"),
        clvCoverage = decimal("clv_coverage"),
        turnover = decimal("turnover"),
        pnl = decimal("pnl"),
        roiNet = decimal("roi_net"),
        clvShin = optObj("clv_shin")?.toMetricSummary(),
        clvProportional = optObj("clv_proportional")?.toMetricSummary(),
        roiBootstrap = optObj("roi_bootstrap")?.toMetricSummary(),
    )

    private fun Map<String, Any?>.toMetricSummary(): MetricSummary = MetricSummary(
        mean = decimal("mean"),
        ciLow = decimal("ci_low"),
        ciHigh = decimal("ci_high"),
        nBets = int("n_bets"),
        nEvents = int("n_events"),
    )

    private fun Map<String, Any?>.toComparatorEvaluation(): ComparatorEvaluation =
        ComparatorEvaluation(
            name = str("name"),
            metrics = obj("metrics").toEvaluationMetrics(),
        )

    private fun Map<String, Any?>.toCalibration(): CalibrationEntry = CalibrationEntry(
        market = Market.valueOf(str("market")),
        league = str("league"),
        strategyLogLoss = decimal("strategy_log_loss"),
        marketLogLoss = decimal("market_log_loss"),
        nBets = int("n_bets"),
        calibrationFailed = bool("calibration_failed"),
        note = optStr("note"),
    )

    private fun Map<String, Any?>.toFamilyCorrection(): FamilyCorrection = FamilyCorrection(
        familyId = str("family_id"),
        familySize = int("family_size"),
        rawP = decimal("raw_p"),
        adjustedP = decimal("adjusted_p"),
        alpha = decimal("alpha"),
        entries = list("entries").map { it.obj().toFamilyCorrectionEntry() },
    )

    private fun Map<String, Any?>.toFamilyCorrectionEntry(): FamilyCorrectionEntry =
        FamilyCorrectionEntry(
            hypothesisId = str("hypothesis_id"),
            version = HypothesisVersion(int("version")),
            rawP = optStr("raw_p")?.let { BigDecimal(it) },
            adjustedP = decimal("adjusted_p"),
            missing = bool("missing"),
            target = bool("target"),
        )

    private fun Map<String, Any?>.dimension(key: String): SplitDimension =
        SplitDimension.valueOf(str(key).uppercase())

    // ---------- helper-конструкторы ----------

    private fun decimal(value: BigDecimal): Json.Str = Json.Str(value.toPlainString())

    private fun nullableStr(value: String?): Json = value?.let { Json.Str(it) } ?: Json.Null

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

    private fun Map<String, Any?>.optList(key: String): List<Any?>? = when (val value = this[key]) {
        null -> null
        is List<*> -> value
        else -> error("ожидался массив или null '$key'")
    }

    private fun Any?.obj(): Map<String, Any?> =
        @Suppress("UNCHECKED_CAST")
        (this as? Map<String, Any?>) ?: error("ожидался объект")

    private fun Any?.str(): String = this as? String ?: error("ожидалась строка")

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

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
                else -> if (char == '-' || char in '0'..'9') {
                    numberValue()
                } else {
                    error("неожиданный символ '$char' на позиции $pos")
                }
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

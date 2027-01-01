package com.example.doer.report.internal.adapter.outbound.json

import com.example.doer.report.AccountMetrics
import com.example.doer.report.AccountOpeningReportRow
import com.example.doer.report.AccountReport
import com.example.doer.report.AccountReportsSummary
import com.example.doer.report.AccountSummaryRow
import com.example.doer.report.M1CriteriaView
import com.example.doer.report.M1Status
import com.example.doer.report.M4GoalProgress
import com.example.doer.report.ReportPeriod
import com.example.doer.report.SourceTrackRecordRow
import com.example.doer.report.StrategyTrackRecordRow
import com.example.doer.report.TrackRecordCounts
import com.example.doer.report.TrackRecordReport
import com.example.doer.risk.CertificateAdmission
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.SourceId
import com.example.doer.shared.UserId
import java.math.BigDecimal
import java.time.Instant

/**
 * Детерминированная сериализация отчёта счёта (`account-report-v1`) и
 * справочной сводки (`account-report-summary-v1`) в JSON по контрактам
 * `openspec/schemas/account-report.schema.json` и
 * `openspec/schemas/account-report-summary.schema.json` (`ADR-0028`).
 *
 * Деньги и доли — plain-строки `BigDecimal`, `null` явный, массивы упорядочены
 * канонически (sources по sourceId, strategies по strategyVersion, accounts по
 * accountId, refusal_codes — по алфавиту), поэтому одинаковый отчёт даёт
 * одинаковый JSON. `decode`/`decodeSummary` — обратное преобразование для
 * round-trip проверки контракта.
 */
object AccountReportJson {

    fun encode(report: AccountReport): String = render(report.toJson())

    fun decode(json: String): AccountReport {
        val root = Parser(json).parse().obj()
        return AccountReport(
            schemaVersion = root.str("schema_version"),
            reportId = root.str("report_id"),
            generatedAt = Instant.parse(root.str("generated_at")),
            accountId = AccountId(root.str("account_id")),
            period = root.obj("period").toPeriod(),
            metrics = root.obj("metrics").toMetrics(),
            trackRecord = root.obj("track_record").toTrackRecord(),
            m4 = root.obj("m4").toM4(),
            m1 = root.obj("m1").toM1(),
            opening = root.optObj("opening")?.toOpening(),
            humanTouchesInWorkCycle = root.int("human_touches_in_work_cycle"),
            notice = root.str("notice"),
        )
    }

    fun encodeSummary(summary: AccountReportsSummary): String = render(summary.toJson())

    fun decodeSummary(json: String): AccountReportsSummary {
        val root = Parser(json).parse().obj()
        return AccountReportsSummary(
            schemaVersion = root.str("schema_version"),
            generatedAt = Instant.parse(root.str("generated_at")),
            period = root.obj("period").toPeriod(),
            accounts = root.list("accounts").map { it.obj().toSummaryRow() },
            totalRealizedPnl = root.money("total_realized_pnl"),
            referenceOnly = root.bool("reference_only"),
            admissionBasis = root.bool("admission_basis"),
            notice = root.str("notice"),
        )
    }

    // ---------- domain -> JSON tree ----------

    private fun AccountReport.toJson(): Json.Obj = obj(
        "schema_version" to Json.Str(schemaVersion),
        "report_id" to Json.Str(reportId),
        "generated_at" to Json.Str(generatedAt.toString()),
        "account_id" to Json.Str(accountId.value),
        "period" to period.toJson(),
        "metrics" to metrics.toJson(),
        "track_record" to trackRecord.toJson(),
        "m4" to m4.toJson(),
        "m1" to m1.toJson(),
        "opening" to (opening?.toJson() ?: Json.Null),
        "human_touches_in_work_cycle" to Json.Num(humanTouchesInWorkCycle.toLong()),
        "notice" to Json.Str(notice),
    )

    private fun ReportPeriod.toJson(): Json.Obj = obj(
        "from" to Json.Str(from.toString()),
        "to" to Json.Str(to.toString()),
    )

    private fun AccountMetrics.toJson(): Json.Obj = obj(
        "opening_bankroll" to decimal(openingBankroll.units),
        "closing_bankroll" to decimal(closingBankroll.units),
        "realized_pnl" to decimal(realizedPnl.units),
        "turnover" to decimal(turnover.units),
        "roi" to decimalOrNull(roi),
        "max_drawdown" to decimal(maxDrawdown),
        "fill_rate" to decimalOrNull(fillRate),
        "placed_volume" to decimal(placedVolume.units),
        "filled_volume" to decimal(filledVolume.units),
        "orders_placed" to Json.Num(ordersPlaced.toLong()),
        "auto_resolution_share" to decimalOrNull(autoResolutionShare),
    )

    private fun TrackRecordReport.toJson(): Json.Obj = obj(
        "sources" to Json.Arr(
            sources.sortedBy { it.sourceId.value }.map { it.toJson() },
        ),
        "strategies" to Json.Arr(
            strategies.sortedBy { it.strategyVersion }.map { it.toJson() },
        ),
    )

    private fun SourceTrackRecordRow.toJson(): Json.Obj = obj(
        "source_id" to Json.Str(sourceId.value),
        "counts" to counts.toJson(),
        "total" to Json.Num(total.toLong()),
    )

    private fun TrackRecordCounts.toJson(): Json.Obj = obj(
        "won" to Json.Num(won.toLong()),
        "lost" to Json.Num(lost.toLong()),
        "not_actionable" to Json.Num(notActionable.toLong()),
        "unresolved" to Json.Num(unresolved.toLong()),
    )

    private fun StrategyTrackRecordRow.toJson(): Json.Obj = obj(
        "strategy_version" to Json.Str(strategyVersion),
        "recommendations" to Json.Num(recommendations.toLong()),
        "composed" to Json.Num(composed.toLong()),
        "refused" to Json.Num(refused.toLong()),
        "counts" to counts.toJson(),
        "turnover" to decimal(turnover.units),
        "realized_pnl" to decimal(realizedPnl.units),
        "roi" to decimalOrNull(roi),
    )

    private fun M4GoalProgress.toJson(): Json.Obj = obj(
        "target_monthly_average" to decimal(targetMonthlyAverage.units),
        "horizon_months" to Json.Num(horizonMonths.toLong()),
        "observed_months" to Json.Num(observedMonths.toLong()),
        "average_monthly_pnl" to decimalOrNull(averageMonthlyPnl?.units),
        "horizon_reached" to Json.Bool(horizonReached),
        "note" to Json.Str(note),
    )

    private fun M1CriteriaView.toJson(): Json.Obj = obj(
        "account_id" to Json.Str(accountId.value),
        "clv_primary" to Json.Str(clvPrimary),
        "roi_confirming" to Json.Str(roiConfirming),
        "roi_net_threshold" to decimal(roiNetThreshold),
        "status" to Json.Str(status.name),
        "refusal_codes" to Json.Arr(refusalCodes.distinct().sorted().map { Json.Str(it) }),
        "certificate_admission" to certificateAdmissionName(certificateAdmission),
    )

    private fun AccountOpeningReportRow.toJson(): Json.Obj = obj(
        "account_id" to Json.Str(accountId.value),
        "actor_id" to Json.Str(actorId.value),
        "owner_id" to Json.Str(ownerId.value),
        "opened_at" to Json.Str(openedAt.toString()),
        "genesis_amount" to decimal(genesisAmount.units),
        "related_stopped_account_id" to (relatedStoppedAccountId?.let { Json.Str(it.value) } ?: Json.Null),
    )

    private fun AccountReportsSummary.toJson(): Json.Obj = obj(
        "schema_version" to Json.Str(schemaVersion),
        "generated_at" to Json.Str(generatedAt.toString()),
        "period" to period.toJson(),
        "accounts" to Json.Arr(accounts.sortedBy { it.accountId.value }.map { it.toJson() }),
        "total_realized_pnl" to decimal(totalRealizedPnl.units),
        "reference_only" to Json.Bool(referenceOnly),
        "admission_basis" to Json.Bool(admissionBasis),
        "notice" to Json.Str(notice),
    )

    private fun AccountSummaryRow.toJson(): Json.Obj = obj(
        "account_id" to Json.Str(accountId.value),
        "realized_pnl" to decimal(realizedPnl.units),
        "closing_bankroll" to decimal(closingBankroll.units),
        "m4_average_monthly_pnl" to decimalOrNull(m4AverageMonthlyPnl?.units),
        "m4_horizon_reached" to Json.Bool(m4HorizonReached),
        "m1_status" to Json.Str(m1Status.name),
    )

    // ---------- JSON tree -> domain ----------

    private fun Map<String, Any?>.toPeriod(): ReportPeriod = ReportPeriod(
        from = Instant.parse(str("from")),
        to = Instant.parse(str("to")),
    )

    private fun Map<String, Any?>.toMetrics(): AccountMetrics = AccountMetrics(
        openingBankroll = money("opening_bankroll"),
        closingBankroll = money("closing_bankroll"),
        realizedPnl = money("realized_pnl"),
        turnover = money("turnover"),
        roi = optDecimal("roi"),
        maxDrawdown = decimalValue("max_drawdown"),
        fillRate = optDecimal("fill_rate"),
        placedVolume = money("placed_volume"),
        filledVolume = money("filled_volume"),
        ordersPlaced = int("orders_placed"),
        autoResolutionShare = optDecimal("auto_resolution_share"),
    )

    private fun Map<String, Any?>.toTrackRecord(): TrackRecordReport = TrackRecordReport(
        sources = list("sources").map { it.obj().toSourceRow() },
        strategies = list("strategies").map { it.obj().toStrategyRow() },
    )

    private fun Map<String, Any?>.toSourceRow(): SourceTrackRecordRow = SourceTrackRecordRow(
        sourceId = SourceId(str("source_id")),
        counts = obj("counts").toCounts(),
        total = int("total"),
    )

    private fun Map<String, Any?>.toCounts(): TrackRecordCounts = TrackRecordCounts(
        won = int("won"),
        lost = int("lost"),
        notActionable = int("not_actionable"),
        unresolved = int("unresolved"),
    )

    private fun Map<String, Any?>.toStrategyRow(): StrategyTrackRecordRow = StrategyTrackRecordRow(
        strategyVersion = str("strategy_version"),
        recommendations = int("recommendations"),
        composed = int("composed"),
        refused = int("refused"),
        counts = obj("counts").toCounts(),
        turnover = money("turnover"),
        realizedPnl = money("realized_pnl"),
        roi = optDecimal("roi"),
    )

    private fun Map<String, Any?>.toM4(): M4GoalProgress = M4GoalProgress(
        targetMonthlyAverage = money("target_monthly_average"),
        horizonMonths = int("horizon_months"),
        observedMonths = int("observed_months"),
        averageMonthlyPnl = optDecimal("average_monthly_pnl")?.let { Money(it) },
        horizonReached = bool("horizon_reached"),
        note = str("note"),
    )

    private fun Map<String, Any?>.toM1(): M1CriteriaView = M1CriteriaView(
        accountId = AccountId(str("account_id")),
        clvPrimary = str("clv_primary"),
        roiConfirming = str("roi_confirming"),
        roiNetThreshold = decimalValue("roi_net_threshold"),
        status = M1Status.valueOf(str("status")),
        refusalCodes = list("refusal_codes").map { it.str() },
        certificateAdmission = optStr("certificate_admission")?.let { admissionFromName(it) },
    )

    private fun Map<String, Any?>.toOpening(): AccountOpeningReportRow = AccountOpeningReportRow(
        accountId = AccountId(str("account_id")),
        actorId = UserId(str("actor_id")),
        ownerId = UserId(str("owner_id")),
        openedAt = Instant.parse(str("opened_at")),
        genesisAmount = money("genesis_amount"),
        relatedStoppedAccountId = optStr("related_stopped_account_id")?.let { AccountId(it) },
    )

    private fun Map<String, Any?>.toSummaryRow(): AccountSummaryRow = AccountSummaryRow(
        accountId = AccountId(str("account_id")),
        realizedPnl = money("realized_pnl"),
        closingBankroll = money("closing_bankroll"),
        m4AverageMonthlyPnl = optDecimal("m4_average_monthly_pnl")?.let { Money(it) },
        m4HorizonReached = bool("m4_horizon_reached"),
        m1Status = M1Status.valueOf(str("m1_status")),
    )

    private fun certificateAdmissionName(admission: CertificateAdmission?): Json = when (admission) {
        null -> Json.Null
        CertificateAdmission.Admitted -> Json.Str("ADMITTED")
        CertificateAdmission.CertificateMissing -> Json.Str("CERTIFICATE_MISSING")
        CertificateAdmission.CertificateStale -> Json.Str("CERTIFICATE_STALE")
    }

    private fun admissionFromName(name: String): CertificateAdmission = when (name) {
        "ADMITTED" -> CertificateAdmission.Admitted
        "CERTIFICATE_MISSING" -> CertificateAdmission.CertificateMissing
        "CERTIFICATE_STALE" -> CertificateAdmission.CertificateStale
        else -> error("неизвестный certificate_admission '$name'")
    }

    // ---------- helper-конструкторы ----------

    private fun decimal(value: BigDecimal): Json.Str = Json.Str(value.toPlainString())

    private fun decimalOrNull(value: BigDecimal?): Json = value?.let { decimal(it) } ?: Json.Null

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

    private fun Map<String, Any?>.decimalValue(key: String): BigDecimal = BigDecimal(str(key))

    private fun Map<String, Any?>.optDecimal(key: String): BigDecimal? = optStr(key)?.let { BigDecimal(it) }

    private fun Map<String, Any?>.money(key: String): Money = Money(decimalValue(key))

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

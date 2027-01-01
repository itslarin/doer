package com.example.doer.validate.internal.domain

import com.example.doer.risk.PolicyCertificate
import com.example.doer.risk.Stratum
import com.example.doer.shared.MarketKey
import com.example.doer.shared.soccer.toMarketKey
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.exp

/**
 * Gate M1 и `PolicyCertificate` счёта (REQ-VALIDATE-003, ADR-0010, ADR-0020,
 * ADR-0024). Чистая функция содержимого отчёта (без его `decision`), тройки счёта и
 * порогов конституции.
 *
 * Порядок проверок: калибровка → CLV (Shin и proportional, кластерный CI и Holm) → ROI;
 * провал калибровки — ранний стоп. Дополнительно обязательны: out-of-sample выборка,
 * отсутствие `LEAK_SUSPECTED`, раскрытое покрытие (неполный сезон не может быть
 * единственным основанием), `producesEvidence=true`, а при заданных порогах конституции —
 * сайзинг/стресс в пределах порогов. Отказ возвращает коды причин и числа.
 */
object GateM1 {

    /** Минимальный ROI ≥ 2% net на полной выборке — подтверждающая метрика gate M1. */
    val MIN_ROI_NET: BigDecimal = BigDecimal("0.02")

    private const val ALPHA = "0.05"
    private const val Z_975 = 1.959963984540054
    private const val P_SCALE = 12

    fun decide(
        report: ValidationReport,
        thresholds: ConstitutionThresholds? = null,
        sample: ValidationSample = ValidationSample.OUT_OF_SAMPLE,
    ): ValidationDecision = decide(report.toDraft(), thresholds, sample)

    fun decide(
        draft: ValidationReportDraft,
        thresholds: ConstitutionThresholds? = null,
        sample: ValidationSample = ValidationSample.OUT_OF_SAMPLE,
    ): ValidationDecision {
        val reasons = mutableListOf<RefusalReason>()

        if (!draft.producesEvidence) {
            reasons += RefusalReason(
                RefusalCode.NOT_EVIDENCE,
                "producesEvidence=false: прогон помечен «не доказательство», сертификат запрещён",
            )
        }
        if (sample == ValidationSample.IN_SAMPLE) {
            reasons += RefusalReason(
                RefusalCode.IN_SAMPLE_ONLY,
                "край показан только на in-sample данных (сезоны ${draft.input.seasons}): нужен out-of-sample",
            )
        }

        val failedCalibration = draft.calibration.filter { it.calibrationFailed }
        if (failedCalibration.isNotEmpty()) {
            val detail = failedCalibration.joinToString("; ") {
                "калибровка ${it.market}/${it.league}: log-loss стратегии ${it.strategyLogLoss} > рынка ${it.marketLogLoss} (n=${it.nBets})"
            }
            reasons += RefusalReason(RefusalCode.CALIBRATION_FAILED, detail)
            return refused(reasons)
        }

        val declaredStrata = declaredStrata(draft)
        val clvByStratum = draft.clv.associateBy { Stratum(it.market.toMarketKey(), it.league) to it.method }
        val holmShin = Strata.holmBonferroni(
            pValues(declaredStrata, clvByStratum, MarginMethod.SHIN),
            BigDecimal(ALPHA),
        )
        val holmProportional = Strata.holmBonferroni(
            pValues(declaredStrata, clvByStratum, MarginMethod.PROPORTIONAL),
            BigDecimal(ALPHA),
        )
        if (declaredStrata.isEmpty()) {
            reasons += RefusalReason(
                RefusalCode.CLV_NOT_SIGNIFICANT,
                "нет заявленных страт рынок×лига для CLV-оценки",
            )
        }

        val admitted = mutableListOf<Stratum>()
        for (stratum in declaredStrata) {
            val shin = clvByStratum[stratum to MarginMethod.SHIN]
            val proportional = clvByStratum[stratum to MarginMethod.PROPORTIONAL]
            if (shin != null && proportional != null &&
                shin.summary.mean.signum() != proportional.summary.mean.signum()
            ) {
                reasons += RefusalReason(
                    RefusalCode.CLV_SIGN_MISMATCH,
                    "CLV ${stratum.market.value}/${stratum.league}: Shin mean=${shin.summary.mean.toPlainString()} " +
                        "и proportional mean=${proportional.summary.mean.toPlainString()} имеют разный знак",
                )
            }
            val shinPass = significantPositive(shin, stratum, holmShin)
            val proportionalPass = significantPositive(proportional, stratum, holmProportional)
            if (shinPass && proportionalPass) {
                admitted += stratum
            } else {
                reasons += RefusalReason(
                    RefusalCode.CLV_NOT_SIGNIFICANT,
                    "CLV ${stratum.market.value}/${stratum.league}: " +
                        "Shin(${describe(shin, stratum, holmShin)}), " +
                        "proportional(${describe(proportional, stratum, holmProportional)})",
                )
            }
        }

        val fullRoi = draft.roi.firstOrNull {
            it.market == null && it.league == null && it.scope == RoiScope.ALL_MATCHES
        }
        val clvPositiveOnAll = declaredStrata.isNotEmpty() && admitted.size == declaredStrata.size
        if (fullRoi == null) {
            reasons += RefusalReason(
                RefusalCode.ROI_BELOW_THRESHOLD,
                "ROI ≥ ${MIN_ROI_NET.toPlainString()} net: нет строки ROI по полной выборке",
            )
        } else {
            if (fullRoi.roiNet < MIN_ROI_NET) {
                reasons += RefusalReason(
                    RefusalCode.ROI_BELOW_THRESHOLD,
                    "ROI net=${fullRoi.roiNet.toPlainString()} < ${MIN_ROI_NET.toPlainString()} " +
                        "(turnover=${fullRoi.turnover.toPlainString()}, pnl=${fullRoi.pnl.toPlainString()}, n=${fullRoi.nBets})",
                )
            }
            if (clvPositiveOnAll && fullRoi.roiNet.signum() <= 0) {
                reasons += RefusalReason(
                    RefusalCode.CLV_POSITIVE_ROI_NONPOSITIVE,
                    "CLV положителен на 95% CI, но ROI net=${fullRoi.roiNet.toPlainString()} ≤ 0 — " +
                        "признак негодного эталона, допуск не выдаётся до проверки",
                )
            }
        }

        val leakHours = draft.sensitivity.lookback.filter { it.leakSuspected }.map { "lookback=${it.hours}ч" } +
            draft.sensitivity.settlementOffset.filter { it.leakSuspected }.map { "offset=${it.hours}ч" }
        if (leakHours.isNotEmpty()) {
            reasons += RefusalReason(
                RefusalCode.LEAK_SUSPECTED,
                "признак утечки LEAK_SUSPECTED: ${leakHours.joinToString(", ")}",
            )
        }

        val coverageViolation = coverageViolation(draft, declaredStrata.map { it.market }.toSet())
        if (coverageViolation != null) {
            reasons += RefusalReason(RefusalCode.COVERAGE_INSUFFICIENT, coverageViolation)
        }

        if (thresholds != null) {
            val sizingViolations = thresholdViolations(draft.sizing, thresholds)
            if (sizingViolations.isNotEmpty()) {
                reasons += RefusalReason(
                    RefusalCode.SIZING_THRESHOLD_EXCEEDED,
                    "сайзинг выше порогов конституции: ${sizingViolations.joinToString("; ")}",
                )
            }
            for (entry in draft.stress) {
                val violations = thresholdViolations(entry.metrics, thresholds)
                if (violations.isNotEmpty()) {
                    reasons += RefusalReason(
                        RefusalCode.STRESS_FAILED,
                        "стресс ${entry.scenario}: ${violations.joinToString("; ")}",
                    )
                }
            }
        }

        if (reasons.isNotEmpty()) return refused(reasons)

        val certificate = PolicyCertificate(
            accountId = draft.input.accountId,
            policyVersion = draft.input.policyVersion,
            constitutionVersion = draft.input.constitutionVersion,
            bankroll = draft.input.bankroll,
            issuedAt = draft.generatedAt,
            reportId = draft.reportId,
            admittedStrata = admitted.sortedWith(STRATUM_ORDER),
        )
        return ValidationDecision(
            status = DecisionStatus.GRANTED,
            reasons = emptyList(),
            certificate = certificate,
        )
    }

    private val STRATUM_ORDER: Comparator<Stratum> =
        compareBy<Stratum>({ it.market.value }, { it.league })

    private fun declaredStrata(draft: ValidationReportDraft): List<Stratum> {
        val clvStrata = draft.clv.map { Stratum(it.market.toMarketKey(), it.league) }
        val roiStrata = draft.roi
            .filter { it.market != null && it.league != null && !it.referenceOnly }
            .map { Stratum(it.market!!.toMarketKey(), it.league!!) }
        return (clvStrata + roiStrata).distinct().sortedWith(STRATUM_ORDER)
    }

    private fun pValues(
        declared: List<Stratum>,
        entries: Map<Pair<Stratum, MarginMethod>, ClvEntry>,
        method: MarginMethod,
    ): Map<Stratum, BigDecimal> = declared.associateWith { stratum ->
        val entry = entries[stratum to method] ?: return@associateWith BigDecimal.ONE
        pValue(entry.summary)
    }

    private fun significantPositive(
        entry: ClvEntry?,
        stratum: Stratum,
        holm: HolmResult,
    ): Boolean {
        if (entry == null) return false
        val summary = entry.summary
        return summary.nBets > 0 &&
            summary.mean.signum() > 0 &&
            summary.ciLow.signum() > 0 &&
            holm.isRejected(stratum)
    }

    private fun describe(
        entry: ClvEntry?,
        stratum: Stratum,
        holm: HolmResult,
    ): String {
        if (entry == null) return "нет данных"
        val adjusted = holm.entries.firstOrNull { it.stratum == stratum }?.adjustedPValue
        return "mean=${entry.summary.mean.toPlainString()}, " +
            "ci=[${entry.summary.ciLow.toPlainString()}, ${entry.summary.ciHigh.toPlainString()}], " +
            "n_bets=${entry.summary.nBets}, p_holm=${adjusted?.toPlainString() ?: "н/д"}"
    }

    /**
     * p-значение односторонней проверки CLV > 0 по контрактному `MetricSummary`:
     * стандартная ошибка восстанавливается из 95%-го интервала кластерного bootstrap
     * (`(ci_high − ci_low) / (2·1.96)`), z = mean / se. Это позволяет gate оставаться
     * чистой функцией отчёта, не храня распределение bootstrap в JSON-контракте.
     */
    private fun pValue(summary: MetricSummary): BigDecimal {
        if (summary.nBets <= 0) return BigDecimal.ONE
        val mean = summary.mean.toDouble()
        val halfWidth = summary.ciHigh.subtract(summary.ciLow).toDouble() / 2.0
        if (halfWidth <= 1e-15) {
            return if (mean > 0.0) BigDecimal.ZERO else BigDecimal.ONE
        }
        val standardError = halfWidth / Z_975
        val z = mean / standardError
        val p = 1.0 - normalCdf(z)
        return BigDecimal.valueOf(p.coerceIn(0.0, 1.0)).setScale(P_SCALE, RoundingMode.HALF_UP)
    }

    /** Приближение нормальной CDF (Abramowitz & Stegun 26.2.17), достаточно для Holm при alpha=0.05. */
    private fun normalCdf(z: Double): Double {
        val x = abs(z)
        val t = 1.0 / (1.0 + 0.2316419 * x)
        val density = 0.3989422804014327 * exp(-x * x / 2.0)
        val tail = density * t * (
            0.319381530 + t * (
                -0.356563782 + t * (
                    1.781477937 + t * (-1.821255978 + t * 1.330274429)
                    )
                )
            )
        return if (z >= 0.0) 1.0 - tail else tail
    }

    private fun coverageViolation(
        draft: ValidationReportDraft,
        declaredMarkets: Set<MarketKey>,
    ): String? {
        val relevant = draft.coverage.filter {
            it.season in draft.input.seasons &&
                (declaredMarkets.isEmpty() || it.market.toMarketKey() in declaredMarkets)
        }
        if (relevant.isEmpty()) {
            return "покрытие не раскрыто для сезонов ${draft.input.seasons} и рынков ${declaredMarkets.map { it.value }}"
        }
        val fullSeasons = draft.input.seasons.filter { season ->
            val entries = relevant.filter { it.season == season }
            declaredMarkets.isNotEmpty() &&
                declaredMarkets.all { market -> entries.any { it.market.toMarketKey() == market } } &&
                entries.none { it.limitedCoverage }
        }
        if (fullSeasons.isEmpty()) {
            val summary = relevant
                .sortedWith(compareBy({ it.season }, { it.market.toMarketKey().value }))
                .joinToString("; ") {
                    "сезон ${it.season} ${it.market.toMarketKey().value}: покрытие ${it.clvEligibleShare.toPlainString()}, " +
                        "исключено ${it.excludedFromClvShare.toPlainString()}, limited=${it.limitedCoverage}"
                }
            return "нет сезона с полным покрытием Pinnacle для допуска; $summary"
        }
        return null
    }

    private fun thresholdViolations(
        metrics: SizingMetrics,
        thresholds: ConstitutionThresholds,
    ): List<String> {
        val violations = mutableListOf<String>()
        if (metrics.drawdownThreshold.compareTo(thresholds.drawdownThreshold) != 0) {
            violations += "drawdown_threshold=${metrics.drawdownThreshold.toPlainString()} " +
                "≠ конституция ${thresholds.drawdownThreshold.toPlainString()}"
        }
        if (metrics.probRuin > thresholds.maxProbRuin) {
            violations += "P(ruin)=${metrics.probRuin.toPlainString()} > ${thresholds.maxProbRuin.toPlainString()}"
        }
        if (metrics.probDrawdownGtThreshold > thresholds.maxProbDrawdown) {
            violations += "P(drawdown>X)=${metrics.probDrawdownGtThreshold.toPlainString()} " +
                "> ${thresholds.maxProbDrawdown.toPlainString()}"
        }
        if (metrics.cvar < thresholds.minCvar) {
            violations += "CVaR=${metrics.cvar.toPlainString()} < ${thresholds.minCvar.toPlainString()}"
        }
        return violations
    }

    private fun refused(reasons: List<RefusalReason>): ValidationDecision =
        ValidationDecision(
            status = DecisionStatus.REFUSED,
            reasons = reasons.sortedBy { it.code.ordinal },
            certificate = null,
        )
}
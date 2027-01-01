package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.validate.internal.domain.MetricSummary
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.exp

data class DecisionOutcome(
    val decision: Decision,
    val reasons: List<String>,
)

/**
 * Правило решения исследовательской гипотезы (ADR-0040, REQ-VALIDATE-009..011).
 *
 * `INSUFFICIENT_DATA` — нарушен любой порог достаточности протокола или нет
 * компаратора. `CONTINUE_RESEARCH` — скорректированное по семейству p-значение
 * основной метрики ≤ alpha в пользу гипотезы и знак CLV Shin/proportional совпадает.
 * Иначе `REJECT_CANDIDATE`. Решение не является допуском и не выдаёт
 * `PolicyCertificate`; `gate_m1_evidence` всегда `false`.
 */
object HypothesisDecision {
    private const val Z_975 = 1.959963984540054
    private const val P_SCALE = 12

    fun decide(
        protocol: HypothesisProtocol,
        oos: EvaluationMetrics,
        family: FamilyCorrection,
        comparatorAvailable: Boolean,
    ): DecisionOutcome {
        val rule = protocol.decisionRule
        val insufficient = mutableListOf<String>()

        if (oos.nBets == 0 || oos.nEvents == 0) {
            insufficient += "OOS пуст или не содержит ставок (n_bets=${oos.nBets}, n_events=${oos.nEvents})"
        }
        if (oos.nEvents < rule.minOosEvents) {
            insufficient += "n_events=${oos.nEvents} < min_oos_events=${rule.minOosEvents}"
        }
        if (oos.nBets < rule.minOosBets) {
            insufficient += "n_bets=${oos.nBets} < min_oos_bets=${rule.minOosBets}"
        }
        if (protocol.primaryMetric == PrimaryMetric.CLV_SHIN &&
            oos.clvCoverage < rule.minClvCoverage
        ) {
            insufficient += "покрытие CLV=${oos.clvCoverage.toPlainString()} " +
                "< min_clv_coverage=${rule.minClvCoverage.toPlainString()}"
        }
        val primary = primarySummary(protocol, oos)
        if (primary == null) {
            insufficient += "нет данных основной метрики ${protocol.primaryMetric}: bootstrap-интервал недоступен"
        }
        if (!comparatorAvailable) {
            insufficient += "нет компаратора: оценка без базы сравнения не проводится"
        }
        if (insufficient.isNotEmpty()) {
            return DecisionOutcome(Decision.INSUFFICIENT_DATA, insufficient)
        }

        val summary = primary!!
        val effectPositive = summary.mean.signum() > 0
        val signMismatch = clvSignMismatch(oos)
        val alpha = rule.alpha
        val withinAlpha = family.adjustedP <= alpha

        val reasons = mutableListOf<String>()
        reasons += "основная метрика ${protocol.primaryMetric}: " +
            "mean=${summary.mean.toPlainString()}, ci=[" +
            "${summary.ciLow.toPlainString()}, ${summary.ciHigh.toPlainString()}], " +
            "n_bets=${summary.nBets}, n_events=${summary.nEvents}"
        reasons += "p_raw=${family.rawP.toPlainString()}, p_adjusted=${family.adjustedP.toPlainString()}, " +
            "alpha=${alpha.toPlainString()}, family_size=${family.familySize}"
        if (signMismatch) {
            reasons += "знак CLV не совпадает: Shin=${oos.clvShin?.mean?.toPlainString()}, " +
                "proportional=${oos.clvProportional?.mean?.toPlainString()}"
        }

        if (withinAlpha && effectPositive && !signMismatch) {
            return DecisionOutcome(Decision.CONTINUE_RESEARCH, reasons.toList())
        }

        if (family.rawP <= alpha && family.adjustedP > alpha) {
            reasons += "сырое p=${family.rawP.toPlainString()} ≤ alpha=${alpha.toPlainString()}, " +
                "но скорректированное Holm p=${family.adjustedP.toPlainString()} > alpha " +
                "(family_size=${family.familySize}): вывод по сырому p запрещён"
        } else if (!withinAlpha) {
            reasons += "скорректированное p=${family.adjustedP.toPlainString()} > " +
                "alpha=${alpha.toPlainString()}"
        }
        if (!effectPositive) {
            reasons += "эффект основной метрики не положителен: mean=${summary.mean.toPlainString()}"
        }
        if (signMismatch) {
            reasons += "вывод о крае отклонён из-за расхождения знака CLV"
        }
        return DecisionOutcome(Decision.REJECT_CANDIDATE, reasons.toList())
    }

    fun primarySummary(protocol: HypothesisProtocol, oos: EvaluationMetrics): MetricSummary? =
        when (protocol.primaryMetric) {
            PrimaryMetric.CLV_SHIN -> oos.clvShin
            PrimaryMetric.ROI_NET -> oos.roiBootstrap
        }

    fun clvSignMismatch(oos: EvaluationMetrics): Boolean {
        val shin = oos.clvShin?.mean ?: return false
        val proportional = oos.clvProportional?.mean ?: return false
        return shin.signum() != proportional.signum()
    }

    /** Односторонняя p-оценка `mean > 0` по bootstrap-интервалу (та же формула, что в Gate M1). */
    fun oneSidedPValue(summary: MetricSummary?): BigDecimal {
        if (summary == null || summary.nBets <= 0) return BigDecimal.ONE.setScale(P_SCALE, RoundingMode.HALF_UP)
        val mean = summary.mean.toDouble()
        val halfWidth = summary.ciHigh.subtract(summary.ciLow).toDouble() / 2.0
        if (halfWidth <= 1e-15) {
            return if (mean > 0.0) {
                BigDecimal.ZERO.setScale(P_SCALE, RoundingMode.HALF_UP)
            } else {
                BigDecimal.ONE.setScale(P_SCALE, RoundingMode.HALF_UP)
            }
        }
        val standardError = halfWidth / Z_975
        val z = mean / standardError
        val p = 1.0 - normalCdf(z)
        return BigDecimal.valueOf(p.coerceIn(0.0, 1.0)).setScale(P_SCALE, RoundingMode.HALF_UP)
    }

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
}

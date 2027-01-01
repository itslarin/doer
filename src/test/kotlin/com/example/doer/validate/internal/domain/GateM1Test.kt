package com.example.doer.validate.internal.domain

import com.example.doer.risk.Stratum
import com.example.doer.shared.AccountId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.validate.ValidationTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class GateM1Test {

    private val positiveSummary = MetricSummary(
        mean = BigDecimal("0.0123456789"),
        ciLow = BigDecimal("0.0040000000"),
        ciHigh = BigDecimal("0.0200000000"),
        nBets = 8,
        nEvents = 6,
    )

    private fun positiveReport(): ValidationReport {
        val base = ValidationTestSupport.grantedReport()
        return base.copy(
            clv = base.clv.map { entry ->
                entry.copy(
                    summary = positiveSummary.copy(
                        mean = if (entry.method == MarginMethod.PROPORTIONAL) {
                            BigDecimal("0.0110000000")
                        } else {
                            positiveSummary.mean
                        },
                    ),
                )
            },
        )
    }

    private fun positiveThresholds() = ConstitutionThresholds(
        maxProbRuin = BigDecimal("0.01"),
        drawdownThreshold = BigDecimal("0.20"),
        maxProbDrawdown = BigDecimal("0.10"),
        minCvar = BigDecimal("-0.05"),
    )

    private fun codes(decision: ValidationDecision): List<RefusalCode> =
        decision.reasons.map { it.code }

    @Test
    fun `положительный OOS-результат счёта - сертификат на тройку и заявленные страты`() {
        val report = positiveReport()
        val decision = GateM1.decide(report)

        assertEquals(DecisionStatus.GRANTED, decision.status)
        assertTrue(decision.reasons.isEmpty())
        assertNotNull(decision.certificate)
        val certificate = decision.certificate!!
        assertEquals(AccountId("acc-1"), certificate.accountId)
        assertEquals("policy-v1", certificate.policyVersion)
        assertEquals("constitution-v1", certificate.constitutionVersion)
        assertEquals(0, BigDecimal("300000.00").compareTo(certificate.bankroll))
        assertEquals(report.reportId, certificate.reportId)
        assertEquals(report.generatedAt, certificate.issuedAt)
        assertEquals(listOf(Stratum(Market.X1X2.toMarketKey(), "E0")), certificate.admittedStrata)
    }

    @Test
    fun `отрицательный CLV или широкий интервал - отказ с числами без сертификата`() {
        val report = positiveReport()
        val wide = positiveSummary.copy(
            mean = BigDecimal("0.0010000000"),
            ciLow = BigDecimal("-0.0020000000"),
            ciHigh = BigDecimal("0.0040000000"),
        )
        val refused = GateM1.decide(
            report.copy(clv = report.clv.map { it.copy(summary = wide) }),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertTrue(RefusalCode.CLV_NOT_SIGNIFICANT in codes(refused))
        val detail = refused.reasons.first { it.code == RefusalCode.CLV_NOT_SIGNIFICANT }.detail
        assertTrue(detail.contains("ci=["))
        assertTrue(detail.contains("mean="))
    }

    @Test
    fun `ROI ниже 2 процентов net - отказ ROI_BELOW_THRESHOLD`() {
        val report = positiveReport()
        val refused = GateM1.decide(
            report.copy(
                roi = report.roi.map {
                    if (it.market == null && it.scope == RoiScope.ALL_MATCHES) {
                        it.copy(roiNet = BigDecimal("0.0150000000"), pnl = BigDecimal("450.00"))
                    } else {
                        it
                    }
                },
            ),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertTrue(RefusalCode.ROI_BELOW_THRESHOLD in codes(refused))
        assertTrue(refused.reasons.first { it.code == RefusalCode.ROI_BELOW_THRESHOLD }.detail.contains("0.015"))
    }

    @Test
    fun `только in-sample - допуск gate M1 не выдаётся`() {
        val decision = GateM1.decide(positiveReport(), sample = ValidationSample.IN_SAMPLE)

        assertEquals(DecisionStatus.REFUSED, decision.status)
        assertNull(decision.certificate)
        assertTrue(RefusalCode.IN_SAMPLE_ONLY in codes(decision))
    }

    @Test
    fun `CLV положителен при ROI неположительном - признак негодного эталона`() {
        val report = positiveReport()
        val refused = GateM1.decide(
            report.copy(
                roi = report.roi.map {
                    if (it.market == null && it.scope == RoiScope.ALL_MATCHES) {
                        it.copy(roiNet = BigDecimal.ZERO, pnl = BigDecimal.ZERO)
                    } else {
                        it
                    }
                },
            ),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertTrue(RefusalCode.CLV_POSITIVE_ROI_NONPOSITIVE in codes(refused))
        assertTrue(RefusalCode.ROI_BELOW_THRESHOLD in codes(refused))
    }

    @Test
    fun `расхождение знака Shin и proportional отклоняет вывод`() {
        val report = positiveReport()
        val refused = GateM1.decide(
            report.copy(
                clv = report.clv.map {
                    if (it.method == MarginMethod.PROPORTIONAL) {
                        it.copy(
                            summary = positiveSummary.copy(
                                mean = BigDecimal("-0.0010000000"),
                                ciLow = BigDecimal("-0.0040000000"),
                                ciHigh = BigDecimal("0.0020000000"),
                            ),
                        )
                    } else {
                        it
                    }
                },
            ),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertTrue(RefusalCode.CLV_SIGN_MISMATCH in codes(refused))
    }

    @Test
    fun `признак утечки LEAK_SUSPECTED блокирует допуск`() {
        val report = positiveReport()
        val refused = GateM1.decide(
            report.copy(
                sensitivity = report.sensitivity.copy(
                    lookback = report.sensitivity.lookback.map {
                        if (it.hours == 24) it.copy(leakSuspected = true) else it
                    },
                ),
            ),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertTrue(RefusalCode.LEAK_SUSPECTED in codes(refused))
    }

    @Test
    fun `провал калибровки - ранний стоп до CLV и ROI`() {
        val report = positiveReport()
        val refused = GateM1.decide(
            report.copy(
                calibration = report.calibration.map {
                    if (it.market == Market.X1X2) it.copy(calibrationFailed = true) else it
                },
            ),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertEquals(listOf(RefusalCode.CALIBRATION_FAILED), codes(refused))
    }

    @Test
    fun `стратегия-заглушка producesEvidence=false - не доказательство и без сертификата`() {
        val refused = GateM1.decide(positiveReport().copy(producesEvidence = false))

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertEquals(listOf(RefusalCode.NOT_EVIDENCE), codes(refused))
    }

    @Test
    fun `сезон с неполным покрытием не может быть единственным основанием допуска`() {
        val report = positiveReport()
        val limited = CoverageEntry(
            season = "2526",
            market = Market.X1X2,
            matchesTotal = 10,
            matchesClvEligible = 5,
            clvEligibleShare = BigDecimal("0.500000"),
            excludedFromClvShare = BigDecimal("0.500000"),
            limitedCoverage = true,
        )
        val refused = GateM1.decide(
            report.copy(
                input = report.input.copy(seasons = listOf("2526")),
                coverage = listOf(limited),
            ),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertTrue(RefusalCode.COVERAGE_INSUFFICIENT in codes(refused))
    }

    @Test
    fun `пороги конституции - смена порога меняет вердикт, в paper пороги не обязательны`() {
        val report = positiveReport()
        val granted = GateM1.decide(report, thresholds = positiveThresholds())
        assertEquals(DecisionStatus.GRANTED, granted.status)

        val strict = GateM1.decide(
            report,
            thresholds = positiveThresholds().copy(maxProbRuin = BigDecimal("0.0005")),
        )
        assertEquals(DecisionStatus.REFUSED, strict.status)
        assertTrue(RefusalCode.SIZING_THRESHOLD_EXCEEDED in codes(strict))
        assertTrue(strict.reasons.first { it.code == RefusalCode.SIZING_THRESHOLD_EXCEEDED }.detail.contains("P(ruin)"))

        val paperWithoutThresholds = GateM1.decide(report, thresholds = null)
        assertEquals(DecisionStatus.GRANTED, paperWithoutThresholds.status)
    }

    @Test
    fun `провал стресс-сценария при допустимом сайзинге - STRESS_FAILED`() {
        val report = positiveReport()
        val stressed = report.stress.map {
            if (it.scenario == StressScenario.ROI_MINUS_2) {
                it.copy(metrics = it.metrics.copy(probRuin = BigDecimal("0.200000")))
            } else {
                it
            }
        }
        val refused = GateM1.decide(
            report.copy(stress = stressed),
            thresholds = positiveThresholds(),
        )

        assertEquals(DecisionStatus.REFUSED, refused.status)
        assertNull(refused.certificate)
        assertEquals(listOf(RefusalCode.STRESS_FAILED), codes(refused))
        assertTrue(refused.reasons.single().detail.contains("ROI_MINUS_2"))
    }

    @Test
    fun `сертификат недействителен при смене любого элемента тройки или чужом счёте`() {
        val certificate = GateM1.decide(positiveReport()).certificate!!
        val triple = certificate.triple
        assertTrue(certificate.isValidFor(triple))
        assertTrue(
            certificate.isValidFor(
                AccountId("acc-1"), "policy-v1", "constitution-v1", BigDecimal("300000.0"),
            ),
        )
        assertFalse(certificate.isValidFor(triple.copy(accountId = AccountId("acc-2"))))
        assertFalse(certificate.isValidFor(triple.copy(policyVersion = "policy-v2")))
        assertFalse(certificate.isValidFor(triple.copy(constitutionVersion = "constitution-v2")))
        assertFalse(certificate.isValidFor(triple.copy(bankroll = BigDecimal("300001.00"))))
    }
}
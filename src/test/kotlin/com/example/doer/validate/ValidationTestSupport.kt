package com.example.doer.validate

import com.example.doer.shared.AccountId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.validate.internal.domain.CalibrationEntry
import com.example.doer.validate.internal.domain.ClvEntry
import com.example.doer.validate.internal.domain.CoverageEntry
import com.example.doer.validate.internal.domain.DecisionStatus
import com.example.doer.validate.internal.domain.LookbackSensitivityEntry
import com.example.doer.validate.internal.domain.MarginMethod
import com.example.doer.validate.internal.domain.MetricSummary
import com.example.doer.validate.internal.domain.OffsetSensitivityEntry
import com.example.doer.risk.PolicyCertificate
import com.example.doer.risk.Stratum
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

object ValidationTestSupport {

    val generatedAt: Instant = Instant.parse("2026-12-25T12:00:00Z")
    val issuedAt: Instant = Instant.parse("2026-12-25T12:00:01Z")

    private fun summary(mean: String = "0.0123456789"): MetricSummary = MetricSummary(
        mean = BigDecimal(mean),
        ciLow = BigDecimal("-0.0040000000"),
        ciHigh = BigDecimal("0.0280000000"),
        nBets = 8,
        nEvents = 6,
    )

    private fun sizing(): SizingMetrics = SizingMetrics(
        probRuin = BigDecimal("0.001000"),
        probDrawdownGtThreshold = BigDecimal("0.050000"),
        drawdownThreshold = BigDecimal("0.200000"),
        maxRequiredStake = BigDecimal("4500.000000"),
        cvar = BigDecimal("-0.030000"),
        nSimulations = 1000,
        seed = 0,
    )

    private fun sensitivity(): SensitivityReport {
        val lookback = listOf(24, 48, 72, 120).map { hours ->
            LookbackSensitivityEntry(
                hours = hours,
                clvShin = summary(),
                clvProportional = summary("0.0110000000"),
                roiNet = BigDecimal("0.030000"),
                leakSuspected = false,
                baseline = hours == 72,
                conservative = hours == 120,
            )
        }
        val offsets = listOf(24, 48, 72, 120).map { hours ->
            OffsetSensitivityEntry(
                hours = hours,
                roiNet = BigDecimal("0.030000"),
                pnl = BigDecimal("900.000000"),
                pendingBets = 0,
                leakSuspected = false,
                baseline = hours == 48,
                conservative = hours == 120,
            )
        }
        return SensitivityReport(lookback, offsets)
    }

    fun grantedReport(): ValidationReport = ValidationReport(
        reportId = "report-1",
        generatedAt = generatedAt,
        configuration = ValidationConfiguration(
            lookbackHours = 72,
            settlementOffsetHours = 48,
            bootstrapSeed = 0,
            bootstrapReplicates = 10_000,
        ),
        input = ValidationInput(
            accountId = AccountId("acc-1"),
            policyVersion = "policy-v1",
            constitutionVersion = "constitution-v1",
            bankroll = BigDecimal("300000.00"),
            strategyVersion = "stub-v1",
            seasons = listOf("2324", "2425"),
            missingTimeFixtures = 1,
        ),
        producesEvidence = true,
        notice = "прогон с доказательством",
        calibration = listOf(
            CalibrationEntry(
                market = Market.X1X2,
                league = "E0",
                strategyLogLoss = BigDecimal("0.650000"),
                marketLogLoss = BigDecimal("0.640000"),
                nBets = 10,
                calibrationFailed = false,
                note = "covered subset",
            ),
            CalibrationEntry(
                market = Market.OU_2_5,
                league = "E0",
                strategyLogLoss = BigDecimal("0.690000"),
                marketLogLoss = BigDecimal("0.690000"),
                nBets = 4,
                calibrationFailed = false,
            ),
        ),
        clv = listOf(
            ClvEntry(Market.X1X2, "E0", MarginMethod.SHIN, summary(), coverageLimited = false),
            ClvEntry(
                Market.X1X2, "E0", MarginMethod.PROPORTIONAL, summary("0.0110000000"),
                coverageLimited = false,
            ),
        ),
        roi = listOf(
            RoiEntry(
                market = null,
                league = null,
                scope = RoiScope.ALL_MATCHES,
                roiNet = BigDecimal("0.030000"),
                turnover = BigDecimal("30000.000000"),
                pnl = BigDecimal("900.000000"),
                nBets = 14,
                referenceOnly = true,
            ),
            RoiEntry(
                market = Market.X1X2,
                league = "E0",
                scope = RoiScope.ALL_MATCHES,
                roiNet = BigDecimal("0.025000"),
                turnover = BigDecimal("20000.000000"),
                pnl = BigDecimal("500.000000"),
                nBets = 10,
                referenceOnly = false,
            ),
            RoiEntry(
                market = Market.X1X2,
                league = "E0",
                scope = RoiScope.CLV_COVERED,
                roiNet = BigDecimal("0.040000"),
                turnover = BigDecimal("12000.000000"),
                pnl = BigDecimal("480.000000"),
                nBets = 8,
                referenceOnly = false,
            ),
        ),
        coverage = listOf(
            CoverageEntry(
                season = "2425",
                market = Market.X1X2,
                matchesTotal = 10,
                matchesClvEligible = 8,
                clvEligibleShare = BigDecimal("0.800000"),
                excludedFromClvShare = BigDecimal("0.200000"),
                limitedCoverage = false,
            ),
            CoverageEntry(
                season = "2425",
                market = Market.OU_2_5,
                matchesTotal = 10,
                matchesClvEligible = 0,
                clvEligibleShare = BigDecimal("0.000000"),
                excludedFromClvShare = BigDecimal("1.000000"),
                limitedCoverage = true,
            ),
        ),
        sensitivity = sensitivity(),
        sizing = sizing(),
        stress = listOf(
            StressEntry(StressScenario.ROI_0, sizing()),
            StressEntry(StressScenario.ROI_MINUS_2, sizing()),
        ),
        decision = ValidationDecision(
            status = DecisionStatus.GRANTED,
            reasons = emptyList(),
            certificate = PolicyCertificate(
                accountId = AccountId("acc-1"),
                policyVersion = "policy-v1",
                constitutionVersion = "constitution-v1",
                bankroll = BigDecimal("300000.00"),
                issuedAt = issuedAt,
                reportId = "report-1",
                admittedStrata = listOf(Stratum(Market.X1X2.toMarketKey(), "E0")),
            ),
        ),
    )

    fun refusedNotEvidenceReport(): ValidationReport = grantedReport().copy(
        producesEvidence = false,
        notice = "стратегия-заглушка, не доказательство (producesEvidence=false)",
        decision = ValidationDecision(
            status = DecisionStatus.REFUSED,
            reasons = listOf(
                RefusalReason(
                    RefusalCode.NOT_EVIDENCE,
                    "producesEvidence=false: прогон помечен «не доказательство»",
                ),
            ),
            certificate = null,
        ),
    )
}
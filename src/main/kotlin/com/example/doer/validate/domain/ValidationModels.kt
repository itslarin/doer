package com.example.doer.validate.domain

import com.example.doer.shared.AccountId
import com.example.doer.shared.Market
import java.math.BigDecimal
import java.time.Instant

/** Метод снятия маржи (ADR-0012): Shin основной, proportional контрольный. */
enum class MarginMethod { SHIN, PROPORTIONAL }

/** Область ROI: полная выборка матчей или покрытое CLV-подмножество. */
enum class RoiScope { ALL_MATCHES, CLV_COVERED }

enum class StressScenario { ROI_0, ROI_MINUS_2 }

enum class DecisionStatus { GRANTED, REFUSED }

/** Природа выборки для gate M1: допуск только по out-of-sample истории счёта. */
enum class ValidationSample { OUT_OF_SAMPLE, IN_SAMPLE }

/**
 * Числовые пороги конституции счёта (Q-0014), а не константы спеки/кода.
 * В paper допуск по порогам не требуется: null означает «пороги не заданы».
 */
data class ConstitutionThresholds(
    val maxProbRuin: BigDecimal,
    val drawdownThreshold: BigDecimal,
    val maxProbDrawdown: BigDecimal,
    val minCvar: BigDecimal,
) {
    init {
        require(maxProbRuin >= BigDecimal.ZERO && maxProbRuin <= BigDecimal.ONE) {
            "maxProbRuin вне [0,1]"
        }
        require(drawdownThreshold >= BigDecimal.ZERO) { "drawdownThreshold не может быть отрицательным" }
        require(maxProbDrawdown >= BigDecimal.ZERO && maxProbDrawdown <= BigDecimal.ONE) {
            "maxProbDrawdown вне [0,1]"
        }
    }
}

/** Коды отказа gate M1 (`validate-report.schema.json#RefusalReason`). */
enum class RefusalCode {
    CALIBRATION_FAILED,
    CLV_NOT_SIGNIFICANT,
    CLV_SIGN_MISMATCH,
    ROI_BELOW_THRESHOLD,
    CLV_POSITIVE_ROI_NONPOSITIVE,
    IN_SAMPLE_ONLY,
    LEAK_SUSPECTED,
    COVERAGE_INSUFFICIENT,
    SIZING_THRESHOLD_EXCEEDED,
    STRESS_FAILED,
    NOT_EVIDENCE,
}

/** Страта валидации: рынок × лига. */
data class Stratum(
    val market: Market,
    val league: String,
) {
    init {
        require(league.isNotBlank()) { "league не может быть пустой" }
    }
}

/** Сводка метрики с доверительным интервалом кластерного bootstrap. */
data class MetricSummary(
    val mean: BigDecimal,
    val ciLow: BigDecimal,
    val ciHigh: BigDecimal,
    val nBets: Int,
    val nEvents: Int,
) {
    init {
        require(nBets >= 0) { "nBets не может быть отрицательным" }
        require(nEvents >= 0) { "nEvents не может быть отрицательным" }
        require(ciLow <= ciHigh) { "ci_low не может быть больше ci_high" }
    }
}

data class CalibrationEntry(
    val market: Market,
    val league: String,
    val strategyLogLoss: BigDecimal,
    val marketLogLoss: BigDecimal,
    val nBets: Int,
    val calibrationFailed: Boolean,
    val note: String? = null,
) {
    init {
        require(league.isNotBlank()) { "league не может быть пустой" }
        require(nBets >= 0) { "nBets не может быть отрицательным" }
    }
}

data class ClvEntry(
    val market: Market,
    val league: String,
    val method: MarginMethod,
    val summary: MetricSummary,
    val coverageLimited: Boolean,
) {
    init {
        require(league.isNotBlank()) { "league не может быть пустой" }
    }
}

data class RoiEntry(
    val market: Market?,
    val league: String?,
    val scope: RoiScope,
    val roiNet: BigDecimal,
    val turnover: BigDecimal,
    val pnl: BigDecimal,
    val nBets: Int,
    val referenceOnly: Boolean,
) {
    init {
        require(league == null || league.isNotBlank()) { "league не может быть пустой строкой" }
        require(nBets >= 0) { "nBets не может быть отрицательным" }
    }
}

data class CoverageEntry(
    val season: String,
    val market: Market,
    val matchesTotal: Int,
    val matchesClvEligible: Int,
    val clvEligibleShare: BigDecimal,
    val excludedFromClvShare: BigDecimal,
    val limitedCoverage: Boolean,
) {
    init {
        require(season.isNotBlank()) { "season не может быть пустым" }
        require(matchesTotal >= 0) { "matchesTotal не может быть отрицательным" }
        require(matchesClvEligible in 0..matchesTotal) {
            "matchesClvEligible=$matchesClvEligible вне 0..$matchesTotal"
        }
        require(clvEligibleShare >= BigDecimal.ZERO && clvEligibleShare <= BigDecimal.ONE) {
            "clvEligibleShare вне [0,1]"
        }
        require(excludedFromClvShare >= BigDecimal.ZERO && excludedFromClvShare <= BigDecimal.ONE) {
            "excludedFromClvShare вне [0,1]"
        }
    }
}

data class LookbackSensitivityEntry(
    val hours: Int,
    val clvShin: MetricSummary,
    val clvProportional: MetricSummary,
    val roiNet: BigDecimal,
    val leakSuspected: Boolean,
    val baseline: Boolean,
    val conservative: Boolean,
) {
    init {
        require(hours > 0) { "hours должен быть положительным" }
    }
}

data class OffsetSensitivityEntry(
    val hours: Int,
    val roiNet: BigDecimal,
    val pnl: BigDecimal,
    val pendingBets: Int,
    val leakSuspected: Boolean,
    val baseline: Boolean,
    val conservative: Boolean,
) {
    init {
        require(hours > 0) { "hours должен быть положительным" }
        require(pendingBets >= 0) { "pendingBets не может быть отрицательным" }
    }
}

/** Чувствительность к lookback и settlement offset; сетка минимум из 4 значений. */
data class SensitivityReport(
    val lookback: List<LookbackSensitivityEntry>,
    val settlementOffset: List<OffsetSensitivityEntry>,
) {
    init {
        require(lookback.size >= 4) { "сетка lookback должна содержать минимум 4 значения" }
        require(settlementOffset.size >= 4) {
            "сетка settlement offset должна содержать минимум 4 значения"
        }
    }
}

/** Метрики Monte Carlo / block-bootstrap сайзинга (REQ-VALIDATE-007). */
data class SizingMetrics(
    val probRuin: BigDecimal,
    val probDrawdownGtThreshold: BigDecimal,
    val drawdownThreshold: BigDecimal,
    val maxRequiredStake: BigDecimal,
    val cvar: BigDecimal,
    val nSimulations: Int,
    val seed: Long,
) {
    init {
        require(probRuin >= BigDecimal.ZERO && probRuin <= BigDecimal.ONE) {
            "probRuin вне [0,1]"
        }
        require(probDrawdownGtThreshold >= BigDecimal.ZERO && probDrawdownGtThreshold <= BigDecimal.ONE) {
            "probDrawdownGtThreshold вне [0,1]"
        }
        require(drawdownThreshold >= BigDecimal.ZERO) { "drawdownThreshold не может быть отрицательным" }
        require(maxRequiredStake >= BigDecimal.ZERO) { "maxRequiredStake не может быть отрицательным" }
        require(nSimulations >= 1) { "nSimulations должен быть ≥ 1" }
    }
}

data class StressEntry(
    val scenario: StressScenario,
    val metrics: SizingMetrics,
)

data class RefusalReason(
    val code: RefusalCode,
    val detail: String,
) {
    init {
        require(detail.isNotBlank()) { "detail отказа не может быть пустым" }
    }
}

/** Тройка привязки сертификата допуска к счёту (REQ-RISK-003, REQ-VALIDATE-003, ADR-0020). */
data class PolicyTriple(
    val accountId: AccountId,
    val policyVersion: String,
    val constitutionVersion: String,
    val bankroll: BigDecimal,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(policyVersion.isNotBlank()) { "policyVersion не может быть пустым" }
        require(constitutionVersion.isNotBlank()) { "constitutionVersion не может быть пустым" }
        require(bankroll >= BigDecimal.ZERO) { "bankroll не может быть отрицательным" }
    }
}

/** Сертификат допуска счёта на тройку (политика, конституция, банкролл), ADR-0020. */
data class PolicyCertificate(
    val accountId: AccountId,
    val policyVersion: String,
    val constitutionVersion: String,
    val bankroll: BigDecimal,
    val issuedAt: Instant,
    val reportId: String,
    val admittedStrata: List<Stratum>,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(policyVersion.isNotBlank()) { "policyVersion не может быть пустым" }
        require(constitutionVersion.isNotBlank()) { "constitutionVersion не может быть пустым" }
        require(bankroll >= BigDecimal.ZERO) { "bankroll не может быть отрицательным" }
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
        require(admittedStrata.isNotEmpty()) { "admittedStrata не может быть пустым" }
    }

    val triple: PolicyTriple
        get() = PolicyTriple(accountId, policyVersion, constitutionVersion, bankroll)

    /**
     * Сертификат действителен только для той же тройки и того же счёта
     * (REQ-RISK-003, REQ-VALIDATE-003). Смена любого элемента аннулирует сертификат.
     */
    fun isValidFor(triple: PolicyTriple): Boolean =
        accountId == triple.accountId &&
            policyVersion == triple.policyVersion &&
            constitutionVersion == triple.constitutionVersion &&
            bankroll.compareTo(triple.bankroll) == 0

    fun isValidFor(
        accountId: AccountId,
        policyVersion: String,
        constitutionVersion: String,
        bankroll: BigDecimal,
    ): Boolean = isValidFor(PolicyTriple(accountId, policyVersion, constitutionVersion, bankroll))
}

/** Решение gate M1: либо сертификат без причин отказа, либо отказ с причинами. */
data class ValidationDecision(
    val status: DecisionStatus,
    val reasons: List<RefusalReason>,
    val certificate: PolicyCertificate?,
) {
    init {
        when (status) {
            DecisionStatus.GRANTED -> {
                require(certificate != null) { "GRANTED требует сертификат" }
                require(reasons.isEmpty()) { "GRANTED не может содержать причины отказа" }
            }

            DecisionStatus.REFUSED -> {
                require(certificate == null) { "REFUSED не может содержать сертификат" }
                require(reasons.isNotEmpty()) { "REFUSED требует хотя бы одну причину" }
            }
        }
    }
}

data class ValidationConfiguration(
    val lookbackHours: Int,
    val settlementOffsetHours: Int,
    val bootstrapSeed: Long,
    val bootstrapReplicates: Int,
) {
    init {
        require(lookbackHours >= 0) { "lookbackHours не может быть отрицательным" }
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
        require(bootstrapReplicates >= 1) { "bootstrapReplicates должен быть ≥ 1" }
    }
}

data class ValidationInput(
    val accountId: AccountId,
    val policyVersion: String,
    val constitutionVersion: String,
    val bankroll: BigDecimal,
    val strategyVersion: String,
    val seasons: List<String>,
    val timezone: String = TIMEZONE,
    val missingTimeFixtures: Int = 0,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(policyVersion.isNotBlank()) { "policyVersion не может быть пустым" }
        require(constitutionVersion.isNotBlank()) { "constitutionVersion не может быть пустым" }
        require(bankroll >= BigDecimal.ZERO) { "bankroll не может быть отрицательным" }
        require(strategyVersion.isNotBlank()) { "strategyVersion не может быть пустым" }
        require(seasons.isNotEmpty()) { "seasons не может быть пустым" }
        require(seasons.all { it.isNotBlank() }) { "seasons не может содержать пустые значения" }
        require(timezone == TIMEZONE) { "временная база архива — $TIMEZONE" }
        require(missingTimeFixtures >= 0) { "missingTimeFixtures не может быть отрицательным" }
    }

    companion object {
        const val TIMEZONE = "Europe/London"
    }
}

/**
 * Контракт отчёта валидации `validate-report-v1` (REQ-VALIDATE-001..007, ADR-0024).
 */
data class ValidationReport(
    val schemaVersion: String = SCHEMA_VERSION,
    val reportId: String,
    val generatedAt: Instant,
    val configuration: ValidationConfiguration,
    val input: ValidationInput,
    val producesEvidence: Boolean,
    val notice: String,
    val calibration: List<CalibrationEntry>,
    val clv: List<ClvEntry>,
    val roi: List<RoiEntry>,
    val coverage: List<CoverageEntry>,
    val sensitivity: SensitivityReport,
    val sizing: SizingMetrics,
    val stress: List<StressEntry>,
    val decision: ValidationDecision,
) {
    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
        require(notice.isNotBlank()) { "notice не может быть пустым" }
        require(stress.size >= 2) { "stress должен содержать минимум 2 сценария" }
    }

    companion object {
        const val SCHEMA_VERSION = "validate-report-v1"
    }
}

/**
 * Содержимое отчёта до вердикта gate M1: чистая функция [GateM1] получает
 * draft (без `decision`) и возвращает `ValidationDecision`, после чего
 * [withDecision] собирает контрактный [ValidationReport].
 */
data class ValidationReportDraft(
    val schemaVersion: String = ValidationReport.SCHEMA_VERSION,
    val reportId: String,
    val generatedAt: Instant,
    val configuration: ValidationConfiguration,
    val input: ValidationInput,
    val producesEvidence: Boolean,
    val notice: String,
    val calibration: List<CalibrationEntry>,
    val clv: List<ClvEntry>,
    val roi: List<RoiEntry>,
    val coverage: List<CoverageEntry>,
    val sensitivity: SensitivityReport,
    val sizing: SizingMetrics,
    val stress: List<StressEntry>,
) {
    init {
        require(schemaVersion == ValidationReport.SCHEMA_VERSION) {
            "schemaVersion должен быть ${ValidationReport.SCHEMA_VERSION}"
        }
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
        require(notice.isNotBlank()) { "notice не может быть пустым" }
        require(stress.size >= 2) { "stress должен содержать минимум 2 сценария" }
    }

    fun withDecision(decision: ValidationDecision): ValidationReport = ValidationReport(
        schemaVersion = schemaVersion,
        reportId = reportId,
        generatedAt = generatedAt,
        configuration = configuration,
        input = input,
        producesEvidence = producesEvidence,
        notice = notice,
        calibration = calibration,
        clv = clv,
        roi = roi,
        coverage = coverage,
        sensitivity = sensitivity,
        sizing = sizing,
        stress = stress,
        decision = decision,
    )
}

fun ValidationReport.toDraft(): ValidationReportDraft = ValidationReportDraft(
    schemaVersion = schemaVersion,
    reportId = reportId,
    generatedAt = generatedAt,
    configuration = configuration,
    input = input,
    producesEvidence = producesEvidence,
    notice = notice,
    calibration = calibration,
    clv = clv,
    roi = roi,
    coverage = coverage,
    sensitivity = sensitivity,
    sizing = sizing,
    stress = stress,
)

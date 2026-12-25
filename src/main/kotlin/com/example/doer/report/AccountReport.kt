package com.example.doer.report

import com.example.doer.risk.CertificateAdmission
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.UserId
import java.math.BigDecimal
import java.time.Instant

/** Строка открытия счёта в отчёте отдельно от счётчика касаний (REQ-REPORT-004). */
data class AccountOpeningReportRow(
    val accountId: AccountId,
    val actorId: UserId,
    val ownerId: UserId,
    val openedAt: Instant,
    val genesisAmount: Money,
    val relatedStoppedAccountId: AccountId?,
)

/** Окно отчёта счёта: полуоткрытое `[from, to)` (ADR-0028). */
data class ReportPeriod(
    val from: Instant,
    val to: Instant,
) {
    init {
        require(from.isBefore(to)) { "окно отчёта: from должен быть раньше to" }
    }
}

/** Метрики счёта за окно; деньги — paper-единицы до Q-0008 (ADR-0028). */
data class AccountMetrics(
    val openingBankroll: Money,
    val closingBankroll: Money,
    val realizedPnl: Money,
    val turnover: Money,
    /** null при нулевом обороте. */
    val roi: BigDecimal?,
    /** Максимум доли просадки от пика банкролла в окне, [0,1]. */
    val maxDrawdown: BigDecimal,
    /** Объёмный fill rate; null, если в окне не было ордеров. */
    val fillRate: BigDecimal?,
    val placedVolume: Money,
    val filledVolume: Money,
    val ordersPlaced: Int,
    /** null без CAP-INTAKE (Q-0007); иначе доля [0,1]. */
    val autoResolutionShare: BigDecimal?,
) {
    init {
        require(maxDrawdown >= BigDecimal.ZERO && maxDrawdown <= BigDecimal.ONE) {
            "maxDrawdown вне [0,1]"
        }
        require(fillRate == null || (fillRate >= BigDecimal.ZERO && fillRate <= BigDecimal.ONE)) {
            "fillRate вне [0,1]"
        }
        require(autoResolutionShare == null || (autoResolutionShare >= BigDecimal.ZERO && autoResolutionShare <= BigDecimal.ONE)) {
            "autoResolutionShare вне [0,1]"
        }
        require(ordersPlaced >= 0) { "ordersPlaced не может быть отрицательным" }
        require(placedVolume.units.signum() >= 0) { "placedVolume не может быть отрицательным" }
        require(filledVolume.units.signum() >= 0) { "filledVolume не может быть отрицательным" }
        require(turnover.units.signum() >= 0) { "turnover не может быть отрицательным" }
        require(roi == null || turnover.units.signum() > 0) { "roi возможен только при положительном turnover" }
    }
}

/** Цель M4 на счёт: 50 000 paper-единиц/мес в среднем на горизонте 12+ месяцев (ADR-0020). */
data class M4GoalProgress(
    val targetMonthlyAverage: Money,
    val horizonMonths: Int,
    val observedMonths: Int,
    val averageMonthlyPnl: Money?,
    val horizonReached: Boolean,
    val note: String,
) {
    init {
        require(targetMonthlyAverage.isPositive) { "targetMonthlyAverage должен быть положительным" }
        require(horizonMonths >= 1) { "horizonMonths должен быть ≥ 1" }
        require(observedMonths >= 0) { "observedMonths не может быть отрицательным" }
        require(horizonReached == (observedMonths >= horizonMonths)) {
            "horizonReached должен совпадать с observedMonths >= horizonMonths"
        }
        require(note.isNotBlank()) { "note не может быть пустым" }
    }
}

enum class M1Status { NOT_EVALUATED, GRANTED, REFUSED }

/**
 * Свидетельство M1 для одного счёта (по результату GateM1/AccountAdmissionService).
 * Отчёт принимает только свидетельство своего счёта (ADR-0028).
 */
data class AccountM1Evidence(
    val accountId: AccountId,
    val status: M1Status,
    val refusalCodes: List<String> = emptyList(),
    val certificateAdmission: CertificateAdmission? = null,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(refusalCodes.none { it.isBlank() }) { "refusalCodes не может содержать пустые значения" }
    }
}

/** Критерии M1 на счёт; отчёт — наблюдение, допуск даёт GateM1/CertificateAdmission. */
data class M1CriteriaView(
    val accountId: AccountId,
    val clvPrimary: String,
    val roiConfirming: String,
    val roiNetThreshold: BigDecimal,
    val status: M1Status,
    val refusalCodes: List<String>,
    val certificateAdmission: CertificateAdmission?,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(clvPrimary.isNotBlank()) { "clvPrimary не может быть пустым" }
        require(roiConfirming.isNotBlank()) { "roiConfirming не может быть пустым" }
        require(roiNetThreshold > BigDecimal.ZERO) { "roiNetThreshold должен быть положительным" }
        require(refusalCodes.none { it.isBlank() }) { "refusalCodes не может содержать пустые значения" }
    }
}

/**
 * Отчёт счёта `account-report-v1` за окно `[from, to)` (REQ-REPORT-001…004,
 * ADR-0028). Агрегирует только свой счёт; чтение не меняет Ledger/конфигурацию;
 * отчёт — окно наблюдения, действия из него не следуют (ADR-0005).
 */
data class AccountReport(
    val schemaVersion: String = SCHEMA_VERSION,
    val reportId: String,
    val generatedAt: Instant,
    val accountId: AccountId,
    val period: ReportPeriod,
    val metrics: AccountMetrics,
    val trackRecord: TrackRecordReport,
    val m4: M4GoalProgress,
    val m1: M1CriteriaView,
    val opening: AccountOpeningReportRow?,
    val humanTouchesInWorkCycle: Int,
    val notice: String,
) {
    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(m1.accountId == accountId) { "m1 относится к другому счёту" }
        require(humanTouchesInWorkCycle >= 0) { "humanTouchesInWorkCycle не может быть отрицательным" }
        require(notice.isNotBlank()) { "notice не может быть пустым" }
    }

    companion object {
        const val SCHEMA_VERSION = "account-report-v1"
        const val NOTICE =
            "Отчёт — окно наблюдения; действия из него не следуют (ADR-0005). " +
                "Денежные значения — paper-единицы до Q-0008."
    }
}

package com.example.doer.report.internal.domain

import com.example.doer.report.AccountM1Evidence
import com.example.doer.report.M1CriteriaView
import com.example.doer.report.M1Status
import com.example.doer.shared.AccountId
import java.math.BigDecimal

/**
 * Критерии M1 на счёт (`REQ-REPORT-003`, `ADR-0010`, `ADR-0024`, `ADR-0028`).
 * Отчёт показывает критерии и свидетельство своего счёта; допуск выдаёт
 * `GateM1`/`CertificateAdmission`, а не отчёт.
 */
object M1Criteria {
    val ROI_NET_THRESHOLD: BigDecimal = BigDecimal("0.02")

    const val CLV_PRIMARY: String =
        "CLV > 0 out-of-sample (95%, Shin и proportional, знак совпадает)"
    const val ROI_CONFIRMING: String = "ROI >= 0.02 net"

    fun view(accountId: AccountId, evidence: AccountM1Evidence?): M1CriteriaView {
        if (evidence != null) {
            require(evidence.accountId == accountId) {
                "свидетельство M1 относится к счёту ${evidence.accountId.value}, а не ${accountId.value}"
            }
        }
        return M1CriteriaView(
            accountId = accountId,
            clvPrimary = CLV_PRIMARY,
            roiConfirming = ROI_CONFIRMING,
            roiNetThreshold = ROI_NET_THRESHOLD,
            status = evidence?.status ?: M1Status.NOT_EVALUATED,
            refusalCodes = evidence?.refusalCodes ?: emptyList(),
            certificateAdmission = evidence?.certificateAdmission,
        )
    }
}

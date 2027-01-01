package com.example.doer.validate.internal.domain

import com.example.doer.risk.Stratum
import com.example.doer.shared.AccountId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.validate.ValidationTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class ValidationModelsTest {

    private fun invalid(block: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java, block)
    }

    @Test
    fun `контракт отчёта принимает согласованный sample`() {
        val report = ValidationTestSupport.grantedReport()
        assertEquals("validate-report-v1", report.schemaVersion)
        assertEquals("Europe/London", report.input.timezone)
        assertEquals(DecisionStatus.GRANTED, report.decision.status)
    }

    @Test
    fun `непустые обязательные поля отклоняются`() {
        val report = ValidationTestSupport.grantedReport()
        invalid { report.copy(reportId = " ") }
        invalid { report.copy(notice = "") }
        invalid { report.copy(schemaVersion = "validate-report-v2") }
        invalid { report.copy(configuration = report.configuration.copy(bootstrapReplicates = 0)) }
        invalid { report.copy(input = report.input.copy(strategyVersion = " ")) }
        invalid { report.copy(input = report.input.copy(seasons = emptyList())) }
        invalid { report.copy(input = report.input.copy(timezone = "UTC")) }
        invalid { report.copy(input = report.input.copy(missingTimeFixtures = -1)) }
    }

    @Test
    fun `решение gate M1 согласовано с сертификатом и причинами отказа`() {
        val report = ValidationTestSupport.grantedReport()
        val certificate = report.decision.certificate!!
        val reason = RefusalReason(RefusalCode.NOT_EVIDENCE, "не доказательство")

        invalid { ValidationDecision(DecisionStatus.GRANTED, emptyList(), null) }
        invalid { ValidationDecision(DecisionStatus.GRANTED, listOf(reason), certificate) }
        invalid { ValidationDecision(DecisionStatus.REFUSED, emptyList(), null) }
        invalid { ValidationDecision(DecisionStatus.REFUSED, listOf(reason), certificate) }
        invalid { RefusalReason(RefusalCode.NOT_EVIDENCE, " ") }
    }

    @Test
    fun `сертификат требует непустые поля и непустой список страт`() {
        val certificate = ValidationTestSupport.grantedReport().decision.certificate!!
        invalid { certificate.copy(policyVersion = "") }
        invalid { certificate.copy(constitutionVersion = " ") }
        invalid { certificate.copy(reportId = "") }
        invalid { certificate.copy(accountId = AccountId("")) }
        invalid { certificate.copy(bankroll = BigDecimal("-1")) }
        invalid { certificate.copy(admittedStrata = emptyList()) }
        invalid { Stratum(Market.X1X2.toMarketKey(), " ") }
    }

    @Test
    fun `инварианты метрик, покрытия и чувствительности`() {
        invalid {
            MetricSummary(BigDecimal("1"), BigDecimal("2"), BigDecimal("1"), 1, 1)
        }
        invalid {
            CoverageEntry("2425", Market.X1X2, 2, 3, BigDecimal.ONE, BigDecimal.ZERO, false)
        }
        invalid {
            CoverageEntry("2425", Market.X1X2, 2, 1, BigDecimal("1.5"), BigDecimal.ZERO, false)
        }
        invalid {
            SizingMetrics(
                probRuin = BigDecimal("1.1"),
                probDrawdownGtThreshold = BigDecimal.ZERO,
                drawdownThreshold = BigDecimal.ZERO,
                maxRequiredStake = BigDecimal.ZERO,
                cvar = BigDecimal.ZERO,
                nSimulations = 1,
                seed = 0,
            )
        }
        invalid {
            SizingMetrics(
                probRuin = BigDecimal.ZERO,
                probDrawdownGtThreshold = BigDecimal.ZERO,
                drawdownThreshold = BigDecimal.ZERO,
                maxRequiredStake = BigDecimal.ZERO,
                cvar = BigDecimal.ZERO,
                nSimulations = 0,
                seed = 0,
            )
        }
        invalid {
            SensitivityReport(emptyList(), ValidationTestSupport.grantedReport().sensitivity.settlementOffset)
        }
    }

    @Test
    fun `временные метки контракта - Instant, неизменяемые данные`() {
        val report = ValidationTestSupport.grantedReport()
        assertEquals(Instant.parse("2026-12-25T12:00:00Z"), report.generatedAt)
        assertEquals(Instant.parse("2026-12-25T12:00:01Z"), report.decision.certificate?.issuedAt)
    }
}
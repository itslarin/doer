package com.example.doer.validate.internal.domain

import com.example.doer.shared.soccer.Market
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
    }
}
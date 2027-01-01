package com.example.doer.report

import com.example.doer.report.adapter.outbound.json.AccountReportJson
import com.example.doer.report.domain.M1Criteria
import com.example.doer.risk.CertificateAdmission
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.SourceId
import com.example.doer.shared.UserId
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.stream.Collectors

class AccountReportJsonTest {
    private val period = ReportPeriod(
        Instant.parse("2026-12-01T00:00:00Z"),
        Instant.parse("2027-01-01T00:00:00Z"),
    )

    private fun schema(name: String): String {
        val active = Path.of("openspec/changes/add-report/design/$name")
        if (Files.exists(active)) return Files.readString(active)
        val archive = Path.of("openspec/changes/archive")
        val dirs = Files.list(archive).use { it.collect(Collectors.toList()) }
        val archived = dirs.firstOrNull { it.fileName.toString().endsWith("-add-report") }
            ?: error("архив change add-report не найден")
        return Files.readString(archived.resolve("design/$name"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun readObject(json: String, path: String): Map<String, Any?> =
        JsonPath.read<Any>(json, path) as Map<String, Any?>

    private fun schemaKeys(schemaText: String, path: String): Set<String> =
        readObject(schemaText, path).keys

    private fun schemaList(schemaText: String, path: String): List<String> =
        JsonPath.read<Any>(schemaText, path) as List<String>

    private fun assertMatchesSchemaObject(
        schemaText: String,
        defName: String?,
        jsonPath: String,
        json: String,
    ) {
        val prefix = if (defName == null) "$" else "$['\$defs'].$defName"
        val allowed = schemaKeys(schemaText, "$prefix.properties")
        val required = schemaList(schemaText, "$prefix.required").toSet()
        val actual = readObject(json, jsonPath).keys
        assertTrue(actual.containsAll(required), "$jsonPath: не хватает обязательных полей ${required - actual}")
        assertTrue(allowed.containsAll(actual), "$jsonPath: лишние поля ${actual - allowed}")
    }

    private fun fullReport(): AccountReport = AccountReport(
        reportId = "report-1",
        generatedAt = Instant.parse("2027-01-02T00:00:00Z"),
        accountId = AccountId("acc-1"),
        period = period,
        metrics = AccountMetrics(
            openingBankroll = Money.of("300000"),
            closingBankroll = Money.of("300950"),
            realizedPnl = Money.of("950"),
            turnover = Money.of("1000"),
            roi = BigDecimal("0.95"),
            maxDrawdown = BigDecimal("0.00333333"),
            fillRate = BigDecimal("1"),
            placedVolume = Money.of("1000"),
            filledVolume = Money.of("1000"),
            ordersPlaced = 1,
            autoResolutionShare = BigDecimal("0.75"),
        ),
        trackRecord = TrackRecordReport(
            sources = listOf(
                SourceTrackRecordRow(
                    sourceId = SourceId("S1"),
                    counts = TrackRecordCounts(won = 1, lost = 1, notActionable = 1, unresolved = 1),
                    total = 4,
                ),
            ),
            strategies = listOf(
                StrategyTrackRecordRow(
                    strategyVersion = "v1",
                    recommendations = 4,
                    composed = 2,
                    refused = 1,
                    counts = TrackRecordCounts(won = 1, lost = 1),
                    turnover = Money.of("150"),
                    realizedPnl = Money.of("50"),
                    roi = BigDecimal("0.333333"),
                ),
            ),
        ),
        m4 = M4GoalProgress(
            targetMonthlyAverage = Money.of("50000"),
            horizonMonths = 12,
            observedMonths = 2,
            averageMonthlyPnl = Money.of("123.45"),
            horizonReached = false,
            note = "наблюдение",
        ),
        m1 = M1CriteriaView(
            accountId = AccountId("acc-1"),
            clvPrimary = M1Criteria.CLV_PRIMARY,
            roiConfirming = M1Criteria.ROI_CONFIRMING,
            roiNetThreshold = M1Criteria.ROI_NET_THRESHOLD,
            status = M1Status.GRANTED,
            refusalCodes = listOf("A_CODE", "B_CODE"),
            certificateAdmission = CertificateAdmission.Admitted,
        ),
        opening = AccountOpeningReportRow(
            accountId = AccountId("acc-1"),
            actorId = UserId("actor-1"),
            ownerId = UserId("owner-1"),
            openedAt = Instant.parse("2026-11-15T12:00:00Z"),
            genesisAmount = Money.of("300000"),
            relatedStoppedAccountId = AccountId("acc-0"),
        ),
        humanTouchesInWorkCycle = 0,
        notice = AccountReport.NOTICE,
    )

    private fun emptyReport(): AccountReport = AccountReport(
        reportId = "report-2",
        generatedAt = Instant.parse("2027-01-02T00:00:00Z"),
        accountId = AccountId("acc-2"),
        period = period,
        metrics = AccountMetrics(
            openingBankroll = Money.ZERO,
            closingBankroll = Money.ZERO,
            realizedPnl = Money.ZERO,
            turnover = Money.ZERO,
            roi = null,
            maxDrawdown = BigDecimal.ZERO,
            fillRate = null,
            placedVolume = Money.ZERO,
            filledVolume = Money.ZERO,
            ordersPlaced = 0,
            autoResolutionShare = null,
        ),
        trackRecord = TrackRecordReport(emptyList(), emptyList()),
        m4 = M4GoalProgress(
            targetMonthlyAverage = Money.of("50000"),
            horizonMonths = 12,
            observedMonths = 0,
            averageMonthlyPnl = null,
            horizonReached = false,
            note = "наблюдение",
        ),
        m1 = M1CriteriaView(
            accountId = AccountId("acc-2"),
            clvPrimary = M1Criteria.CLV_PRIMARY,
            roiConfirming = M1Criteria.ROI_CONFIRMING,
            roiNetThreshold = M1Criteria.ROI_NET_THRESHOLD,
            status = M1Status.NOT_EVALUATED,
            refusalCodes = emptyList(),
            certificateAdmission = null,
        ),
        opening = null,
        humanTouchesInWorkCycle = 0,
        notice = AccountReport.NOTICE,
    )

    private fun summary(): AccountReportsSummary = AccountReportsSummary(
        generatedAt = Instant.parse("2027-01-02T00:00:00Z"),
        period = period,
        accounts = listOf(
            AccountSummaryRow(
                accountId = AccountId("acc-1"),
                realizedPnl = Money.of("950"),
                closingBankroll = Money.of("300950"),
                m4AverageMonthlyPnl = Money.of("123.45"),
                m4HorizonReached = false,
                m1Status = M1Status.GRANTED,
            ),
            AccountSummaryRow(
                accountId = AccountId("acc-2"),
                realizedPnl = Money.of("-50"),
                closingBankroll = Money.of("99950"),
                m4AverageMonthlyPnl = null,
                m4HorizonReached = false,
                m1Status = M1Status.NOT_EVALUATED,
            ),
        ),
        totalRealizedPnl = Money.of("900"),
        notice = AccountReportsSummary.NOTICE,
    )

    @Test
    fun `сериализация отчёта детерминирована и переживает round-trip`() {
        listOf(fullReport(), emptyReport()).forEach { report ->
            val json = AccountReportJson.encode(report)
            assertEquals(json, AccountReportJson.encode(report))
            val decoded = AccountReportJson.decode(json)
            assertEquals(report, decoded)
            assertEquals(json, AccountReportJson.encode(decoded))
        }
        val emptyJson = AccountReportJson.encode(emptyReport())
        assertTrue(emptyJson.contains("\"roi\": null"))
        assertTrue(emptyJson.contains("\"fill_rate\": null"))
        assertTrue(emptyJson.contains("\"auto_resolution_share\": null"))
        assertTrue(emptyJson.contains("\"opening\": null"))
    }

    @Test
    fun `отчёт соответствует account-report schema`() {
        val schemaText = schema("account-report.schema.json")
        val fullJson = AccountReportJson.encode(fullReport())
        val full = readObject(fullJson, "$")
        assertEquals(schemaKeys(schemaText, "$.properties"), full.keys)
        assertTrue(full.keys.containsAll(schemaList(schemaText, "$.required")))
        assertMatchesSchemaObject(schemaText, null, "$", fullJson)
        assertMatchesSchemaObject(schemaText, "Period", "$.period", fullJson)
        assertMatchesSchemaObject(schemaText, "AccountMetrics", "$.metrics", fullJson)
        assertMatchesSchemaObject(schemaText, "TrackRecordReport", "$.track_record", fullJson)
        assertMatchesSchemaObject(schemaText, "SourceTrackRecordRow", "$.track_record.sources[0]", fullJson)
        assertMatchesSchemaObject(schemaText, "TrackRecordCounts", "$.track_record.sources[0].counts", fullJson)
        assertMatchesSchemaObject(schemaText, "StrategyTrackRecordRow", "$.track_record.strategies[0]", fullJson)
        assertMatchesSchemaObject(schemaText, "TrackRecordCounts", "$.track_record.strategies[0].counts", fullJson)
        assertMatchesSchemaObject(schemaText, "M4GoalProgress", "$.m4", fullJson)
        assertMatchesSchemaObject(schemaText, "M1CriteriaView", "$.m1", fullJson)
        assertMatchesSchemaObject(schemaText, "OpeningReportRow", "$.opening", fullJson)

        val emptyJson = AccountReportJson.encode(emptyReport())
        assertMatchesSchemaObject(schemaText, null, "$", emptyJson)
        assertMatchesSchemaObject(schemaText, "AccountMetrics", "$.metrics", emptyJson)
        assertMatchesSchemaObject(schemaText, "TrackRecordReport", "$.track_record", emptyJson)
        assertMatchesSchemaObject(schemaText, "M1CriteriaView", "$.m1", emptyJson)
    }

    @Test
    fun `сводка детерминирована, переживает round-trip и соответствует schema`() {
        val summary = summary()
        val json = AccountReportJson.encodeSummary(summary)
        assertEquals(json, AccountReportJson.encodeSummary(summary))
        assertEquals(summary, AccountReportJson.decodeSummary(json))
        val schemaText = schema("account-report-summary.schema.json")
        val actual = readObject(json, "$")
        assertEquals(schemaKeys(schemaText, "$.properties"), actual.keys)
        assertTrue(actual.keys.containsAll(schemaList(schemaText, "$.required")))
        assertMatchesSchemaObject(schemaText, null, "$", json)
        assertMatchesSchemaObject(schemaText, "AccountSummaryRow", "$.accounts[0]", json)
        assertMatchesSchemaObject(schemaText, "AccountSummaryRow", "$.accounts[1]", json)
    }
}

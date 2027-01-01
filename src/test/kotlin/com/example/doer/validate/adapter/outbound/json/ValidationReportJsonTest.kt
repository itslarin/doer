package com.example.doer.validate.adapter.outbound.json

import com.example.doer.validate.ValidationTestSupport
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class ValidationReportJsonTest {

    private val schemaText: String = listOf(
        Path.of("openspec/changes/add-mvp0b-basketball/design/validate-report.schema.json"),
        Path.of("openspec/changes/archive/2026-12-27-add-mvp0b-basketball/design/validate-report.schema.json"),
    ).first { Files.exists(it) }.let(Files::readString)

    @Suppress("UNCHECKED_CAST")
    private fun readObject(json: String, path: String): Map<String, Any?> =
        JsonPath.read<Any>(json, path) as Map<String, Any?>

    private fun schemaKeys(path: String): Set<String> = readObject(schemaText, path).keys

    private fun schemaList(path: String): List<String> =
        JsonPath.read<Any>(schemaText, path) as List<String>

    private fun assertMatchesSchemaObject(
        defName: String?,
        jsonPath: String,
        json: String,
    ) {
        val prefix = if (defName == null) "$" else "$['\$defs'].$defName"
        val allowed = schemaKeys("$prefix.properties")
        val required = schemaList("$prefix.required").toSet()
        val actual = readObject(json, jsonPath).keys
        assertTrue(actual.containsAll(required), "$jsonPath: не хватает обязательных полей ${required - actual}")
        assertTrue(allowed.containsAll(actual), "$jsonPath: лишние поля ${actual - allowed}")
    }

    private fun assertReportMatchesSchema(json: String, granted: Boolean) {
        val schemaProperties = schemaKeys("$.properties")
        val required = schemaList("$.required").toSet()
        val report = readObject(json, "$")
        assertEquals(schemaProperties, report.keys)
        assertTrue(report.keys.containsAll(required))

        assertMatchesSchemaObject(null, "$", json)
        assertMatchesSchemaObject("MetricSummary", "$.clv[0].summary", json)
        assertMatchesSchemaObject("ClvEntry", "$.clv[0]", json)
        assertMatchesSchemaObject("CalibrationEntry", "$.calibration[0]", json)
        assertMatchesSchemaObject("CalibrationEntry", "$.calibration[1]", json)
        assertMatchesSchemaObject("RoiEntry", "$.roi[0]", json)
        assertMatchesSchemaObject("CoverageEntry", "$.coverage[0]", json)
        assertMatchesSchemaObject(
            "LookbackSensitivityEntry", "$.sensitivity.lookback[0]", json,
        )
        assertMatchesSchemaObject(
            "OffsetSensitivityEntry", "$.sensitivity.settlement_offset[0]", json,
        )
        assertMatchesSchemaObject("SizingMetrics", "$.sizing", json)
        assertMatchesSchemaObject("StressEntry", "$.stress[0]", json)
        assertMatchesSchemaObject("SizingMetrics", "$.stress[0].metrics", json)
        if (granted) {
            assertMatchesSchemaObject("Certificate", "$.decision.certificate", json)
            assertMatchesSchemaObject(
                "Stratum", "$.decision.certificate.admitted_strata[0]", json,
            )
        } else {
            assertMatchesSchemaObject("RefusalReason", "$.decision.reasons[0]", json)
        }
    }

    @Test
    fun `сериализация детерминирована и переживает round-trip`() {
        listOf(
            ValidationTestSupport.grantedReport() to true,
            ValidationTestSupport.refusedNotEvidenceReport() to false,
        ).forEach { (report, granted) ->
            val json = ValidationReportJson.encode(report)
            assertEquals(json, ValidationReportJson.encode(report))
            val decoded = ValidationReportJson.decode(json)
            assertEquals(report, decoded)
            assertEquals(json, ValidationReportJson.encode(decoded))
            assertReportMatchesSchema(json, granted)
        }
    }

    @Test
    fun `контракт содержит версию схемы, зерно, Europe London и десятичные строки`() {
        val report = ValidationTestSupport.grantedReport()
        val json = ValidationReportJson.encode(report)

        assertEquals("validate-report-v1", JsonPath.read<Any>(json, "$.schema_version"))
        assertEquals("Europe/London", JsonPath.read<Any>(json, "$.input.timezone"))
        assertEquals(0, (JsonPath.read<Any>(json, "$.configuration.bootstrap_seed") as Number).toInt())
        assertEquals(1, (JsonPath.read<Any>(json, "$.input.missing_time_fixtures") as Number).toInt())

        val mean = JsonPath.read<Any>(json, "$.clv[0].summary.mean")
        assertTrue(mean is String, "CLV mean должен быть строкой BigDecimal")
        assertTrue(Regex("^-?[0-9]+(\\.[0-9]+)?$").matches(mean as String))
        assertTrue(JsonPath.read<Any>(json, "$.sizing.prob_ruin") is String)
        assertTrue(JsonPath.read<Any>(json, "$.configuration.bootstrap_seed") is Number)
        assertTrue(JsonPath.read<Any>(json, "$.stress[0].metrics.drawdown_threshold") is String)
        assertFalse(json.contains("\"note\": null"), "необязательное поле note не сериализуется как null")
        assertTrue(json.contains("\"note\": \"covered subset\""))
    }

    @Test
    fun `порядок разделов отчёта - калибровка первая, далее CLV, ROI, покрытие и решение`() {
        val json = ValidationReportJson.encode(ValidationTestSupport.grantedReport())
        val calibration = json.indexOf("\"calibration\":")
        val clv = json.indexOf("\"clv\":")
        val roi = json.indexOf("\"roi\":")
        val coverage = json.indexOf("\"coverage\":")
        val sensitivity = json.indexOf("\"sensitivity\":")
        val sizing = json.indexOf("\"sizing\":")
        val stress = json.indexOf("\"stress\":")
        val decision = json.indexOf("\"decision\":")
        assertTrue(calibration in 1 until clv)
        assertTrue(clv in 1 until roi)
        assertTrue(roi in 1 until coverage)
        assertTrue(coverage in 1 until sensitivity)
        assertTrue(sensitivity in 1 until sizing)
        assertTrue(sizing in 1 until stress)
        assertTrue(stress in 1 until decision)
    }
}
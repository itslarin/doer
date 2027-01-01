package com.example.doer.validate.internal.hypothesis.adapter.outbound.json

import com.example.doer.validate.hypothesis.HypothesisTestSupport
import com.example.doer.validate.internal.hypothesis.domain.HypothesisVersion
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class HypothesisJsonTest {

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    @Test
    fun `протокол сериализуется детерминированно и переживает round-trip`() {
        val protocol = HypothesisTestSupport.protocol()
        val json = HypothesisJson.encodeProtocol(protocol)
        assertEquals(json, HypothesisJson.encodeProtocol(protocol))
        val decoded = HypothesisJson.decodeProtocol(json)
        assertEquals(protocol, decoded)
        assertEquals(json, HypothesisJson.encodeProtocol(decoded))

        val hash = HypothesisJson.protocolHash(protocol)
        assertEquals(sha256(json), hash)
        assertEquals(hash, HypothesisJson.protocolHash(decoded))
        assertTrue(Regex("^[0-9a-f]{64}$").matches(hash))
    }

    @Test
    fun `изменение любого поля протокола меняет хэш`() {
        val base = HypothesisTestSupport.protocol()
        val baseHash = HypothesisJson.protocolHash(base)
        assertNotEquals(baseHash, HypothesisJson.protocolHash(base.copy(seed = 42)))
        assertNotEquals(baseHash, HypothesisJson.protocolHash(base.copy(version = HypothesisVersion(2))))
        assertNotEquals(baseHash, HypothesisJson.protocolHash(base.copy(familySize = 2)))
        assertNotEquals(
            baseHash,
            HypothesisJson.protocolHash(
                base.copy(decisionRule = base.decisionRule.copy(alpha = java.math.BigDecimal("0.10"))),
            ),
        )
    }

    @Test
    fun `канонический порядок множеств и словарей сохраняется при round-trip`() {
        val protocol = HypothesisTestSupport.protocol()
            .copy(
                dataset = HypothesisTestSupport.protocol().dataset.copy(
                    seasons = listOf("2526", "2425"),
                    tournaments = listOf("E1", "E0"),
                    extra = mapOf("b" to "2", "a" to "1"),
                ),
            )
        val json = HypothesisJson.encodeProtocol(protocol)
        assertTrue(json.contains("\"seasons\": [\n      \"2425\",\n      \"2526\"\n    ]"), json)
        assertTrue(json.contains("\"tournaments\": [\n      \"E0\",\n      \"E1\"\n    ]"), json)
        assertTrue(json.indexOf("\"a\": \"1\"") < json.indexOf("\"b\": \"2\""), json)
        val decoded = HypothesisJson.decodeProtocol(json)
        assertEquals(listOf("2425", "2526"), decoded.dataset.seasons)
        assertEquals(listOf("E0", "E1"), decoded.dataset.tournaments)
        assertEquals(json, HypothesisJson.encodeProtocol(decoded))
    }

    @Test
    fun `отчёт сериализуется детерминированно и переживает round-trip`() {
        val evaluation = HypothesisTestSupport.evaluation()
        val json = HypothesisJson.encodeEvaluation(evaluation)
        assertEquals(json, HypothesisJson.encodeEvaluation(evaluation))
        val decoded = HypothesisJson.decodeEvaluation(json)
        assertEquals(evaluation, decoded)
        assertEquals(json, HypothesisJson.encodeEvaluation(decoded))
    }

    @Test
    fun `контракт отчёта содержит версию, хэш протокола, решение и пометку не-доказательства`() {
        val protocol = HypothesisTestSupport.protocol()
        val evaluation = HypothesisTestSupport.evaluation(protocol = protocol)
        val json = HypothesisJson.encodeEvaluation(evaluation)

        assertEquals("hypothesis-evaluation-v1", JsonPath.read<Any>(json, "$.schema_version"))
        assertEquals(HypothesisJson.protocolHash(protocol), JsonPath.read<Any>(json, "$.protocol_hash"))
        assertEquals("CONTINUE_RESEARCH", JsonPath.read<Any>(json, "$.decision"))
        assertEquals(false, JsonPath.read<Any>(json, "$.gate_m1_evidence"))
        assertTrue(JsonPath.read<String>(json, "$.notice").contains("не доказательство Gate M1"))
        assertEquals(10, (JsonPath.read<Any>(json, "$.splits.out_of_sample.metrics.n_bets") as Number).toInt())
        assertTrue(JsonPath.read<Any>(json, "$.family.raw_p") is String)
        assertTrue(JsonPath.read<Any>(json, "$.family.adjusted_p") is String)
        assertTrue(Regex("^-?[0-9]+(\\.[0-9]+)?$").matches(JsonPath.read<String>(json, "$.family.alpha")))
        assertTrue(JsonPath.read<String>(json, "$.notice").contains("PolicyCertificate не выдаётся"))
        assertTrue(evaluation.calibration != null)
        assertEquals("X1X2", JsonPath.read<Any>(json, "$.calibration[0].market"))
    }

    @Test
    fun `nullable поля отчёта сериализуются как null и декодируются обратно`() {
        val evaluation = HypothesisTestSupport.evaluation(
            comparator = null,
            calibration = null,
            metrics = HypothesisTestSupport.metrics(
                clvShin = null,
                clvProportional = null,
                roiBootstrap = null,
            ),
        )
        val json = HypothesisJson.encodeEvaluation(evaluation)
        assertEquals(null, JsonPath.read<Any>(json, "$.comparator"))
        assertEquals(null, JsonPath.read<Any>(json, "$.calibration"))
        assertEquals(null, JsonPath.read<Any>(json, "$.splits.out_of_sample.metrics.clv_shin"))
        assertEquals(evaluation, HypothesisJson.decodeEvaluation(json))
    }

    @Test
    fun `отчёт с gate_m1_evidence=true отвергается контрактом`() {
        val json = HypothesisJson.encodeEvaluation(HypothesisTestSupport.evaluation())
        val forged = json.replace("\"gate_m1_evidence\": false", "\"gate_m1_evidence\": true")
        assertTrue(forged != json)
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisJson.decodeEvaluation(forged)
        }
    }

    @Test
    fun `неполный протокол и битый JSON отвергаются декодером`() {
        val json = HypothesisJson.encodeProtocol(HypothesisTestSupport.protocol())
        val missingSeed = json.replaceFirst(Regex("\"seed\": [0-9]+,\\s*"), "")
        assertTrue(missingSeed != json)
        assertThrows(IllegalStateException::class.java) {
            HypothesisJson.decodeProtocol(missingSeed)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HypothesisJson.decodeProtocol("{")
        }
        assertThrows(IllegalStateException::class.java) {
            HypothesisJson.decodeEvaluation("{\"schema_version\": \"hypothesis-evaluation-v1\"}")
        }
    }
}

package com.example.doer.risk

import com.jayway.jsonpath.JsonPath
import com.example.doer.shared.AccountId
import com.example.doer.shared.Market
import com.example.doer.shared.MarketKey
import com.example.doer.shared.toMarketKey
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.regex.Pattern

class RiskConstitutionContractTest {
    private val account = AccountId("acc-1")
    private val venues = setOf(VenueId("PAPER"), VenueId("SIM"))
    private val markets = setOf(Market.X1X2.toMarketKey(), Market.OU_2_5.toMarketKey())

    private fun valid() = RiskConstitution(
        accountId = account,
        version = "c-v1",
        maxStakeFractionOfAvailable = BigDecimal("0.05"),
        maxEventExposureFraction = BigDecimal("0.10"),
        maxDrawdownFraction = BigDecimal("0.20"),
        maxConcurrentOrders = 3,
        allowedVenues = venues,
        allowedMarkets = markets,
    )

    @Test
    fun `конституция валидирует количественные границы и непустые множества`() {
        assertEquals("c-v1", valid().version)
        assertThrows(IllegalArgumentException::class.java) { valid().copy(maxStakeFractionOfAvailable = BigDecimal.ZERO) }
        assertThrows(IllegalArgumentException::class.java) { valid().copy(maxStakeFractionOfAvailable = BigDecimal("1.1")) }
        assertThrows(IllegalArgumentException::class.java) { valid().copy(maxEventExposureFraction = BigDecimal("-0.1")) }
        assertThrows(IllegalArgumentException::class.java) { valid().copy(maxDrawdownFraction = BigDecimal("1.5")) }
        assertThrows(IllegalArgumentException::class.java) { valid().copy(maxConcurrentOrders = 0) }
        assertThrows(IllegalArgumentException::class.java) { valid().copy(allowedVenues = emptySet()) }
        assertThrows(IllegalArgumentException::class.java) { valid().copy(allowedMarkets = emptySet()) }
        assertThrows(IllegalArgumentException::class.java) { valid().copy(version = " ") }
    }

    @Test
    fun `JSON-кодек соответствует контракту и делает round-trip`() {
        val encoded = RiskConstitutionJson.encode(valid())
        val decoded = RiskConstitutionJson.decode(encoded)
        assertEquals(valid().accountId, decoded.accountId)
        assertEquals(valid().version, decoded.version)
        assertEquals(0, valid().maxStakeFractionOfAvailable.compareTo(decoded.maxStakeFractionOfAvailable))
        assertEquals(0, valid().maxEventExposureFraction.compareTo(decoded.maxEventExposureFraction))
        assertEquals(0, valid().maxDrawdownFraction.compareTo(decoded.maxDrawdownFraction))
        assertEquals(valid().maxConcurrentOrders, decoded.maxConcurrentOrders)
        assertEquals(venues, decoded.allowedVenues)
        assertEquals(markets, decoded.allowedMarkets)
        assertEquals(encoded, RiskConstitutionJson.encode(decoded))
    }

    @Test
    fun `JSON-кодек отклоняет отсутствующие и лишние поля, неверные типы и значения`() {
        val base = RiskConstitutionJson.encode(valid())
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode(base.replace("\"version\":\"c-v1\",", ""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode(base.replaceFirst("{", "{\"extra\":1,"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode(base.replace("\"PAPER\"", "\"PAPER\",\"PAPER\""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode(base.replace("football:ou:ft:2.5", "football:ou:ft:UNKNOWN"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode(base.replace("\"0.05\"", "0.05"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode("not-json")
        }
    }

    @Test
    fun `wildcard MarketKey в конституции допустим, legacy enum отклоняется`() {
        val wildcard = valid().copy(
            allowedMarkets = setOf(
                MarketKey("basketball:ml:ft"),
                MarketKey("basketball:spread:ft:*"),
            ),
        )
        val encoded = RiskConstitutionJson.encode(wildcard)
        assertTrue(encoded.contains("basketball:spread:ft:*"))
        assertEquals(wildcard.allowedMarkets, RiskConstitutionJson.decode(encoded).allowedMarkets)
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode(RiskConstitutionJson.encode(valid()).replace("football:1x2:ft", "X1X2"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RiskConstitutionJson.decode(RiskConstitutionJson.encode(valid()).replace("football:1x2:ft", "football:1x2"))
        }
    }

    @Test
    fun `JSON-схема конституции фиксирует MarketKey и wildcard allowed_markets`() {
        val schema = listOf(
            Path.of("openspec/changes/add-mvp0b-basketball/design/risk-constitution.schema.json"),
            Path.of("openspec/changes/archive/2026-12-27-add-mvp0b-basketball/design/risk-constitution.schema.json"),
        ).first { Files.exists(it) }.let(Files::readString)
        assertEquals(
            "#/\$defs/AllowedMarketKey",
            JsonPath.read(schema, "$.properties.limits.properties.allowed_markets.items['\$ref']"),
        )
        val pattern = JsonPath.read<String>(schema, "$['\$defs'].AllowedMarketKey.pattern")
        assertTrue(Pattern.matches(pattern, "football:1x2:ft"))
        assertTrue(Pattern.matches(pattern, "basketball:spread:ft:*"))
        assertTrue(Pattern.matches(pattern, "basketball:totals:ft:220.5"))
        assertTrue(!Pattern.matches(pattern, "X1X2"))
        assertTrue(!Pattern.matches(pattern, "basketball:spread"))
    }

    @Test
    fun `CertificateAdmission различает допуск, отсутствие и устаревший сертификат`() {
        val triple = PolicyTriple(account, "p-v1", "c-v1", BigDecimal("300000"))
        val certificate = PolicyCertificate(
            accountId = account,
            policyVersion = "p-v1",
            constitutionVersion = "c-v1",
            bankroll = BigDecimal("300000"),
            issuedAt = Instant.parse("2026-12-25T10:00:00Z"),
            reportId = "r-1",
            admittedStrata = listOf(Stratum(Market.X1X2.toMarketKey(), "E0")),
        )
        assertEquals(CertificateAdmission.Admitted, CertificateAdmission.check(certificate, triple))
        assertEquals(CertificateAdmission.CertificateMissing, CertificateAdmission.check(null, triple))
        assertEquals(
            CertificateAdmission.CertificateStale,
            CertificateAdmission.check(certificate, triple.copy(constitutionVersion = "c-v2")),
        )
        assertEquals(
            CertificateAdmission.CertificateStale,
            CertificateAdmission.check(certificate, triple.copy(policyVersion = "p-v2")),
        )
        assertEquals(
            CertificateAdmission.CertificateStale,
            CertificateAdmission.check(certificate, triple.copy(bankroll = BigDecimal("299999"))),
        )
        assertEquals(
            CertificateAdmission.CertificateStale,
            CertificateAdmission.check(certificate, triple.copy(accountId = AccountId("acc-2"))),
        )
    }
}
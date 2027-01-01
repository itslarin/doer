package com.example.doer.risk

import com.example.doer.risk.internal.application.AccountAdmissionService

import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.VenueId
import com.example.doer.staking.AccountStakingPolicyConfig
import com.example.doer.staking.InMemoryStakingPolicyConfigStore
import com.example.doer.staking.StakingDescriptor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

class AccountAdmissionServiceTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val accountA = AccountId("acc-a")
    private val accountB = AccountId("acc-b")
    private val clock = ReplayClock(now)
    private val constitutions = InMemoryRiskConstitutionStore()
    private val stakingPolicies = InMemoryStakingPolicyConfigStore()
    private val ledger = InMemoryLedgerPort()
    private val service = AccountAdmissionService(constitutions, stakingPolicies, ledger, clock)

    private fun constitution(accountId: AccountId, version: String) = RiskConstitution(
        accountId = accountId,
        version = version,
        maxStakeFractionOfAvailable = BigDecimal("0.05"),
        maxEventExposureFraction = BigDecimal("0.10"),
        maxDrawdownFraction = BigDecimal("0.20"),
        maxConcurrentOrders = 2,
        allowedVenues = setOf(VenueId("PAPER")),
        allowedMarkets = setOf(Market.X1X2.toMarketKey()),
    )

    private fun policy(accountId: AccountId, version: String) = AccountStakingPolicyConfig(
        accountId = accountId,
        descriptor = StakingDescriptor("flat-fraction", version),
        params = mapOf("fraction_of_available" to "0.015"),
    )

    private fun certificate(triple: PolicyTriple) = PolicyCertificate(
        accountId = triple.accountId,
        policyVersion = triple.policyVersion,
        constitutionVersion = triple.constitutionVersion,
        bankroll = triple.bankroll,
        issuedAt = now,
        reportId = "r-1",
        admittedStrata = listOf(Stratum(Market.X1X2.toMarketKey(), "E0")),
    )

    private fun seedAccount(accountId: AccountId, bankroll: String = "1000") {
        ledger.append(LedgerEvent.EnvelopeOpened(now, accountId, Money.of(bankroll)))
        constitutions.append(constitution(accountId, "c-v1"), now, now)
        stakingPolicies.append(policy(accountId, "p-v1"), now, now)
    }

    @Test
    fun `текущая тройка берётся из активных версий и ledger счёта`() {
        seedAccount(accountA)
        val triple = service.currentTriple(accountA)
        assertNotNull(triple)
        assertEquals(PolicyTriple(accountA, "p-v1", "c-v1", BigDecimal("1000")), triple)
        assertEquals(CertificateAdmission.Admitted, service.check(accountA, certificate(triple!!)))
        assertEquals(CertificateAdmission.CertificateMissing, service.check(accountA, null))
    }

    @Test
    fun `чужой сертификат и неизвестный счёт не допускаются`() {
        seedAccount(accountA)
        val certA = certificate(service.currentTriple(accountA)!!)
        assertEquals(CertificateAdmission.CertificateStale, service.check(accountB, certA))
        assertEquals(CertificateAdmission.CertificateMissing, service.check(accountB, null))

        // У счёта B нет конфигурации — даже собственный по форме сертификат не допускается.
        assertEquals(CertificateAdmission.CertificateStale, service.check(accountB, certA.copy(accountId = accountB)))
    }

    @Test
    fun `смена версии конституции, политики или банкролла делает сертификат устаревшим`() {
        seedAccount(accountA)
        val cert = certificate(service.currentTriple(accountA)!!)
        assertEquals(CertificateAdmission.Admitted, service.check(accountA, cert))

        constitutions.append(constitution(accountA, "c-v2"), clock.now(), clock.now())
        assertEquals(
            CertificateAdmission.CertificateStale,
            service.check(accountA, cert),
        )
        val certV2 = certificate(service.currentTriple(accountA)!!)
        assertEquals(CertificateAdmission.Admitted, service.check(accountA, certV2))

        stakingPolicies.append(policy(accountA, "p-v2"), clock.now(), clock.now())
        assertEquals(CertificateAdmission.CertificateStale, service.check(accountA, certV2))
        val certP2 = certificate(service.currentTriple(accountA)!!)
        assertEquals(CertificateAdmission.Admitted, service.check(accountA, certP2))

        ledger.append(LedgerEvent.EnvelopeOpened(now, accountA, Money.ZERO)) // не меняет банкролл
        assertEquals(CertificateAdmission.Admitted, service.check(accountA, certP2))
    }

    @Test
    fun `изменение банкролла ledger аннулирует сертификат`() {
        seedAccount(accountA)
        val cert = certificate(service.currentTriple(accountA)!!)
        ledger.append(
            com.example.doer.shared.VenueLedgerEvent.Fee(
                now, accountA, VenueId("PAPER"), null, Money.of("10"),
            ),
        )
        val triple = service.currentTriple(accountA)
        assertNotNull(triple)
        assertEquals(0, BigDecimal("990").compareTo(triple!!.bankroll))
        assertEquals(CertificateAdmission.CertificateStale, service.check(accountA, cert))
        assertEquals(CertificateAdmission.Admitted, service.check(accountA, certificate(triple)))
    }

    @Test
    fun `без политики или конституции текущая тройка отсутствует`() {
        ledger.append(LedgerEvent.EnvelopeOpened(now, accountA, Money.of("1000")))
        assertNull(service.currentTriple(accountA))
        assertEquals(CertificateAdmission.CertificateMissing, service.check(accountA, null))
    }
}
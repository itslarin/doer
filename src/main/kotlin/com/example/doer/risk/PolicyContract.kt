package com.example.doer.risk

import com.example.doer.shared.AccountId
import com.example.doer.shared.MarketKey
import java.math.BigDecimal
import java.time.Instant

/** Страта допуска политики: рынок × лига. Канонический тип `risk` (ADR-0027). */
data class Stratum(
    val market: MarketKey,
    val league: String,
) {
    init {
        require(league.isNotBlank()) { "league не может быть пустой" }
    }
}

/** Тройка привязки сертификата допуска к счёту (REQ-RISK-003, ADR-0020, ADR-0027). */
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

/**
 * Активная проверка сертификата допуска (REQ-RISK-003, ADR-0027): чужой или
 * устаревший сертификат не допускается; отсутствие сертификата — отдельный исход.
 */
sealed interface CertificateAdmission {
    data object Admitted : CertificateAdmission
    data object CertificateMissing : CertificateAdmission
    data object CertificateStale : CertificateAdmission

    companion object {
        fun check(certificate: PolicyCertificate?, current: PolicyTriple): CertificateAdmission = when {
            certificate == null -> CertificateMissing
            certificate.isValidFor(current) -> Admitted
            else -> CertificateStale
        }
    }
}

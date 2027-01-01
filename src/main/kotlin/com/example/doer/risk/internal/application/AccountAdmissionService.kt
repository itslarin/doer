package com.example.doer.risk.internal.application

import com.example.doer.risk.RiskConstitutionStore
import com.example.doer.risk.PolicyCertificate
import com.example.doer.risk.CertificateAdmission
import com.example.doer.risk.PolicyTriple

import com.example.doer.ledger.LedgerPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.ClockPort
import com.example.doer.staking.StakingPolicyConfigStore

/**
 * Активная проверка `PolicyCertificate` по текущей тройке счёта (REQ-RISK-003,
 * ADR-0020, ADR-0027): версия политики и версия конституции берутся из активных
 * версий cold-конфигурации на `clock.now()`, банкролл — из ledger счёта.
 *
 * В AL-1 paper допуск не требуется (`ADR-0007`): сервис не блокирует ставку при
 * отсутствии сертификата, но чужой/устаревший сертификат не даёт `Admitted`; live
 * (`ADR-0049`) обязан требовать `Admitted`.
 */
class AccountAdmissionService(
    private val constitutions: RiskConstitutionStore,
    private val stakingPolicies: StakingPolicyConfigStore,
    private val ledger: LedgerPort,
    private val clock: ClockPort,
) {
    fun currentTriple(accountId: AccountId): PolicyTriple? {
        val at = clock.now()
        val constitution = constitutions.activeAt(accountId, at) ?: return null
        val policy = stakingPolicies.activeAt(accountId, at) ?: return null
        return PolicyTriple(
            accountId = accountId,
            policyVersion = policy.descriptor.version,
            constitutionVersion = constitution.version,
            bankroll = ledger.bankroll(accountId).units,
        )
    }

    fun check(accountId: AccountId, certificate: PolicyCertificate?): CertificateAdmission {
        val triple = currentTriple(accountId)
        if (triple == null) {
            return if (certificate == null) {
                CertificateAdmission.CertificateMissing
            } else {
                CertificateAdmission.CertificateStale
            }
        }
        return CertificateAdmission.check(certificate, triple)
    }
}

package com.example.doer.validate.basketball.internal.application

import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.RiskConstitutionStore
import com.example.doer.shared.AccountId
import java.time.Instant

/** Простая in-memory реализация `RiskConstitutionStore` для paper-прогона баскетбольного среза. */
class BasketballRiskConstitutionStore(
    private val constitution: RiskConstitution,
) : RiskConstitutionStore {
    override fun append(constitution: RiskConstitution, createdAt: Instant, effectiveAt: Instant) {
        require(constitution == this.constitution) {
            "BasketballRiskConstitutionStore хранит одну явную конституцию; append другой не поддерживается"
        }
    }

    override fun activeAt(accountId: AccountId, at: Instant): RiskConstitution? =
        constitution.takeIf { it.accountId == accountId }

    override fun history(accountId: AccountId): List<RiskConstitution> =
        if (accountId == constitution.accountId) listOf(constitution) else emptyList()

    override fun cancelPending(accountId: AccountId, at: Instant): Int = 0
}

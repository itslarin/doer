package com.example.doer.staking

import com.example.doer.shared.AccountId
import java.time.Instant

/**
 * Append-only хранилище версий `AccountStakingPolicyConfig` в разрезе счёта
 * (REQ-STAKING-002, REQ-CONTROL-001, ADR-0027). Активная версия на момент `at` —
 * последняя не отменённая с `effective_at <= at`; прежние версии сохраняются.
 */
interface StakingPolicyConfigStore {
    fun append(config: AccountStakingPolicyConfig, createdAt: Instant, effectiveAt: Instant)

    fun activeAt(accountId: AccountId, at: Instant): AccountStakingPolicyConfig?

    /** Вся история версий счёта (для аудита и track record). */
    fun history(accountId: AccountId): List<AccountStakingPolicyConfig>

    /** Отменить ожидающие версии (ужесточение/стоп), вернуть число отменённых. */
    fun cancelPending(accountId: AccountId, at: Instant): Int
}

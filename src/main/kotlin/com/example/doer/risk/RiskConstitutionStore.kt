package com.example.doer.risk

import com.example.doer.shared.AccountId
import java.time.Instant

/**
 * Append-only хранилище версий `RiskConstitution` в разрезе счёта (REQ-RISK-001,
 * REQ-CONTROL-001, ADR-0027). Версия уникальна в пределах `(account_id, version)`.
 * Активная версия на момент `at` — последняя не отменённая с `effective_at <= at`.
 */
interface RiskConstitutionStore {
    fun append(constitution: RiskConstitution, createdAt: Instant, effectiveAt: Instant)

    fun activeAt(accountId: AccountId, at: Instant): RiskConstitution?

    /** Вся история версий счёта (для аудита и track record). */
    fun history(accountId: AccountId): List<RiskConstitution>

    /** Отменить ожидающие версии (ужесточение/стоп), вернуть число отменённых. */
    fun cancelPending(accountId: AccountId, at: Instant): Int
}

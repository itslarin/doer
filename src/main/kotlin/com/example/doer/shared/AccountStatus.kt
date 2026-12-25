package com.example.doer.shared

import java.time.Instant

/** Статус счёта: активен или остановлен (REQ-CONTROL-002, ADR-0027). */
enum class AccountStatus {
    ACTIVE,
    STOPPED,
}

/**
 * Чтение статуса счёта на момент времени. Контракт в `shared`, чтобы `exec`
 * (проверка `ACCOUNT_STOPPED` в резервировании) и `control` (стоп/старт) не
 * зависели друг от друга циклически.
 */
fun interface AccountStatusReader {
    fun statusAt(accountId: AccountId, at: Instant): AccountStatus
}

/** Заглушка по умолчанию для сценариев, где стоп не ведётся (replay-скелет). */
object AlwaysActiveAccountStatus : AccountStatusReader {
    override fun statusAt(accountId: AccountId, at: Instant): AccountStatus = AccountStatus.ACTIVE
}

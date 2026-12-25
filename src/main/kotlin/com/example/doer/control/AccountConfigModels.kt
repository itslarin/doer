package com.example.doer.control

import com.example.doer.shared.AccountId
import java.time.Instant

/** Виды per-account конфигурации (REQ-CONTROL-001, ADR-0027). */
enum class ConfigKind {
    STRATEGY,
    STAKING_POLICY,
    RISK_CONSTITUTION,
    DETECTOR,
}

/**
 * Append-only версия конфигурации счёта (REQ-CONTROL-001, ADR-0027).
 * Активная версия на момент `at` — последняя не отменённая с
 * `effective_at <= at`; отложенное ослабление/старт имеет будущий `effectiveAt`
 * и может быть отменено мгновенным ужесточением (`cancelledAt`).
 */
data class AccountConfigVersion(
    val accountId: AccountId,
    val kind: ConfigKind,
    val version: String,
    val payload: String,
    val createdAt: Instant,
    val effectiveAt: Instant,
    val cancelledAt: Instant? = null,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(version.isNotBlank()) { "version не может быть пустой" }
        require(payload.isNotBlank()) { "payload не может быть пустым" }
    }

    val isPending: Boolean get() = cancelledAt == null && effectiveAt.isAfter(createdAt)
}

/** Хранилище версий конфигурации счёта (append-only; отмена — только пометка cancelled_at). */
interface AccountConfigStore {
    fun append(version: AccountConfigVersion)

    fun activeAt(accountId: AccountId, kind: ConfigKind, at: Instant): AccountConfigVersion?

    fun history(accountId: AccountId, kind: ConfigKind): List<AccountConfigVersion>

    fun pending(accountId: AccountId, at: Instant): List<AccountConfigVersion>

    /** Пометить отменёнными все ожидающие версии счёта (ужесточение/стоп), вернуть число. */
    fun cancelPending(accountId: AccountId, at: Instant): Int
}

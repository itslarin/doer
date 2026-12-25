package com.example.doer.control

import com.example.doer.shared.AccountId
import com.example.doer.shared.AccountStatus
import com.example.doer.shared.Money
import com.example.doer.shared.OpeningId
import com.example.doer.shared.UserId
import java.time.Instant

/** Роли членства в счёте (ADR-0022). `ACCOUNT_OPEN` — вне доменной модели. */
enum class Role { OWNER, WORK, VIEW }

/** Субъект доступа; аутентификация вне доменной модели (ADR-0022). */
data class User(val userId: UserId)

/** Связь User × Account × Role; ровно один OWNER на счёт (ADR-0022). */
data class AccountMembership(
    val accountId: AccountId,
    val userId: UserId,
    val role: Role,
)

/** Операции над счётом для проверки ролей на границе CAP-CONTROL (ADR-0022). */
enum class AccountOperation {
    READ,
    CONFIGURE,
    STOP_START,
    MANAGE_MEMBERSHIP,
}

/**
 * Запись append-only журнала открытий: не денежная проекция и не касание (ADR-0023,
 * ADR-0026). Количественных барьеров и снимка их параметров нет; ссылка на
 * остановленный/исчерпанный счёт сохраняется для аудита (`R-12` — принятый риск).
 */
data class AccountOpening(
    val openingId: OpeningId,
    val accountId: AccountId,
    val actorId: UserId,
    val ownerId: UserId,
    val openedAt: Instant,
    val genesisAmount: Money,
    val relatedStoppedAccountId: AccountId? = null,
)

enum class AccountStopReason { EXHAUSTED, STOPPED }

/**
 * Факт исчерпания/останова счёта для ссылки в журнале открытий (`R-12`, ADR-0026).
 * Сам стоп (отмена unmatched-ордеров, освобождение резерва) — REQ-CONTROL-002, вне среза.
 */
data class AccountStop(
    val accountId: AccountId,
    val ownerId: UserId,
    val initiatorId: UserId?,
    val stoppedAt: Instant,
    val reason: AccountStopReason,
)

/**
 * Текущее состояние счёта (REQ-CONTROL-002, ADR-0027). `changedAt` — момент
 * последнего стопа/изменения; `pendingStartAt` — отложенный старт (если задан).
 */
data class AccountStatusRecord(
    val accountId: AccountId,
    val status: AccountStatus,
    val changedAt: Instant,
    val reason: AccountStopReason? = null,
    val pendingStartAt: Instant? = null,
)

enum class ControlReject {
    ACCESS_DENIED,
    SECOND_OWNER,
    OWNER_CANNOT_BE_REVOKED,
    USER_NOT_FOUND,
    MEMBERSHIP_NOT_FOUND,
    ALREADY_MEMBER,
    OPEN_RIGHT_MISSING,
    MIXED_CONFIG_CHANGE,
    CONTROL_DELAY_NOT_CONFIGURED,
}

sealed interface ControlResult<out T> {
    data class Ok<T>(val value: T) : ControlResult<T>
    data class Rejected(val code: ControlReject, val detail: String? = null) : ControlResult<Nothing>
}

data class OpenedAccount(
    val accountId: AccountId,
    val opening: AccountOpening,
)

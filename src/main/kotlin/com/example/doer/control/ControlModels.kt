package com.example.doer.control

import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.OpeningId
import com.example.doer.shared.UserId
import java.time.Duration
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
 * Профиль жёсткости барьеров открытия (ADR-0023): в paper незаданные параметры
 * пропускаются, в live незаданный параметр — отказ (fail closed). Это не режим
 * исполнения и не live-адаптер (ADR-0013): LIVE используется только политикой
 * барьеров и тестами fail-closed.
 */
enum class BarrierProfile { PAPER, LIVE }

/**
 * Параметры холодной конфигурации барьеров открытия (`Q-0038` — значения не заданы).
 * `maxOpenings` и `openingWindow` задаются парой; `null` — параметр не задан.
 */
data class OpeningBarrierParams(
    val maxOpenings: Int? = null,
    val openingWindow: Duration? = null,
    val minInterval: Duration? = null,
    val postStopDelay: Duration? = null,
    val minGenesisAmount: Money? = null,
) {
    init {
        require(maxOpenings == null || maxOpenings > 0) { "max_openings должен быть > 0" }
        require(openingWindow == null || openingWindow > Duration.ZERO) {
            "opening_window должен быть > 0"
        }
        require((maxOpenings == null) == (openingWindow == null)) {
            "max_openings и opening_window задаются парой"
        }
        require(minInterval == null || !minInterval.isNegative) {
            "min_interval не может быть отрицательным"
        }
        require(postStopDelay == null || !postStopDelay.isNegative) {
            "post_stop_delay не может быть отрицательным"
        }
        require(minGenesisAmount == null || minGenesisAmount.units.signum() >= 0) {
            "min_genesis_amount не может быть отрицательным"
        }
    }

    /** Незаданные параметры (для fail closed в live). */
    fun missing(): List<String> = buildList {
        if (maxOpenings == null) add("max_openings")
        if (openingWindow == null) add("opening_window")
        if (minInterval == null) add("min_interval")
        if (postStopDelay == null) add("post_stop_delay")
        if (minGenesisAmount == null) add("min_genesis_amount")
    }
}

/**
 * Версия холодной конфигурации барьеров. Версия 0 — параметры не заданы
 * (в paper допустимо, в live означает отказ открытия).
 */
data class BarrierConfig(
    val version: Long,
    val params: OpeningBarrierParams = OpeningBarrierParams(),
    val createdAt: Instant? = null,
) {
    companion object {
        val UNCONFIGURED = BarrierConfig(version = 0, params = OpeningBarrierParams(), createdAt = null)
    }
}

/** Запись append-only журнала открытий: не денежная проекция и не касание (ADR-0023). */
data class AccountOpening(
    val openingId: OpeningId,
    val accountId: AccountId,
    val actorId: UserId,
    val ownerId: UserId,
    val openedAt: Instant,
    val genesisAmount: Money,
    val barrierConfigVersion: Long,
    val barrierParams: OpeningBarrierParams,
    val relatedStoppedAccountId: AccountId? = null,
)

enum class AccountStopReason { EXHAUSTED, STOPPED }

/**
 * Факт исчерпания/останова счёта для барьера `post_stop_delay`. Сам стоп
 * (отмена unmatched-ордеров, освобождение резерва) — REQ-CONTROL-002, вне среза.
 */
data class AccountStop(
    val accountId: AccountId,
    val ownerId: UserId,
    val initiatorId: UserId?,
    val stoppedAt: Instant,
    val reason: AccountStopReason,
)

enum class ControlReject {
    ACCESS_DENIED,
    SECOND_OWNER,
    OWNER_CANNOT_BE_REVOKED,
    USER_NOT_FOUND,
    MEMBERSHIP_NOT_FOUND,
    ALREADY_MEMBER,
    OPEN_RIGHT_MISSING,
    BARRIER_CONFIG_INCOMPLETE,
    OPEN_LIMIT_EXCEEDED,
    OPEN_INTERVAL_TOO_SHORT,
    POST_STOP_DELAY_ACTIVE,
    GENESIS_BELOW_MINIMUM,
}

sealed interface ControlResult<out T> {
    data class Ok<T>(val value: T) : ControlResult<T>
    data class Rejected(val code: ControlReject, val detail: String? = null) : ControlResult<Nothing>
}

data class OpenedAccount(
    val accountId: AccountId,
    val opening: AccountOpening,
)

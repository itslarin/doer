package com.example.doer.control

import com.example.doer.shared.AccountId
import com.example.doer.shared.UserId
import java.time.Instant

/**
 * Глобальное право `ACCOUNT_OPEN` (ADR-0022): назначается вне доменной модели
 * холодной provisioning-конфигурацией развёртывания; операций выдачи через API нет.
 */
fun interface AccountOpenAuthority {
    fun canOpen(userId: UserId): Boolean
}

/** Граница транзакции для составных cold-операций CAP-CONTROL. */
interface TransactionRunner {
    fun <T> inTransaction(block: () -> T): T
}

/**
 * Хранилище CAP-CONTROL: пользователи, членство/роли, версии барьеров,
 * append-only журнал открытий и факты остановов для барьера задержки.
 * В ledger-события роли и журнал не записываются (ADR-0022, ADR-0023).
 */
interface ControlStore {
    fun createUser(userId: UserId): User
    fun findUser(userId: UserId): User?

    /** Лок пользователя для сериализации проверки барьеров открытия (окно/интервал). */
    fun lockUser(userId: UserId)

    fun memberships(accountId: AccountId): List<AccountMembership>
    fun membership(accountId: AccountId, userId: UserId): AccountMembership?
    fun insertMembership(membership: AccountMembership)
    fun deleteMembership(accountId: AccountId, userId: UserId)

    fun barrierConfigs(): List<BarrierConfig>
    fun currentBarrierConfig(): BarrierConfig
    fun appendBarrierConfig(params: OpeningBarrierParams, createdAt: Instant): BarrierConfig

    fun openings(): List<AccountOpening>
    fun opening(accountId: AccountId): AccountOpening?
    fun openingsByActor(actorId: UserId): List<AccountOpening>
    fun appendOpening(opening: AccountOpening)

    fun recordAccountStop(stop: AccountStop)
    fun accountStopsFor(userIds: Set<UserId>): List<AccountStop>

    fun insertAccount(accountId: AccountId)
    fun insertAnchor(accountId: AccountId)
}

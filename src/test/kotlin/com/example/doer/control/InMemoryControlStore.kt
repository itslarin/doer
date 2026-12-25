package com.example.doer.control

import com.example.doer.shared.AccountId
import com.example.doer.shared.AccountStatus
import com.example.doer.shared.UserId
import java.time.Instant

/** In-memory хранилище CAP-CONTROL для unit-тестов (та же семантика, что JDBC). */
class InMemoryControlStore : ControlStore {
    private val users = LinkedHashMap<UserId, User>()
    private val memberships = linkedMapOf<Pair<AccountId, UserId>, AccountMembership>()
    private val openingLog = mutableListOf<AccountOpening>()
    private val stops = mutableListOf<AccountStop>()
    private val statuses = mutableMapOf<AccountId, AccountStatusRecord>()

    val accountIds = linkedSetOf<AccountId>()
    val anchorIds = linkedSetOf<AccountId>()

    override fun createUser(userId: UserId): User {
        check(userId !in users) { "пользователь уже существует: ${userId.value}" }
        return User(userId).also { users[userId] = it }
    }

    override fun findUser(userId: UserId): User? = users[userId]

    override fun memberships(accountId: AccountId): List<AccountMembership> =
        memberships.values.filter { it.accountId == accountId }

    override fun membership(accountId: AccountId, userId: UserId): AccountMembership? =
        memberships[accountId to userId]

    override fun insertMembership(membership: AccountMembership) {
        val key = membership.accountId to membership.userId
        check(key !in memberships) { "членство уже существует" }
        if (membership.role == Role.OWNER) {
            check(memberships.values.none { it.accountId == membership.accountId && it.role == Role.OWNER }) {
                "у счёта уже есть OWNER"
            }
        }
        memberships[key] = membership
    }

    override fun deleteMembership(accountId: AccountId, userId: UserId) {
        memberships.remove(accountId to userId)
    }

    override fun openings(): List<AccountOpening> = openingLog.toList()

    override fun opening(accountId: AccountId): AccountOpening? =
        openingLog.firstOrNull { it.accountId == accountId }

    override fun appendOpening(opening: AccountOpening) {
        check(openingLog.none { it.accountId == opening.accountId }) { "счёт уже открыт" }
        openingLog += opening
    }

    override fun recordAccountStop(stop: AccountStop) {
        check(stops.none { it.accountId == stop.accountId && it.stoppedAt == stop.stoppedAt }) {
            "останов счёта в этот момент уже записан"
        }
        stops += stop
    }

    override fun accountStopsFor(userIds: Set<UserId>): List<AccountStop> =
        stops.filter { it.ownerId in userIds || it.initiatorId in userIds }

    override fun statusRecord(accountId: AccountId): AccountStatusRecord? = statuses[accountId]

    override fun saveStatus(record: AccountStatusRecord) {
        statuses[record.accountId] = record
    }

    override fun statusAt(accountId: AccountId, at: Instant): AccountStatus {
        val record = statuses[accountId] ?: return AccountStatus.ACTIVE
        if (record.pendingStartAt != null && !record.pendingStartAt.isAfter(at)) {
            return AccountStatus.ACTIVE
        }
        if (at.isBefore(record.changedAt)) return AccountStatus.ACTIVE
        return record.status
    }

    override fun insertAccount(accountId: AccountId) {
        check(accountIds.add(accountId)) { "счёт уже существует" }
    }

    override fun insertAnchor(accountId: AccountId) {
        check(anchorIds.add(accountId)) { "якорь уже существует" }
    }
}

/** Прямой вызов без транзакции для unit-тестов с in-memory хранилищем. */
object DirectTransactions : TransactionRunner {
    override fun <T> inTransaction(block: () -> T): T = block()
}

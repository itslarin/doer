package com.example.doer.control

import com.example.doer.control.internal.application.ControlService
import com.example.doer.ledger.InMemoryLedgerPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.ReplayClock
import com.example.doer.shared.UserId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

class ControlServiceTest {
    private val opener = UserId("0190f5e0-0000-7000-8000-000000000001")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000002")
    private val work = UserId("0190f5e0-0000-7000-8000-000000000003")
    private val viewer = UserId("0190f5e0-0000-7000-8000-000000000004")
    private val stranger = UserId("0190f5e0-0000-7000-8000-000000000005")

    private val store = InMemoryControlStore()
    private val configStore = InMemoryAccountConfigStore()
    private val ledger = InMemoryLedgerPort()
    private val clock = ReplayClock(Instant.parse("2026-12-25T10:00:00Z"))
    private val openRight = mutableSetOf(opener)

    private fun service(): ControlService = ControlService(
        store = store,
        ledger = ledger,
        clock = clock,
        openAuthority = AccountOpenAuthority { it in openRight },
        transactions = DirectTransactions,
        configStore = configStore,
    )

    private fun seedUsers() {
        listOf(opener, owner, work, viewer, stranger).forEach { store.createUser(it) }
    }

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, BigDecimal(expected).compareTo(actual.units), "ожидалось $expected, получено ${actual.units}")
    }

    private fun open(amount: String = "1000"): OpenedAccount =
        (service().openAccount(opener, owner, Money.of(amount)) as ControlResult.Ok).value

    @Test
    fun `право открытия не равно праву работы`() {
        seedUsers()
        val opened = open()
        val account = opened.accountId
        val svc = service()

        assertEquals(listOf(AccountMembership(account, owner, Role.OWNER)), store.memberships(account))
        assertTrue(store.membership(account, opener) == null, "инициатор не получает членство автоматически")
        assertEquals(
            ControlReject.ACCESS_DENIED,
            (svc.authorize(opener, account, AccountOperation.CONFIGURE) as ControlResult.Rejected).code,
        )
        assertEquals(
            ControlReject.ACCESS_DENIED,
            (svc.authorize(stranger, account, AccountOperation.READ) as ControlResult.Rejected).code,
        )
        assertTrue(svc.authorize(owner, account, AccountOperation.CONFIGURE) is ControlResult.Ok)

        val withoutRight = svc.openAccount(viewer, owner, Money.of("1000"))
        assertEquals(ControlReject.OPEN_RIGHT_MISSING, (withoutRight as ControlResult.Rejected).code)
        assertEquals(1, store.accountIds.size)
        assertEquals(1, store.openings().size)
    }

    @Test
    fun `второй OWNER отклоняется`() {
        seedUsers()
        val account = open().accountId
        val svc = service()

        assertTrue(svc.grantMembership(owner, account, work, Role.WORK) is ControlResult.Ok)
        assertTrue(svc.grantMembership(owner, account, viewer, Role.VIEW) is ControlResult.Ok)
        val second = svc.grantMembership(owner, account, work, Role.OWNER)
        assertEquals(ControlReject.SECOND_OWNER, (second as ControlResult.Rejected).code)
        assertEquals(Role.OWNER, store.membership(account, owner)?.role)
        assertEquals(Role.WORK, store.membership(account, work)?.role)
        assertEquals(3, store.memberships(account).size)

        val revokeOwner = svc.revokeMembership(owner, account, owner)
        assertEquals(ControlReject.OWNER_CANNOT_BE_REVOKED, (revokeOwner as ControlResult.Rejected).code)
        assertEquals(Role.OWNER, store.membership(account, owner)?.role)
    }

    @Test
    fun `проверка ролей до операции и отказ без побочных эффектов`() {
        seedUsers()
        val account = open().accountId
        val svc = service()
        assertTrue(svc.grantMembership(owner, account, work, Role.WORK) is ControlResult.Ok)
        assertTrue(svc.grantMembership(owner, account, viewer, Role.VIEW) is ControlResult.Ok)
        val before = store.memberships(account).toSet()
        val eventsBefore = ledger.events(account).toList()

        val denied = svc.grantMembership(viewer, account, stranger, Role.WORK)
        assertEquals(ControlReject.ACCESS_DENIED, (denied as ControlResult.Rejected).code)
        val deniedWork = svc.grantMembership(work, account, stranger, Role.WORK)
        assertEquals(ControlReject.ACCESS_DENIED, (deniedWork as ControlResult.Rejected).code)
        val deniedRevoke = svc.revokeMembership(work, account, viewer)
        assertEquals(ControlReject.ACCESS_DENIED, (deniedRevoke as ControlResult.Rejected).code)
        assertEquals(
            ControlReject.ACCESS_DENIED,
            (svc.authorize(viewer, account, AccountOperation.CONFIGURE) as ControlResult.Rejected).code,
        )

        assertEquals(before, store.memberships(account).toSet())
        assertEquals(eventsBefore, ledger.events(account).toList())
        assertTrue(store.membership(account, stranger) == null)
    }

    @Test
    fun `открытие создаёт счёт genesis владельца и журнал`() {
        seedUsers()
        val opened = open("300000")
        val opening = opened.opening

        assertEquals(listOf(opened.accountId), store.accountIds.toList())
        assertEquals(listOf(opened.accountId), store.anchorIds.toList())
        assertEquals(listOf(AccountMembership(opened.accountId, owner, Role.OWNER)), store.memberships(opened.accountId))
        assertEquals(
            listOf(LedgerEvent.EnvelopeOpened(clock.now(), opened.accountId, Money.of("300000"))),
            ledger.events(opened.accountId).toList(),
        )
        assertMoney("300000", ledger.bankroll(opened.accountId))
        assertNull(opening.relatedStoppedAccountId)
        assertEquals(listOf(opening), store.openings())
        assertEquals(opener, opening.actorId)
        assertEquals(owner, opening.ownerId)
    }

    @Test
    fun `отказ без права открытия не создаёт счёт genesis членство и запись журнала`() {
        seedUsers()
        val svc = service()
        val rejected = svc.openAccount(viewer, owner, Money.of("500"))

        assertEquals(ControlReject.OPEN_RIGHT_MISSING, (rejected as ControlResult.Rejected).code)
        assertTrue(store.accountIds.isEmpty())
        assertTrue(store.anchorIds.isEmpty())
        assertTrue(store.openings().isEmpty())
        assertTrue(store.memberships(AccountId("0190f5e0-0000-7000-8000-000000000099")).isEmpty())
        assertTrue(ledger.events(AccountId("0190f5e0-0000-7000-8000-000000000099")).none())
    }

    @Test
    fun `количественных ограничений нет - повторное открытие и после останова допустимы`() {
        seedUsers()
        val svc = service()
        val first = svc.openAccount(opener, owner, Money.of("100")) as ControlResult.Ok
        val second = svc.openAccount(opener, owner, Money.of("50")) as ControlResult.Ok
        assertEquals(2, store.accountIds.size)
        assertEquals(2, store.openings().size)

        store.recordAccountStop(
            AccountStop(
                accountId = second.value.accountId,
                ownerId = owner,
                initiatorId = opener,
                stoppedAt = clock.now(),
                reason = AccountStopReason.EXHAUSTED,
            ),
        )
        clock.advanceTo(clock.now().plus(Duration.ofSeconds(1)))
        val third = svc.openAccount(opener, owner, Money.of("10")) as ControlResult.Ok
        assertEquals(second.value.accountId, third.value.opening.relatedStoppedAccountId)
        assertEquals(3, store.accountIds.size)
        assertEquals(first.value.accountId, store.openings().first().accountId)
        assertMoney("100", ledger.bankroll(first.value.accountId))
    }
}

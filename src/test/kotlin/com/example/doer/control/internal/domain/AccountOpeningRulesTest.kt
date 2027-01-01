package com.example.doer.control.internal.domain

import com.example.doer.control.AccountStop
import com.example.doer.control.AccountStopReason
import com.example.doer.control.ControlReject
import com.example.doer.shared.AccountId
import com.example.doer.shared.UserId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

/** Доменная проверка правил открытия (REQ-CONTROL-005, ADR-0026). */
class AccountOpeningRulesTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val account = AccountId("0190f5e0-0000-7000-8000-000000000021")
    private val actor = UserId("0190f5e0-0000-7000-8000-000000000022")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000023")

    @Test
    fun `нет права открытия - отказ`() {
        val decision = AccountOpeningRules.check(hasOpenRight = false) as OpeningDecision.Rejected
        assertEquals(ControlReject.OPEN_RIGHT_MISSING, decision.code)
    }

    @Test
    fun `при праве открытия количественных ограничений нет`() {
        val allowed = AccountOpeningRules.check(hasOpenRight = true) as OpeningDecision.Allowed
        assertEquals(null, allowed.relatedStoppedAccountId)
    }

    @Test
    fun `ссылка на последний остановленный счёт сохраняется для журнала`() {
        val older = AccountStop(
            accountId = AccountId("0190f5e0-0000-7000-8000-000000000031"),
            ownerId = owner,
            initiatorId = actor,
            stoppedAt = now.minusSeconds(7200),
            reason = AccountStopReason.STOPPED,
        )
        val latest = AccountStop(
            accountId = account,
            ownerId = owner,
            initiatorId = actor,
            stoppedAt = now.minusSeconds(3600),
            reason = AccountStopReason.EXHAUSTED,
        )
        val allowed = AccountOpeningRules.check(
            hasOpenRight = true,
            linkedStops = listOf(older, latest),
        ) as OpeningDecision.Allowed
        assertEquals(account, allowed.relatedStoppedAccountId)
        assertTrue(allowed is OpeningDecision.Allowed)
    }
}

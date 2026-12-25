package com.example.doer.control.domain

import com.example.doer.control.AccountOpening
import com.example.doer.control.BarrierConfig
import com.example.doer.control.BarrierProfile
import com.example.doer.control.ControlReject
import com.example.doer.control.OpeningBarrierParams
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.OpeningId
import com.example.doer.shared.UserId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** Р”РѕРјРµРЅРЅС‹Рµ РїСЂРѕРІРµСЂРєРё Р±Р°СЂСЊРµСЂРѕРІ РѕС‚РєСЂС‹С‚РёСЏ (REQ-CONTROL-005, REQ-CONTROL-003/004). */
class OpeningBarriersTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val account = AccountId("0190f5e0-0000-7000-8000-000000000021")
    private val actor = UserId("0190f5e0-0000-7000-8000-000000000022")
    private val owner = UserId("0190f5e0-0000-7000-8000-000000000023")

    private fun opening(at: Instant) = AccountOpening(
        openingId = OpeningId("0190f5e0-0000-7000-8000-000000000024"),
        accountId = account,
        actorId = actor,
        ownerId = owner,
        openedAt = at,
        genesisAmount = Money.of("1000"),
        barrierConfigVersion = 1,
        barrierParams = OpeningBarrierParams(),
    )

    private fun check(
        params: OpeningBarrierParams = OpeningBarrierParams(),
        profile: BarrierProfile = BarrierProfile.PAPER,
        amount: String = "1000",
        openings: List<AccountOpening> = emptyList(),
        stops: List<com.example.doer.control.AccountStop> = emptyList(),
        hasRight: Boolean = true,
    ) = OpeningBarriers.check(
        hasOpenRight = hasRight,
        genesisAmount = Money.of(amount),
        config = BarrierConfig(version = 1, params = params),
        profile = profile,
        now = now,
        actorOpenings = openings,
        linkedStops = stops,
    )

    @Test
    fun `РЅРµС‚ РїСЂР°РІР° РѕС‚РєСЂС‹С‚РёСЏ - РѕС‚РєР°Р·`() {
        val decision = check(hasRight = false) as OpeningDecision.Rejected
        assertEquals(ControlReject.OPEN_RIGHT_MISSING, decision.code)
    }

    @Test
    fun `paper Р±РµР· РїР°СЂР°РјРµС‚СЂРѕРІ РїСЂРѕРїСѓСЃРєР°РµС‚ РїСЂРѕРІРµСЂРєРё Р±Р°СЂСЊРµСЂРѕРІ`() {
        assertTrue(check() is OpeningDecision.Allowed)
    }

    @Test
    fun `live Р±РµР· Р»СЋР±РѕРіРѕ РїР°СЂР°РјРµС‚СЂР° - fail closed`() {
        val full = OpeningBarrierParams(
            maxOpenings = 2,
            openingWindow = Duration.ofHours(24),
            minInterval = Duration.ofMinutes(1),
            postStopDelay = Duration.ofHours(1),
            minGenesisAmount = Money.of("100"),
        )
        assertTrue(check(full, BarrierProfile.LIVE) is OpeningDecision.Allowed)

        val withoutInterval = full.copy(minInterval = null)
        val rejected = check(withoutInterval, BarrierProfile.LIVE) as OpeningDecision.Rejected
        assertEquals(ControlReject.BARRIER_CONFIG_INCOMPLETE, rejected.code)
        assertTrue(rejected.detail!!.contains("min_interval"))

        val withoutMaxPair = full.copy(maxOpenings = null, openingWindow = null)
        val pair = check(withoutMaxPair, BarrierProfile.LIVE) as OpeningDecision.Rejected
        assertEquals(ControlReject.BARRIER_CONFIG_INCOMPLETE, pair.code)
    }

    @Test
    fun `Р»РёРјРёС‚ Р·Р° СЃРєРѕР»СЊР·СЏС‰РµРµ РѕРєРЅРѕ, РёРЅС‚РµСЂРІР°Р» Рё РјРёРЅРёРјР°Р»СЊРЅС‹Р№ РєР°РїРёС‚Р°Р»`() {
        val params = OpeningBarrierParams(
            maxOpenings = 2,
            openingWindow = Duration.ofHours(1),
            minInterval = Duration.ofMinutes(10),
            minGenesisAmount = Money.of("1000"),
        )
        assertEquals(
            ControlReject.OPEN_LIMIT_EXCEEDED,
            (check(params, openings = listOf(opening(now.minus(Duration.ofMinutes(30))), opening(now.minus(Duration.ofMinutes(20))))) as OpeningDecision.Rejected).code,
        )
        assertEquals(
            ControlReject.OPEN_INTERVAL_TOO_SHORT,
            (check(params, openings = listOf(opening(now.minus(Duration.ofMinutes(5))))) as OpeningDecision.Rejected).code,
        )
        assertEquals(
            ControlReject.GENESIS_BELOW_MINIMUM,
            (check(params, amount = "999") as OpeningDecision.Rejected).code,
        )
        assertTrue(check(params, amount = "1000") is OpeningDecision.Allowed)
    }

    @Test
    fun `РїСЂРѕСЃСЂРѕС‡РµРЅРЅРѕРµ РѕРєРЅРѕ РЅРµ СЃС‡РёС‚Р°РµС‚СЃСЏ, СЃСЃС‹Р»РєР° РЅР° РѕСЃС‚Р°РЅРѕРІР»РµРЅРЅС‹Р№ СЃС‡С‘С‚ СЃРѕС…СЂР°РЅСЏРµС‚СЃСЏ`() {
        val params = OpeningBarrierParams(
            maxOpenings = 1,
            openingWindow = Duration.ofHours(1),
            postStopDelay = Duration.ofHours(2),
        )
        val oldOpening = opening(now.minus(Duration.ofHours(2)))
        assertTrue(check(params, openings = listOf(oldOpening)) is OpeningDecision.Allowed)

        val stop = com.example.doer.control.AccountStop(
            accountId = account,
            ownerId = owner,
            initiatorId = actor,
            stoppedAt = now.minus(Duration.ofHours(3)),
            reason = com.example.doer.control.AccountStopReason.STOPPED,
        )
        val blocked = check(params.copy(postStopDelay = Duration.ofHours(4)), stops = listOf(stop)) as OpeningDecision.Rejected
        assertEquals(ControlReject.POST_STOP_DELAY_ACTIVE, blocked.code)

        val allowed = check(params, stops = listOf(stop)) as OpeningDecision.Allowed
        assertEquals(account, allowed.relatedStoppedAccountId)
    }
}


package com.example.doer.control

import com.example.doer.DoerApplication
import com.example.doer.control.adapter.out.jdbc.JdbcControlStore
import com.example.doer.control.application.ControlService
import com.example.doer.ledger.LedgerPort
import com.example.doer.report.application.BuildAccountReport
import com.example.doer.shared.AccountId
import com.example.doer.shared.ClockPort
import com.example.doer.shared.Ids
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.UserId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

private class MutableClock(var current: Instant) : ClockPort {
    override fun now(): Instant = current
}

/**
 * Интеграционный тест CAP-CONTROL/CAP-REPORT на чистом Postgres (Testcontainers):
 * миграция control применяется после accounts; открытие счёта атомарно создаёт
 * account + anchor + genesis + OWNER + журнал; отказ барьера не оставляет строк;
 * ограничение «ровно один OWNER» действует на уровне схемы.
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class ControlServiceIT {
    companion object {
        @Container
        @JvmStatic
        val postgres: PostgreSQLContainer<*> = PostgreSQLContainer("postgres:14.5")
            .withDatabaseName("doer")
            .withUsername("doer")
            .withPassword("doer")

        @DynamicPropertySource
        @JvmStatic
        fun datasource(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { postgres.jdbcUrl }
            registry.add("spring.datasource.username") { postgres.username }
            registry.add("spring.datasource.password") { postgres.password }
        }
    }

    @Autowired
    lateinit var store: ControlStore

    @Autowired
    lateinit var ledger: LedgerPort

    @Autowired
    lateinit var transactions: TransactionRunner

    @Autowired
    lateinit var report: BuildAccountReport

    @Autowired
    lateinit var dataSource: DataSource

    private val clock = MutableClock(Instant.parse("2026-12-25T10:00:00Z"))

    private fun service(profile: BarrierProfile = BarrierProfile.PAPER): ControlService = ControlService(
        store = store,
        ledger = ledger,
        clock = clock,
        openAuthority = AccountOpenAuthority { true },
        transactions = transactions,
        barrierProfile = profile,
    )

    private fun jdbc() = JdbcClient.create(dataSource)

    private fun newUser(svc: ControlService): UserId {
        val id = UserId(Ids.newId().toString())
        svc.createUser(id)
        return id
    }

    private fun count(table: String): Long =
        jdbc().sql("SELECT COUNT(*) FROM $table").query(Long::class.java).single()

    private fun counts(): Map<String, Long> = listOf(
        "account", "ledger_envelope_anchor", "ledger_event",
        "account_membership", "account_opening",
    ).associateWith { count(it) }

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, BigDecimal(expected).compareTo(actual.units), "ожидалось $expected, получено ${actual.units}")
    }

    @Test
    fun `миграция control применяется и схема держит ровно одного OWNER`() {
        val svc = service()
        svc.configureBarriers(OpeningBarrierParams())
        val opener = newUser(svc)
        val owner = newUser(svc)
        val other = newUser(svc)
        val opened = (svc.openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value

        val indexes = jdbc().sql(
            "SELECT indexname FROM pg_indexes WHERE tablename = 'account_membership'",
        ).query(String::class.java).list()
        assertTrue(indexes.contains("ux_account_membership_owner"))

        assertThrows(DataIntegrityViolationException::class.java) {
            jdbc().sql(
                "INSERT INTO account_membership (account_id, user_id, role) VALUES (:a, :u, 'OWNER')",
            )
                .param("a", UUID.fromString(opened.accountId.value))
                .param("u", UUID.fromString(other.value))
                .update()
        }
        assertEquals(1, store.memberships(opened.accountId).count { it.role == Role.OWNER })
    }

    @Test
    fun `открытие счёта атомарно создаёт genesis, владельца, журнал и строку отчёта отдельно от касаний`() {
        clock.current = Instant.parse("2026-12-25T11:00:00Z")
        val svc = service()
        svc.configureBarriers(OpeningBarrierParams())
        val opener = newUser(svc)
        val owner = newUser(svc)
        val opened = (svc.openAccount(opener, owner, Money.of("300000")) as ControlResult.Ok).value

        assertEquals(listOf(AccountMembership(opened.accountId, owner, Role.OWNER)), store.memberships(opened.accountId))
        assertEquals(
            listOf(LedgerEvent.EnvelopeOpened(clock.current, opened.accountId, Money.of("300000"))),
            ledger.events(opened.accountId).toList(),
        )
        assertMoney("300000", ledger.bankroll(opened.accountId))
        val journaled = store.opening(opened.accountId)
        assertEquals(opened.opening, journaled)

        val reportRow = report.build(opened.accountId)
        assertEquals(0, reportRow.humanTouchesInWorkCycle)
        val openingRow = reportRow.opening
        assertNotNull(openingRow)
        assertEquals(opener, openingRow!!.actorId)
        assertEquals(owner, openingRow.ownerId)
        assertEquals(clock.current, openingRow.openedAt)
        assertMoney("300000", openingRow.genesisAmount)
        assertEquals(listOf(opened.accountId), store.openings().filter { it.accountId == opened.accountId }.map { it.accountId })
    }

    @Test
    fun `отказ по барьеру не создаёт счёт genesis членство и запись журнала`() {
        val svc = service()
        svc.configureBarriers(OpeningBarrierParams(minGenesisAmount = Money.of("1000")))
        val opener = newUser(svc)
        val owner = newUser(svc)
        val before = counts()

        val rejected = svc.openAccount(opener, owner, Money.of("500"))
        assertEquals(ControlReject.GENESIS_BELOW_MINIMUM, (rejected as ControlResult.Rejected).code)
        assertEquals(before, counts())
    }

    @Test
    fun `второй OWNER отклоняется сервисом и не меняет членство`() {
        val svc = service()
        svc.configureBarriers(OpeningBarrierParams())
        val opener = newUser(svc)
        val owner = newUser(svc)
        val work = newUser(svc)
        val account = (svc.openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value.accountId
        assertTrue(svc.grantMembership(owner, account, work, Role.WORK) is ControlResult.Ok)

        val second = svc.grantMembership(owner, account, work, Role.OWNER)
        assertEquals(ControlReject.SECOND_OWNER, (second as ControlResult.Rejected).code)
        assertEquals(Role.OWNER, store.membership(account, owner)?.role)
        assertEquals(Role.WORK, store.membership(account, work)?.role)
    }

    @Test
    fun `незаданный параметр в live - отказ без создания счёта и genesis`() {
        val live = service(BarrierProfile.LIVE)
        live.configureBarriers(OpeningBarrierParams(minGenesisAmount = Money.of("100")))
        val opener = newUser(live)
        val owner = newUser(live)
        val before = counts()

        val rejected = live.openAccount(opener, owner, Money.of("1000"))
        assertEquals(ControlReject.BARRIER_CONFIG_INCOMPLETE, (rejected as ControlResult.Rejected).code)
        assertEquals(before, counts())

        live.configureBarriers(
            OpeningBarrierParams(
                maxOpenings = 2,
                openingWindow = Duration.ofHours(24),
                minInterval = Duration.ofMinutes(1),
                postStopDelay = Duration.ofHours(1),
                minGenesisAmount = Money.of("100"),
            ),
        )
        assertTrue(live.openAccount(opener, owner, Money.of("1000")) is ControlResult.Ok)
    }

    @Test
    fun `задержка после останова блокирует открытие и пишет ссылку в журнал`() {
        clock.current = Instant.parse("2026-12-25T12:00:00Z")
        val svc = service()
        svc.configureBarriers(OpeningBarrierParams())
        val opener = newUser(svc)
        val owner = newUser(svc)
        val first = (svc.openAccount(opener, owner, Money.of("300000")) as ControlResult.Ok).value
        val firstOpening = first.opening
        store.recordAccountStop(
            AccountStop(
                accountId = first.accountId,
                ownerId = owner,
                initiatorId = opener,
                stoppedAt = clock.current,
                reason = AccountStopReason.EXHAUSTED,
            ),
        )
        svc.configureBarriers(OpeningBarrierParams(postStopDelay = Duration.ofHours(2)))
        clock.current = clock.current.plus(Duration.ofMinutes(30))
        val before = counts()

        val blocked = svc.openAccount(opener, owner, Money.of("1000"))
        assertEquals(ControlReject.POST_STOP_DELAY_ACTIVE, (blocked as ControlResult.Rejected).code)
        assertEquals(before, counts())

        clock.current = clock.current.plus(Duration.ofHours(2))
        val second = (svc.openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value
        assertEquals(first.accountId, second.opening.relatedStoppedAccountId)
        // журнал открытий не меняет денежные проекции и отчёт первого счёта
        assertMoney("300000", ledger.bankroll(first.accountId))
        val firstReportRow = report.build(first.accountId).opening
        assertNotNull(firstReportRow)
        assertEquals(firstOpening.accountId, firstReportRow!!.accountId)
        assertEquals(firstOpening.actorId, firstReportRow.actorId)
        assertEquals(firstOpening.ownerId, firstReportRow.ownerId)
        assertEquals(firstOpening.openedAt, firstReportRow.openedAt)
        assertEquals(firstOpening.genesisAmount, firstReportRow.genesisAmount)
        assertEquals(firstOpening.barrierConfigVersion, firstReportRow.barrierConfigVersion)
        assertTrue(report.build(second.accountId).opening != null)
        assertEquals(0, report.build(first.accountId).humanTouchesInWorkCycle)
    }
}

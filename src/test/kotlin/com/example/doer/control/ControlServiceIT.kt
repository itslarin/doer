package com.example.doer.control

import com.example.doer.DoerApplication
import com.example.doer.control.internal.application.ControlService
import com.example.doer.ledger.LedgerPort
import com.example.doer.report.ReportPeriod
import com.example.doer.report.internal.application.BuildAccountReport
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
 * account + anchor + genesis + OWNER + журнал; количественных барьеров и их таблицы
 * нет (ADR-0026); отказ без права не оставляет строк; ограничение «ровно один OWNER»
 * действует на уровне схемы.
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
    lateinit var configStore: AccountConfigStore

    @Autowired
    lateinit var report: BuildAccountReport

    @Autowired
    lateinit var dataSource: DataSource

    private val clock = MutableClock(Instant.parse("2026-12-25T10:00:00Z"))
    private val reportPeriod = ReportPeriod(
        Instant.parse("2026-12-01T00:00:00Z"),
        Instant.parse("2027-01-01T00:00:00Z"),
    )

    private fun service(openRight: (UserId) -> Boolean = { true }): ControlService = ControlService(
        store = store,
        ledger = ledger,
        clock = clock,
        openAuthority = AccountOpenAuthority(openRight),
        transactions = transactions,
        configStore = configStore,
        controlChangeDelay = Duration.ofHours(1),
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
    fun `миграция control применяется, схема держит ровно одного OWNER и не содержит барьеров`() {
        val svc = service()
        val opener = newUser(svc)
        val owner = newUser(svc)
        val other = newUser(svc)
        val opened = (svc.openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value

        val indexes = jdbc().sql(
            "SELECT indexname FROM pg_indexes WHERE tablename = 'account_membership'",
        ).query(String::class.java).list()
        assertTrue(indexes.contains("ux_account_membership_owner"))

        val barrierTables = jdbc().sql(
            "SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_name = 'opening_barrier_config'",
        ).query(Long::class.java).single()
        assertEquals(0L, barrierTables)

        val barrierColumns = jdbc().sql(
            "SELECT column_name FROM information_schema.columns " +
                "WHERE table_name = 'account_opening' AND (" +
                "column_name LIKE 'barrier%' OR column_name = 'max_openings' OR " +
                "column_name LIKE '%_seconds' OR column_name = 'min_genesis_amount')",
        ).query(String::class.java).list()
        assertTrue(barrierColumns.isEmpty(), "колонки барьеров остались: $barrierColumns")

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

        val reportRow = report.build(opened.accountId, reportPeriod)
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
    fun `отказ без права открытия не создаёт счёт genesis членство и запись журнала`() {
        val svc = service(openRight = { false })
        val opener = newUser(svc)
        val owner = newUser(svc)
        val before = counts()

        val rejected = svc.openAccount(opener, owner, Money.of("500"))
        assertEquals(ControlReject.OPEN_RIGHT_MISSING, (rejected as ControlResult.Rejected).code)
        assertEquals(before, counts())
    }

    @Test
    fun `стоп и старт счёта на Postgres - статус, отмена ордеров и ACCOUNT_STOPPED`() {
        clock.current = Instant.parse("2026-12-26T10:00:00Z")
        val svc = service()
        val opener = newUser(svc)
        val owner = newUser(svc)
        val opened = (svc.openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value
        val account = opened.accountId
        ledger.append(
            com.example.doer.shared.VenueLedgerEvent.FundsReserved(
                clock.current, account, com.example.doer.shared.VenueId("PAPER"),
                com.example.doer.shared.OrderId("o-1"), Money.of("100"),
            ),
        )
        ledger.append(
            com.example.doer.shared.VenueLedgerEvent.OrderPlaced(
                clock.current, account, com.example.doer.shared.VenueId("PAPER"),
                com.example.doer.shared.OrderId("o-1"), com.example.doer.shared.BundleId("b-1"),
                com.example.doer.shared.LegIntent(
                    venueId = com.example.doer.shared.VenueId("PAPER"),
                    fixtureId = com.example.doer.shared.FixtureId("f-1"),
                    market = com.example.doer.shared.MarketKey("soccer:1x2:ft"),
                    selection = com.example.doer.shared.Selection.HOME,
                    stake = Money.of("100"),
                    minOdds = BigDecimal("2.0"),
                ),
            ),
        )
        val stopped = svc.stopAccount(owner, account) as ControlResult.Ok
        assertEquals(com.example.doer.shared.AccountStatus.STOPPED, stopped.value.status)
        assertEquals(com.example.doer.shared.AccountStatus.STOPPED, store.statusAt(account, clock.current))
        assertEquals(
            listOf(com.example.doer.shared.OrderId("o-1")),
            ledger.events(account).filterIsInstance<com.example.doer.shared.VenueLedgerEvent.OrderCancelled>()
                .toList().map { it.orderId },
        )
        assertEquals(0, BigDecimal.ZERO.compareTo(ledger.reserved(account, com.example.doer.shared.VenueId("PAPER")).units))
        assertNotNull(store.statusRecord(account))
        val rejected = com.example.doer.exec.OrderReservationService(
            ledger,
            com.example.doer.risk.internal.application.MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal.ONE),
            clock,
            store,
        ).checkAndReserve(
            com.example.doer.shared.BundleIntent(
                bundleId = com.example.doer.shared.BundleId("b-2"),
                accountId = account,
                legs = listOf(
                    com.example.doer.shared.LegIntent(
                        venueId = com.example.doer.shared.VenueId("PAPER"),
                        fixtureId = com.example.doer.shared.FixtureId("f-2"),
                        market = com.example.doer.shared.MarketKey("soccer:1x2:ft"),
                        selection = com.example.doer.shared.Selection.HOME,
                        stake = Money.of("10"),
                        minOdds = BigDecimal("2.0"),
                    ),
                ),
            ),
            com.example.doer.shared.OrderId("o-2"),
        )
        assertEquals(
            com.example.doer.shared.RiskReject.ACCOUNT_STOPPED,
            (rejected as com.example.doer.exec.ReservationDecision.Rejected).code,
        )

        val started = svc.startAccount(owner, account) as ControlResult.Ok
        assertEquals(clock.current.plus(Duration.ofHours(1)), started.value.pendingStartAt)
        assertEquals(com.example.doer.shared.AccountStatus.STOPPED, store.statusAt(account, clock.current))
        clock.current = clock.current.plus(Duration.ofHours(1))
        assertEquals(com.example.doer.shared.AccountStatus.ACTIVE, svc.accountStatus(account))
    }

    @Test
    fun `второй OWNER отклоняется сервисом и не меняет членство`() {
        val svc = service()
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
    fun `повторное открытие и открытие после останова допустимы, ссылка пишется в журнал`() {
        clock.current = Instant.parse("2026-12-25T12:00:00Z")
        val svc = service()
        val opener = newUser(svc)
        val owner = newUser(svc)
        val openingsBefore = store.openings().size
        val accountsBefore = count("account")
        val first = (svc.openAccount(opener, owner, Money.of("300000")) as ControlResult.Ok).value
        val second = (svc.openAccount(opener, owner, Money.of("100000")) as ControlResult.Ok).value
        assertEquals(openingsBefore + 2, store.openings().size)

        store.recordAccountStop(
            AccountStop(
                accountId = first.accountId,
                ownerId = owner,
                initiatorId = opener,
                stoppedAt = clock.current,
                reason = AccountStopReason.EXHAUSTED,
            ),
        )
        clock.current = clock.current.plus(Duration.ofSeconds(1))

        val third = (svc.openAccount(opener, owner, Money.of("1000")) as ControlResult.Ok).value
        assertEquals(first.accountId, third.opening.relatedStoppedAccountId)
        assertEquals(openingsBefore + 3, store.openings().size)
        assertEquals(accountsBefore + 3, count("account"))
        // журнал открытий не меняет денежные проекции и отчёт первого счёта
        assertMoney("300000", ledger.bankroll(first.accountId))
        val firstReportRow = report.build(first.accountId, reportPeriod).opening
        assertNotNull(firstReportRow)
        assertEquals(first.opening.accountId, firstReportRow!!.accountId)
        assertEquals(first.opening.relatedStoppedAccountId, firstReportRow.relatedStoppedAccountId)
        assertTrue(report.build(second.accountId, reportPeriod).opening != null)
        assertEquals(0, report.build(first.accountId, reportPeriod).humanTouchesInWorkCycle)
    }
}
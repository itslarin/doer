package com.example.doer.ledger.internal.adapter.outbound.jdbc

import com.example.doer.DoerApplication
import com.example.doer.ledger.LedgerPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Ids
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

/**
 * Интеграционный тест ledger-адаптера на чистом Postgres (Testcontainers):
 * Liquibase применяет все миграции с нуля, затем проверяются append/events,
 * изоляция счетов, уникальность genesis, порядок и проекции.
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class JdbcLedgerAdapterTest {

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
    lateinit var ledger: LedgerPort

    @Autowired
    lateinit var dataSource: DataSource

    private val now: Instant = Instant.parse("2026-12-25T10:00:00Z")
    private val venue = VenueId("PAPER")

    private fun jdbc() = JdbcClient.create(dataSource)

    /** Провизьон счёта: account + anchor в одной транзакции, genesis — обычным append. */
    private fun openAccount(amount: String = "1000"): AccountId {
        val account = AccountId(Ids.newId().toString())
        jdbc().sql("INSERT INTO account (id) VALUES (:id)").param("id", UUID.fromString(account.value)).update()
        jdbc().sql("INSERT INTO ledger_envelope_anchor (account_id) VALUES (:id)")
            .param("id", UUID.fromString(account.value)).update()
        ledger.append(LedgerEvent.EnvelopeOpened(now, account, Money.of(amount)))
        return account
    }

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, actual.units.compareTo(BigDecimal(expected)),
            "ожидалось $expected, получено ${actual.units}")
    }

    @Test
    fun `миграции применяются на чистом Postgres, итоговая схема в разрезе счёта`() {
        // Liquibase применил changelog до старта контекста; проверяем итоговую схему.
        val indexes = jdbc().sql(
            "SELECT indexname FROM pg_indexes WHERE tablename = 'ledger_event'",
        ).query(String::class.java).list()
        assertTrue(indexes.contains("ux_ledger_event_envelope_opened_per_account"))
        assertFalse(indexes.contains("ux_ledger_event_envelope_opened"))
        val accountIdNullable = jdbc().sql(
            """
            SELECT is_nullable FROM information_schema.columns
            WHERE table_name = 'ledger_event' AND column_name = 'account_id'
            """.trimIndent(),
        ).query(String::class.java).single()
        assertEquals("NO", accountIdNullable)
    }

    @Test
    fun `счёта изолированы - события и проекции не смешиваются`() {
        val a = openAccount("300000")
        val b = openAccount("100000")

        val reservedA = VenueLedgerEvent.FundsReserved(now, a, venue, OrderId("o-a"), Money.of("1000"))
        ledger.append(reservedA)

        assertEquals(
            listOf(LedgerEvent.EnvelopeOpened(now, a, Money.of("300000")), reservedA),
            ledger.events(a).toList(),
        )
        assertEquals(listOf(LedgerEvent.EnvelopeOpened(now, b, Money.of("100000"))), ledger.events(b).toList())

        assertMoney("300000", ledger.bankroll(a))
        assertMoney("100000", ledger.bankroll(b))
        assertMoney("1000", ledger.reserved(a, venue))
        assertMoney("0", ledger.reserved(b, venue))
        assertMoney("299000", ledger.available(a, venue))
        assertMoney("100000", ledger.available(b, venue))
    }

    @Test
    fun `второй genesis на тот же счёт отклоняется, другой счёт открывается`() {
        val a = openAccount("300000")
        assertThrows(DataIntegrityViolationException::class.java) {
            ledger.append(LedgerEvent.EnvelopeOpened(now, a, Money.of("100")))
        }
        assertMoney("300000", ledger.bankroll(a))
        assertEquals(1, ledger.events(a).count())

        val b = openAccount("100000")
        assertMoney("100000", ledger.bankroll(b))
    }

    @Test
    fun `append в непровижиненный счёт отклоняется`() {
        val unknown = AccountId(Ids.newId().toString())
        assertThrows(IllegalStateException::class.java) {
            ledger.append(LedgerEvent.EnvelopeOpened(now, unknown, Money.of("100")))
        }
    }

    @Test
    fun `все типы событий сохраняются и читаются в порядке commit_seq`() {
        val account = openAccount("1000")
        val fixture = FixtureId("f-1")
        val order = OrderId("o-1")
        val bundle = BundleId("b-1")
        val leg = LegIntent(venue, fixture, Market.X1X2.toMarketKey(), Selection.HOME, Money.of("100"), BigDecimal("2.0"))
        val events = listOf(
            VenueLedgerEvent.FundsAllocated(now, account, venue, Money.of("500")),
            VenueLedgerEvent.FundsReturned(now, account, venue, Money.of("100")),
            VenueLedgerEvent.FundsReserved(now, account, venue, order, Money.of("100")),
            VenueLedgerEvent.OrderPlaced(now, account, venue, order, bundle, leg),
            VenueLedgerEvent.OrderPartiallyFilled(now, account, venue, order, Money.of("40"), BigDecimal("2.0")),
            VenueLedgerEvent.OrderFilled(now, account, venue, order, Money.of("60"), BigDecimal("2.0")),
            VenueLedgerEvent.PositionSettled(now, account, venue, order, Money.of("200"), Money.of("100")),
            VenueLedgerEvent.Fee(now, account, venue, order, Money.of("2")),
            VenueLedgerEvent.FundsReleased(now, account, venue, OrderId("o-2"), Money.of("10")),
            VenueLedgerEvent.OrderCancelled(now, account, venue, OrderId("o-2")),
            VenueLedgerEvent.OrderExpired(now, account, venue, OrderId("o-3")),
            VenueLedgerEvent.PositionVoided(now, account, venue, OrderId("o-3"), Money.of("10")),
            VenueLedgerEvent.Withdrawal(now, account, venue, Money.of("5")),
        )
        events.forEach(ledger::append)

        val read = ledger.events(account).toList()
        assertEquals(listOf<LedgerEvent>(LedgerEvent.EnvelopeOpened(now, account, Money.of("1000"))) + events, read)
    }

    @Test
    fun `проекции сворачиваются в разрезе счёта - fill, экспозиция, портфель`() {
        val a = openAccount("1000")
        val b = openAccount("1000")
        val fixture = FixtureId("f-1")
        val order = OrderId("o-1")
        val leg = LegIntent(venue, fixture, Market.X1X2.toMarketKey(), Selection.HOME, Money.of("100"), BigDecimal("2.0"))
        listOf(
            VenueLedgerEvent.FundsReserved(now, a, venue, order, Money.of("100")),
            VenueLedgerEvent.OrderPlaced(now, a, venue, order, BundleId("b-1"), leg),
            VenueLedgerEvent.OrderFilled(now, a, venue, order, Money.of("100"), BigDecimal("2.0")),
        ).forEach(ledger::append)

        assertMoney("100", ledger.exposure(a, fixture).gross)
        assertMoney("100", ledger.exposure(a, fixture).net)
        assertMoney("900", ledger.bankroll(a))
        assertMoney("0", ledger.exposure(b, fixture).gross)
        assertMoney("1000", ledger.bankroll(b))

        ledger.append(VenueLedgerEvent.PositionSettled(now, a, venue, order, Money.of("0"), Money.of("-100")))
        assertMoney("0", ledger.exposure(a, fixture).gross)
        val portfolio = ledger.portfolio(a)
        assertMoney("1000", portfolio.peak)
        assertEquals(0, BigDecimal("0.1").compareTo(portfolio.drawdown))
        assertEquals(1, portfolio.losingStreak)
    }

    @Test
    fun `параллельные append одного счёта сериализуются, разные счета не делят лок`() {
        val a = openAccount("1000")
        val b = openAccount("1000")
        val orderA = OrderId("o-a")
        val orderB = OrderId("o-b")

        // Держим лок якоря A в отдельной транзакции.
        val executor = Executors.newSingleThreadExecutor()
        try {
            dataSource.connection.use { lockConn ->
                lockConn.autoCommit = false
                lockConn.prepareStatement(
                    "SELECT account_id FROM ledger_envelope_anchor WHERE account_id = ? FOR UPDATE",
                ).use { ps ->
                    ps.setObject(1, UUID.fromString(a.value))
                    ps.executeQuery().use { rs -> assertTrue(rs.next()) }
                }

                val futureA = executor.submit {
                    ledger.append(VenueLedgerEvent.FundsReserved(now, a, venue, orderA, Money.of("10")))
                }
                // Append в B не ждёт лок A.
                ledger.append(VenueLedgerEvent.FundsReserved(now, b, venue, orderB, Money.of("20")))
                assertMoney("20", ledger.reserved(b, venue))

                Thread.sleep(300)
                assertFalse(futureA.isDone, "append в A должен ждать лок якоря A")

                lockConn.rollback()
                futureA.get(5, TimeUnit.SECONDS)
                assertMoney("10", ledger.reserved(a, venue))
            }
        } finally {
            executor.shutdownNow()
        }
        val eventsA = ledger.events(a).toList()
        assertEquals(2, eventsA.size)
        assertTrue(eventsA.last() is VenueLedgerEvent.FundsReserved)
    }
}
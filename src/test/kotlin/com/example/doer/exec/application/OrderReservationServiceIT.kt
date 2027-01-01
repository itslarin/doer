package com.example.doer.exec.application

import com.example.doer.DoerApplication
import com.example.doer.exec.OrderReservationService
import com.example.doer.exec.ReservationDecision
import com.example.doer.ledger.LedgerPort
import com.example.doer.risk.internal.application.MinimalRiskControl
import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.ClockPort
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Ids
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.RiskReject
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

/**
 * ADR-0025 / REQ-EXEC-003 на чистом Postgres (Testcontainers): check-and-reserve
 * выполняется под локом якоря счёта одной транзакцией; параллельные заявки на всё
 * Available сериализуются, проходит одна; отказ risk-контроля не пишет событий.
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class OrderReservationServiceIT {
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

    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val venue = VenueId("PAPER")
    private val fixture = FixtureId("f-1")
    private val clock = object : ClockPort {
        override fun now(): Instant = now
    }

    private fun jdbc() = JdbcClient.create(dataSource)

    private fun openAccount(amount: String): AccountId {
        val account = AccountId(Ids.newId().toString())
        jdbc().sql("INSERT INTO account (id) VALUES (:id)")
            .param("id", UUID.fromString(account.value)).update()
        jdbc().sql("INSERT INTO ledger_envelope_anchor (account_id) VALUES (:id)")
            .param("id", UUID.fromString(account.value)).update()
        ledger.append(LedgerEvent.EnvelopeOpened(now, account, Money.of(amount)))
        return account
    }

    private fun bundle(account: AccountId, stake: String, bundleId: String = "b-1"): BundleIntent =
        BundleIntent(
            bundleId = BundleId(bundleId),
            accountId = account,
            legs = listOf(
                LegIntent(
                    venueId = venue,
                    fixtureId = fixture,
                    market = Market.X1X2.toMarketKey(),
                    selection = Selection.HOME,
                    stake = Money.of(stake),
                    minOdds = BigDecimal("2.0"),
                ),
            ),
        )

    @Test
    fun `параллельные заявки на всё Available сериализуются - проходит одна`() {
        val account = openAccount("1000")
        val service = OrderReservationService(
            ledger,
            MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal.ONE),
            clock,
        )
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val calls = listOf("o-1", "o-2").map { orderId ->
                executor.submit<ReservationDecision> {
                    start.await()
                    service.checkAndReserve(bundle(account, "1000"), OrderId(orderId))
                }
            }
            start.countDown()
            val results = calls.map { it.get(10, TimeUnit.SECONDS) }

            val reserved = results.filterIsInstance<ReservationDecision.Reserved>()
            val rejected = results.filterIsInstance<ReservationDecision.Rejected>()
            assertEquals(1, reserved.size, "должна пройти ровно одна заявка: $results")
            assertEquals(1, rejected.size, "вторая должна быть отклонена: $results")
            assertEquals(RiskReject.INSUFFICIENT_AVAILABLE, rejected.single().code)
            val events = ledger.events(account).toList()
            assertEquals(1, events.count { it is VenueLedgerEvent.FundsReserved })
            assertEquals(0, BigDecimal("1000").compareTo(ledger.reserved(account, venue).units))
            assertEquals(0, BigDecimal("0").compareTo(ledger.available(account, venue).units))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `отказ risk-контроля не пишет событий в ledger`() {
        val account = openAccount("1000")
        val strict = MinimalRiskControl(maxStakeFractionOfAvailable = BigDecimal("0.01"))
        val service = OrderReservationService(ledger, strict, clock)
        val before = ledger.events(account).toList()

        val result = service.checkAndReserve(bundle(account, "200"), OrderId("o-1"))

        assertEquals(RiskReject.STAKE_CAP, (result as ReservationDecision.Rejected).code)
        assertEquals(before, ledger.events(account).toList())
        assertEquals(0, BigDecimal("0").compareTo(ledger.reserved(account, venue).units))
        assertTrue(ledger.events(account).toList().single() is LedgerEvent.EnvelopeOpened)
    }
}
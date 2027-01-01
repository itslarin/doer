package com.example.doer.feed.soccer

import com.example.doer.risk.internal.application.MinimalRiskControl
import com.example.doer.staking.fixedStakingRegistry
import com.example.doer.staking.internal.domain.FlatStakingPolicy
import com.example.doer.feed.soccer.internal.application.ReplayRunner
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.ReplayClock
import com.example.doer.exec.internal.adapter.outbound.paper.PaperVenueAdapter
import com.example.doer.strategy.soccer.internal.application.StubStrategy
import com.example.doer.shared.VenueLedgerEvent
import com.example.doer.DoerApplication
import com.example.doer.catalog.CatalogRegistry
import com.example.doer.catalog.internal.application.CatalogService
import com.example.doer.feed.soccer.FeedTestSupport
import com.example.doer.feed.soccer.internal.configuration.FeedProperties
import com.example.doer.feed.soccer.internal.adapter.outbound.csv.CsvFeedAdapter
import com.example.doer.feed.soccer.internal.adapter.outbound.memory.InMemoryFeedStore
import com.example.doer.feed.soccer.internal.adapter.outbound.memory.InMemoryQuarantineSink
import com.example.doer.feed.soccer.internal.adapter.outbound.file.SourceFileStore
import com.example.doer.feed.soccer.internal.application.LoadArchive
import com.example.doer.ledger.LedgerPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.Ids
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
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
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import javax.sql.DataSource

/**
 * Сквозной прогон завершённого сезона (фикстура 2024/25): CSV → PIT-доступ →
 * strategy-заглушка → flat staking → risk-контроль → PaperVenueAdapter → JdbcLedgerAdapter
 * на чистом Postgres (Liquibase) → ReplayReport с явной пометкой «не доказательство».
 */
@SpringBootTest(classes = [DoerApplication::class])
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class ReplaySmokeIT {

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

    @TempDir
    lateinit var tempDir: Path

    private val account = AccountId(Ids.newId().toString())
    private val paperVenue = VenueId("PAPER")
    private val genesisAt = Instant.parse("2024-08-01T00:00:00Z")

    private fun assertMoney(expected: String, actual: Money) {
        assertEquals(0, BigDecimal(expected).compareTo(actual.units), "ожидалось $expected, получено ${actual.units}")
    }

    private fun provisionAccount(amount: String) {
        val jdbc = JdbcClient.create(dataSource)
        jdbc.sql("INSERT INTO account (id) VALUES (:id)")
            .param("id", java.util.UUID.fromString(account.value)).update()
        jdbc.sql("INSERT INTO ledger_envelope_anchor (account_id) VALUES (:id)")
            .param("id", java.util.UUID.fromString(account.value)).update()
        ledger.append(LedgerEvent.EnvelopeOpened(genesisAt, account, Money.of(amount)))
    }

    @Test
    fun `сквозной replay сезона на Postgres даёт отчёт с пометкой стратегия-заглушка`() {
        provisionAccount("300000")
        val properties = FeedProperties()
        val registry = CatalogRegistry()
        FeedTestSupport.registerFixture(registry, "E0", LocalDate.of(2024, 8, 10), "Man United", "Fulham")
        FeedTestSupport.registerFixture(registry, "E0", LocalDate.of(2024, 8, 10), "Ipswich", "Liverpool")
        FeedTestSupport.registerFixture(registry, "E0", LocalDate.of(2024, 8, 17), "Arsenal", "Wolves")
        val catalog = CatalogService(registry)
        val adapter = CsvFeedAdapter(properties)
        val store = InMemoryFeedStore(properties)
        val loader = LoadArchive(
            catalog = catalog,
            sourceFiles = SourceFileStore(tempDir),
            adapter = adapter,
            store = store,
            quarantine = InMemoryQuarantineSink(),
        )
        val bytes = checkNotNull(javaClass.getResourceAsStream("/fixtures/E0-2425-sample.csv"))
            .use { it.readAllBytes() }
        val loaded = loader.load(
            url = "https://example.test/E0-2425.csv",
            bytes = bytes,
            retrievedAt = Instant.parse("2026-12-25T10:00:00Z"),
            leagueCode = "E0",
            season = "2425",
        )
        assertEquals(3, loaded.acceptedFixtures)

        val clock = ReplayClock(genesisAt)
        val paper = PaperVenueAdapter(paperVenue, clock)
        val runner = ReplayRunner(
            history = store,
            strategy = StubStrategy(),
            stakingPolicies = fixedStakingRegistry(account, FlatStakingPolicy(java.math.BigDecimal("0.015"))),
            risk = MinimalRiskControl(),
            venue = paper,
            ledger = ledger,
            clock = clock,
            accountId = account,
            quoteBookmaker = BookmakerId("MARKET_AVG"),
        )
        val report = runner.replay("2425", "E0")

        assertFalse(report.producesEvidence)
        assertTrue(report.notice.contains("не доказательство"))
        assertEquals(3, report.fixturesTotal)
        assertEquals(3, report.betsPlaced)
        assertEquals(2, report.betsSettled)
        assertEquals(1, report.openPositions)
        assertMoney("8932.50", report.turnover)
        assertMoney("67.50", report.pnl)
        assertMoney("295566.49", report.closingBankroll)
        assertMoney("295566.49", ledger.bankroll(account))
        assertNull(report.clv.value)
        assertEquals(2, report.clv.betsWithReference)

        val events = ledger.events(account).toList()
        assertEquals(1, events.count { it is LedgerEvent.EnvelopeOpened })
        assertEquals(3, events.count { it is VenueLedgerEvent.OrderFilled })
        assertEquals(2, events.count { it is VenueLedgerEvent.PositionSettled })
        assertMoney("4501.01", ledger.exposure(account, report.bets.last().fixtureId).gross)
        assertMoney("0", ledger.reserved(account, paperVenue))
    }
}

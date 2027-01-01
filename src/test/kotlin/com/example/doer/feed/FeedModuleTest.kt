package com.example.doer.feed

import com.example.doer.feed.soccer.internal.configuration.FeedProperties

import com.example.doer.feed.soccer.internal.adapter.outbound.parquet.ParquetMarketLineAdapter

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.modulith.test.ApplicationModuleTest
import org.springframework.test.context.TestPropertySource
import java.nio.file.Path

@ApplicationModuleTest
@TestPropertySource(
    properties = [
        "spring.autoconfigure.exclude=" +
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration," +
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration," +
            "org.springframework.boot.liquibase.autoconfigure.LiquibaseAutoConfiguration," +
            "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration," +
            "org.springframework.modulith.events.jpa.JpaEventPublicationAutoConfiguration," +
            "org.springframework.modulith.events.config.EventPublicationAutoConfiguration," +
            "org.springframework.modulith.events.config.EventExternalizationAutoConfiguration",
    ],
)
class FeedModuleTest {

    @Autowired
    lateinit var properties: FeedProperties

    @Autowired
    lateinit var marketLinePort: MarketLinePort

    @Test
    fun `модуль feed поднимается в изоляции и читает параметры архива`() {
        assertEquals(72, properties.prematchLookbackHours)
        assertEquals(48, properties.settlementOffsetHours)
        assertEquals("feed-csv-v2", properties.parserVersion)
        assertEquals("data/archive-movement", properties.archiveMovementRoot)
        assertTrue(marketLinePort is ParquetMarketLineAdapter)
        assertEquals(Path.of("data", "archive-movement"), Path.of(properties.archiveMovementRoot))
    }
}

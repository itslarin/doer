package com.example.doer.feed.football

import com.example.doer.feed.MarketLinePort

import com.example.doer.feed.football.ParquetMarketLineAdapter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.nio.file.Path

/** Spring-конфигурация `MarketLinePort` (`ADR-0044`): исторический Parquet-адаптер. */
@Configuration
class MarketLineConfiguration {
    @Bean
    fun marketLinePort(properties: FeedProperties): MarketLinePort =
        ParquetMarketLineAdapter(Path.of(properties.archiveMovementRoot))
}

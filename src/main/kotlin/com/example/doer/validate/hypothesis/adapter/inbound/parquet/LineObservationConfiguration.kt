package com.example.doer.validate.hypothesis.adapter.inbound.parquet

import com.example.doer.feed.MarketLinePort
import com.example.doer.validate.hypothesis.application.LineDropObservationRule
import com.example.doer.validate.hypothesis.application.LineMatchSource
import com.example.doer.validate.hypothesis.application.ObservationSource
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Spring-конфигурация исследовательского источника наблюдений из линий (`ADR-0044`). */
@Configuration
class LineObservationConfiguration {
    @Bean
    fun lineMatchSource(): LineMatchSource = ParquetLineMatchSource()

    @Bean
    fun lineObservationSource(
        marketLinePort: MarketLinePort,
        lineMatchSource: LineMatchSource,
    ): ObservationSource = LineObservationSource(
        linePort = marketLinePort,
        matchSource = lineMatchSource,
        rule = LineDropObservationRule(),
    )
}

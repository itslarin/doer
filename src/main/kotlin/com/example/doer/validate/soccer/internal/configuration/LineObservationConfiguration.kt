package com.example.doer.validate.soccer.internal.configuration

import com.example.doer.validate.soccer.internal.adapter.outbound.parquet.ParquetLineMatchSource
import com.example.doer.validate.soccer.internal.application.LineObservationSource

import com.example.doer.feed.MarketLinePort
import com.example.doer.validate.soccer.internal.domain.LineDropObservationRule
import com.example.doer.validate.internal.hypothesis.application.LineMatchSource
import com.example.doer.validate.internal.hypothesis.application.ObservationSource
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

package com.example.doer.report

import com.example.doer.control.ControlStore
import com.example.doer.report.application.BuildAccountReport
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ReportConfiguration {
    @Bean
    fun buildAccountReport(store: ControlStore): BuildAccountReport = BuildAccountReport(store)
}

package com.example.doer.report

import com.example.doer.DoerApplication
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.modulith.core.ApplicationModules

class ReportModuleTest {
    private val modules = ApplicationModules.of(DoerApplication::class.java)

    @Test
    fun `модуль report выделен и границы модулей соблюдены`() {
        modules.verify()
        val report = modules.getModuleByName("report")
        assertTrue(report.isPresent, "модуль report должен быть обнаружен Spring Modulith")
    }
}

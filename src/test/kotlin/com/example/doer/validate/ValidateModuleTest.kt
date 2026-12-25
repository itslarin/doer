package com.example.doer.validate

import com.example.doer.DoerApplication
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.modulith.core.ApplicationModules

class ValidateModuleTest {

    private val modules = ApplicationModules.of(DoerApplication::class.java)

    @Test
    fun `модуль validate выделен, границы модулей соблюдены`() {
        modules.verify()
        val validate = modules.getModuleByName("validate")
        assertTrue(validate.isPresent, "модуль validate должен быть обнаружен Spring Modulith")
    }
}

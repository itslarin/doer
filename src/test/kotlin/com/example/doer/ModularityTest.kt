package com.example.doer

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields
import org.junit.jupiter.api.Test
import org.springframework.modulith.core.ApplicationModules
import org.springframework.modulith.docs.Documenter

class ModularityTest {
    private val modules = ApplicationModules.of(DoerApplication::class.java)

    @Test
    fun `границы модулей соблюдены`() {
        modules.verify()
    }

    @Test
    fun `документация модулей`() {
        Documenter(modules).writeDocumentation()
    }

    @Test
    fun `гексагон - domain не знает про Spring и адаптеры`() {
        noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "org.springframework..", "..adapter..", "jakarta.persistence.."
            )
            .allowEmptyShould(true)  // до появления domain-пакетов правило молчит
            .check(ClassFileImporter().importPackages("com.example.doer"))
    }

    @Test
    fun `ADR-0016 - поля id не генерируются БД`() {
        val classes = ClassFileImporter().importPackages("com.example.doer")
        noFields().that().haveName("id")
            .should().beAnnotatedWith("jakarta.persistence.GeneratedValue")
            .allowEmptyShould(true).check(classes)
        noFields().that().haveName("id")
            .should().beAnnotatedWith("org.hibernate.annotations.GenericGenerator")
            .allowEmptyShould(true).check(classes)
    }
}

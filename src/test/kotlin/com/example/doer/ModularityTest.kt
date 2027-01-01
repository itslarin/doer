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
    fun `shared - словарь без сервисов, адаптеров и зависимостей на другие модули`() {
        noClasses().that().resideInAPackage("com.example.doer.shared..")
            .should().beAnnotatedWith("org.springframework.stereotype.Service")
            .allowEmptyShould(true)
            .check(ClassFileImporter().importPackages("com.example.doer"))
        noClasses().that().resideInAPackage("com.example.doer.shared..")
            .should().beAnnotatedWith("org.springframework.stereotype.Component")
            .allowEmptyShould(true)
            .check(ClassFileImporter().importPackages("com.example.doer"))
        noClasses().that().resideInAPackage("com.example.doer.shared..")
            .should().beAnnotatedWith("org.springframework.stereotype.Repository")
            .allowEmptyShould(true)
            .check(ClassFileImporter().importPackages("com.example.doer"))
        noClasses().that().resideInAPackage("com.example.doer.shared..")
            .and().haveSimpleNameNotEndingWith("Test")
            .should().dependOnClassesThat().resideInAnyPackage(
                "com.example.doer.catalog..",
                "com.example.doer.control..",
                "com.example.doer.exec..",
                "com.example.doer.feed..",
                "com.example.doer.ledger..",
                "com.example.doer.report..",
                "com.example.doer.risk..",
                "com.example.doer.staking..",
                "com.example.doer.strategy..",
                "com.example.doer.validate..",
            )
            .allowEmptyShould(true)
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

package com.example.doer

class ModularityTest {
    private val modules = ApplicationModules.of(BetApplication::class.java)

    @Test fun `границы модулей соблюдены`() = modules.verify()

    @Test fun `документация модулей`() =
        Documenter(modules).writeDocumentation()

    @Test fun `гексагон: domain не знает про Spring и адаптеры`() {
        noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "org.springframework..", "..adapter..", "jakarta.persistence.."
            ).check(ImportClasses().doImport("bet"))
    }
}
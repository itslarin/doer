// src/main/kotlin/com/example/doer/shared/package-info.java
/**
 * Общий словарь и чистые правила видов спорта: идентификаторы, Money, перечисления,
 * снимки, события учёта, ClockPort, MarketKey и спортивные типы/правила
 * (`shared.<sport>`, например `shared.basketball`, ADR-0050).
 *
 * OPEN — доступен всем модулям. Это допустимо только потому, что здесь нет
 * use cases, Spring-бинов, адаптеров и зависимостей на другие модули; спортивные
 * подпакеты — чистые типы и stateless-функции. Как только здесь появится
 * сервис/адаптер/состояние, shared превратится в god-модуль, и verify() это не
 * поймает — зависимости на OPEN легальны.
 *
 * Правило для ArchUnit: в ..shared.. не должно быть классов с @Service, @Component,
 * @Repository, контроллеров и зависимостей на ..adapter.. и другие модули
 * (проверяется `ModularityTest`).
 */
@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.OPEN
)
package com.example.doer.shared;

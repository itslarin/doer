// src/main/java/com/example/doer/shared/package-info.java
/**
 * Общий словарь: идентификаторы, Money, перечисления, снимки, события учёта, ClockPort.
 *
 * OPEN — доступен всем модулям. Это допустимо только потому, что здесь нет логики:
 * ни use cases, ни Spring-бинов, ни адаптеров. Как только здесь появится поведение,
 * shared превратится в god-модуль, и verify() это не поймает — зависимости на OPEN легальны.
 *
 * Правило для ArchUnit: в ..shared.. не должно быть классов с @Service, @Component, @Repository и зависимостей на ..adapter..
 */
@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.OPEN
)
package com.example.doer.shared;
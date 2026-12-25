---
id: SESSION-2026-12-25-15
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-validate, REQ-VALIDATE-002, REQ-VALIDATE-004, REQ-VALIDATE-005, ADR-0024, ADR-0012]
---

# 2026-12-25 · 15 — срез 2 `add-validate`: статистика, калибровка, чувствительность

**Цель сессии:** продолжить `add-validate` после среза 1 — задачи 3.1–3.3 и 4.1–4.3.
**Exit:** 12/21 задач отмечены, тесты `REQ-VALIDATE-002/004/005` зелёные, `mvn verify`
и `openspec validate --strict` зелёные, сессия и `STATE.md` обновлены, коммит.

## Решили

- **Кластерный bootstrap (`validate/domain/ClusterBootstrap.kt`, задача 3.1).**
  Ресэмплинг по событиям (`fixtureId`), все ставки события вместе; фиксированный seed,
  95%-й перцентильный CI (линейная интерполяция порядковых статистик), детерминизм при
  одинаковых входе и seed; `mean`-хелпер для среднего; пустой вход → `null`.
- **Страты и Holm (`validate/domain/Strata.kt`, задача 3.2).** Группировка рынок×лига,
  пул отделён и всегда `referenceOnly=true` (не входит в `admissionBasis`), Holm-Bonferroni
  с монотонной поправкой и ограничением 1; тест «пул не обосновывает допуск» и смена
  значимости при K>1.
- **Калибровка (`validate/domain/Calibration.kt`, задача 3.3).** Бинарный log-loss
  вероятности выбранного исхода стратегии против фактического исхода на покрытом
  Pinnacle подмножестве; baseline — Shin-вероятность закрытия Pinnacle; при отсутствии
  полного эталона страта помечается «недоступна» (`CalibrationOutcome.available=false`,
  `note`, без подмены `MARKET_AVG`), `calibrationFailed` — ранний стоп; `toEntry()`
  даёт контрактный `CalibrationEntry`.
- **Чувствительность (`validate/application/RunSensitivity.kt`, задача 4.1).**
  Отдельные replay-прогоны по сеткам `24/48/72/120` (база 72/48, консервативно 120),
  базовое значение другого параметра, общая точка `(72, 48)` переиспользуется (7
  прогонов на 4+4); флаги `baseline`/`conservative`; CLV считается по `ReplayBet`
  с полным набором Pinnacle closing (`closingMarketOdds`) через `ClvCalculator` и
  `ClusterBootstrap`; правила `LEAK_SUSPECTED` по `ADR-0024` (короткий lookback/offset,
  разный знак 72 vs 120 для CLV и 48 vs 120 для ROI).
- **Временная база чувствительности (задачи 4.2, 4.3).**
  `HistoryPort.result(fixtureId, asOf, settlementOffsetHours?)` и `InMemoryFeedStore`
  учитывают offset прогона (по умолчанию из `FeedProperties`); `ReplayRunner` передаёт
  свой offset. `LoadArchive.reparse(fileId, parserVersion, lookbackHours?)` перечитывает
  сохранённое сырьё с другим lookback. `RunSensitivity` считает матчи с
  `kickoff_time_missing` и делает отдельный прогон без них; различие знака CLV/ROI
  выставляет `LEAK_SUSPECTED`; счётчик `missingTimeFixtures` проброшен в результат.
- **Границы модулей.** `ReplayReport`/`ReplayBet`/`BetOutcome`/`ClvSkeleton` перенесены
  в публичный пакет `com.example.doer.feed` (`feed/ReplayReport.kt`), чтобы `validate`
  зависел только от экспортируемого API `feed`; `ReplayRunner` дополняет ставку
  полным `closingMarketOdds`. `shared.Model` получил `Market.selections` (используется
  feed и validate, без цикла модулей).

## Отложили

- Задачи 5.1–5.2 (сборка отчёта и `RunValidation`), 6.1–6.3 (gate M1, сертификат,
  пороги конституции), 7.1–7.2 (сайзинг/стресс), 8.1–8.2 (закрытие среза) — 9 задач.
- Хвост `add-accounts` (7 задач `CAP-CONTROL`) и live/M1 — без изменений.

## Следующий шаг

Сессия 16: `ValidationReportBuilder` + `RunValidation` + `GateM1`/`PolicyCertificate`
(задачи 5.1–6.3), затем сайзинг/стресс (7.1–7.2) и закрытие (8.1–8.2).

## Проверки

`mvn clean verify` — BUILD SUCCESS: 105 unit-тестов (включая Testcontainers Postgres,
`ModularityTest`, `FeedModuleTest`), `ReplaySmokeIT` 1/1. Новые тесты:
`ClusterBootstrapTest` 4, `StrataTest` 4, `CalibrationTest` 4, `RunSensitivityTest` 6;
расширены `PointInTimeTest` (таблица offset 24/48/72/120) и `ConservativeAsOfTest`
(`reparse` с lookback 120). `openspec validate add-validate --strict` и
`openspec validate --specs --strict` — зелёные. Ветка `main`.

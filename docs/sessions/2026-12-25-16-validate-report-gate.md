---
id: SESSION-2026-12-25-16
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-validate, REQ-VALIDATE-001, REQ-VALIDATE-002, REQ-VALIDATE-003, REQ-VALIDATE-006, REQ-VALIDATE-007, ADR-0010, ADR-0012, ADR-0015, ADR-0020, ADR-0024, Q-0014, Q-0025]
---

# 2026-12-25 · 16 — срез 3 `add-validate`: отчёт, `RunValidation`, gate M1 и сертификат

**Цель сессии:** задачи 5.1–6.3 `add-validate` — сборка отчёта, оркестрация,
gate M1/`PolicyCertificate`, пороги конституции.
**Exit:** 17/21 задач отмечены (в прошлом `STATE.md` ошибочно стояло 18/21: 12 + 5),
тесты сценариев `REQ-VALIDATE-003`/`006`/`007` (кроме сайзинга/стресса) и
`ValidateModuleTest` зелёные, отчёт проходит схему, `mvn verify` и
`openspec validate --strict` зелёные, сессия и `STATE.md` обновлены, коммит.

## Решили

- **Сборка отчёта (`validate/application/ValidationReportBuilder.kt`, задача 5.1).**
  `ValidationReportBuildInput` + builder: калибровка (log-loss по ставкам с
  вероятностью стратегии и полным Pinnacle closing), CLV по стратам рынок×лига
  (Shin и proportional, кластерный bootstrap, `coverage_limited`), ROI по страте
  `ALL_MATCHES` и `CLV_COVERED` + справочный пул (`reference_only=true`), покрытие
  `CoverageEntry` по сезону×рынку из `BuildCoverageReport.seasonMarketClv`, затем
  `GateM1`. Ставка без полного Pinnacle closing исключается только из CLV и остаётся
  в ROI полной выборки; сезон с `matchesClvEligible < matchesTotal` помечается
  `limited_coverage` и не может быть единственным основанием допуска (`REQ-FEED-007`
  и `REQ-VALIDATE-006`: неполное покрытие — доля ниже 100%).
- **Входные данные ставки для validate (`feed`, шов).** `ReplayBet` получил
  `season`, `leagueCode`, `strategyProbability`, `marketOutcome`; `HistoryPort`
  получил `leagueCode(fixtureId)` (реализован в `InMemoryFeedStore`); `ReplayRunner`
  заполняет атрибуцию сезона/лиги, вероятность оценки стратегии и фактический исход
  рынка. `CoverageReport`/`SeasonMarketClvCoverage` вынесены в публичный пакет
  `com.example.doer.feed` (как `ReplayReport` в сессии 15), чтобы `validate` не
  зависел от внутреннего `feed.application` (Spring Modulith `modules.verify()`).
- **Оркестрация (`validate/application/RunValidation.kt`, задача 5.2).** `RunValidation`
  + `ValidationRunRequest`: baseline replay → `RunSensitivity` (сетки 24/48/72/120,
  база 72/48, консервативные 120, 4+4 с общей точкой) → `ValidationReportBuilder`.
  `RunSensitivity` научился принимать список сезонов (`ReplayRunRequest.seasons`);
  `RunValidation` для нескольких сезонов объединяет per-season прогоны с сохранением
  атрибуции ставок. `producesEvidence=false` даёт notice «не доказательство» и отказ
  `NOT_EVIDENCE` без сертификата. Сайзинг/стресс передаются запросом до задачи 7.1.
- **Gate M1 (`validate/domain/GateM1.kt`, задача 6.1).** Чистая функция
  `ValidationReport`/`ValidationReportDraft` + `ConstitutionThresholds?` +
  `ValidationSample`: `NOT_EVIDENCE`, `IN_SAMPLE_ONLY`, `CALIBRATION_FAILED` (ранний
  стоп до CLV/ROI), `CLV_SIGN_MISMATCH`, `CLV_NOT_SIGNIFICANT` (CLV > 0, нижняя
  граница 95% CI > 0, Holm по заявленным стратам отдельно Shin и proportional),
  `ROI_BELOW_THRESHOLD` (ROI < 2% net на полной выборке), `CLV_POSITIVE_ROI_NONPOSITIVE`,
  `LEAK_SUSPECTED`, `COVERAGE_INSUFFICIENT`, `SIZING_THRESHOLD_EXCEEDED`,
  `STRESS_FAILED`; каждый отказ содержит код и числа. p-значение для Holm
  восстанавливается из контрактного CI bootstrap (`SE=(ci_high−ci_low)/(2·1.96)`,
  `z=mean/SE`, нормальная аппроксимация) — распределение bootstrap в JSON не входит.
  Природа выборки OOS передаётся параметром `ValidationSample`, т.к. поле OOS в
  контракте отчёта отсутствует; `IN_SAMPLE_ONLY` фиксируется в `decision`.
- **Сертификат (`PolicyTriple`, `isValidFor`, задача 6.2).** Сертификат содержит
  тройку (счёт, версия политики, версия конституции, банкролл); `isValidFor(triple)`
  ложен при смене любого элемента или чужом счёте; `REFUSED` всегда без сертификата.
- **Пороги конституции (`ConstitutionThresholds`, задача 6.3).** `maxProbRuin`,
  `drawdownThreshold` (X), `maxProbDrawdown`, `minCvar` передаются из конституции счёта;
  в коде нет числовых значений `Q-0014`. В paper пороги не обязательны (`null` не
  блокирует, J-07); при заданных порогах смена значения меняет вердикт без правки кода.
- **Контракт и документация.** `validate-report.schema.json` не менялся (новые
  поля не понадобились); `design.md` дополнен решениями по OOS-параметру, p-value из CI
  и порогам конституции; `ADR-0024` обновлён раздел «Где реализовано/обеспечено»;
  `tasks.md` — отмечены 5.1–5.2 и 6.1–6.3; `STATE.md` выровнен (17/21).
- **Тесты.** Новые: `GateM1Test` (13 сценариев `REQ-VALIDATE-003`: положительный OOS,
  отрицательный/широкий CI, ROI, in-sample, CLV+неположительный ROI, знак, утечка,
  калибровка, заглушка, покрытие, пороги, стресс, инвалидация сертификата),
  `ValidationReportBuilderTest` (2: фикстура с матчем без Pinnacle и два сезона),
  `RunValidationTest` (3: оркестрация и сетки, `producesEvidence=false`, сквозной
  прогон на фикстуре через `ReplayRunner`), `ValidateModuleTest`; расширены
  `CoverageReportTest` (`seasonMarketClv`) и `ReplaySmokeIT` (без изменений сценария).

## Отложили

- Задачи 7.1–7.2: `SizingStress.kt` (Monte Carlo / block-bootstrap по событиям,
  `P(ruin)`, `P(просадка > X)`, `max_required_stake`, `CVaR`, стресс ROI=0/ROI=−2%) и
  включение сайзинга/стресса в отчёт и `GateM1` (`STRESS_FAILED` уже обрабатывается
  при переданных метриках).
- Задачи 8.1–8.2: полный прогон всех сценариев и закрытие среза.
- Хвост `add-accounts` (7 задач `CAP-CONTROL`), live/M1; `Q-0014`, `Q-0038`, `Q-0039`
  остаются открытыми, текущий срез не блокируют. Новых `Q` и `ADR` нет.

## Следующий шаг

Сессия 17: задачи 7.1–7.2 (расчёт `SizingStress` и включение в отчёт/`GateM1`) и
закрытие 8.1–8.2 (`mvn test`/`mvn verify`, все сценарии `REQ-VALIDATE-001..007`,
`openspec validate --strict`, обновление документов и архивация при готовности).

## Проверки

`mvn clean verify` — BUILD SUCCESS: 124 unit-теста (0 failures, 0 errors; включая
Testcontainers Postgres, `ModularityTest`, `FeedModuleTest`, `ValidateModuleTest`),
`ReplaySmokeIT` 1/1. `openspec validate add-validate --strict` и
`openspec validate --specs --strict` — зелёные. Ветка `main`.

---
id: SESSION-2026-12-25-14
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-validate, REQ-VALIDATE-001, REQ-VALIDATE-006, ADR-0024, ADR-0012, ADR-0010, Q-0025, Q-0040]
---

# 2026-12-25 · 14 — срез 1 `add-validate`: контракт отчёта, временная база и CLV

**Цель сессии (вариант A):** реализовать задачи 1.1–2.2 `add-validate` — контракт
отчёта, временную базу и CLV.
**Exit:** 6/21 задач отмечены, тесты инвариантов/JSON round-trip,
`kickoff_time_missing`, `clvEligible` по `(fixture, market)`, Shin/proportional и CLV
зелёные, `mvn verify` и `openspec validate --strict` зелёные, сессия и `STATE.md`
обновлены, коммит.

## Решили

- **Контракт отчёта (`validate/domain/ValidationModels.kt`, задача 1.1).** Типы
  `ValidationReport`, `Stratum`, `MetricSummary`, `CalibrationEntry`, `ClvEntry`,
  `RoiEntry`, `CoverageEntry`, `SensitivityReport` + `LookbackSensitivityEntry` /
  `OffsetSensitivityEntry`, `SizingMetrics`, `StressEntry`, `RefusalReason`,
  `PolicyCertificate`, `ValidationDecision`, а также конфигурация и вход отчёта.
  Инварианты: непустые обязательные поля, `schema_version=validate-report-v1`,
  `input.timezone=Europe/London`, согласованность решения (`GRANTED` ↔ сертификат без
  причин отказа, `REFUSED` ↔ причины без сертификата), границы вероятностей и долей.
- **JSON-адаптер (`validate/adapter/outbound/json/ValidationReportJson.kt`, задача 1.2).**
  Детерминированная сериализация в `validate-report.schema.json`: строки `BigDecimal`
  в plain-нотации, канонический порядок массивов (страта/метод/сезон/параметр/сценарий),
  `note` необязательного поля не пишется как `null`, обратный `decode` для round-trip.
- **Временная база архива (`feed`, задача 1.3).** `ParsedRow.kickoffTimeMissing` и
  `ResolvedFixture.kickoffTimeMissing` пробрасываются из `CsvFeedAdapter` через
  `LoadArchive`; пустое `Time` = 23:59 `Europe/London`, дата не переносится, DST
  проверен на летней и зимней датах; `ValidationInput.missingTimeFixtures` выходит в
  `input.missing_time_fixtures`.
- **CLV-пригодность по рынку (`feed`, задача 1.4).** `clvEligible` выставляется только
  котировкам рынка с полным набором Pinnacle closing (по `Market.selections` в
  `shared/Model.kt`), а не всем котировкам матча; `OU_2_5` без Pinnacle остаётся вне
  CLV. `BuildCoverageReport` считает `clvEligibleShare` по рынку строки.
- **Снятие маржи (`validate/domain/MarginRemoval.kt`, задача 2.1).** proportional
  `q_i/Σq`; Shin по формуле `ADR-0024`, бисекция до `1e-12`, проверка `Σp=1`,
  вероятности в `(0,1]`; неполный набор, underround и невалидный корень → `null`
  (нет эталона), а не суррогат.
- **CLV (`validate/domain/ClvCalculator.kt`, задача 2.2).** `clv = odds_taken × p_fair − 1`
  отдельно Shin и proportional; среднее равновесное по ставкам; ставки без полного
  эталона исключаются (среднее `null`, не 0); расхождение знака агрегатов выставляется
  флагом `signMismatch` для отказа вывода.
- **Тесты:** `ValidationModelsTest`, `ValidationReportJsonTest` (round-trip,
  детерминизм, сверка обязательных полей со схемой, десятичные строки),
  `MarginRemovalTest` (известные векторы, `Σp=1`, отказы), `ClvCalculatorTest`
  (эталон/без эталона, равновесное среднее, расхождение знака), обновлены
  `CsvFeedAdapterTest` и `CoverageReportTest`.

## Отложили

- Оставшиеся 15 задач `add-validate` (3.1–8.2): `ClusterBootstrap`, `Strata`/Holm,
  `Calibration`, чувствительность lookback/offset, PIT результата, сборка отчёта,
  gate M1/`PolicyCertificate`, сайзинг/стресс, закрытие среза.
- Хвост `add-accounts` (7 задач `CAP-CONTROL`) — не выбран.
- Live-допуск и реальные деньги — после Gate M1; открытые `Q-0005`, `Q-0014`, `Q-0022`,
  `Q-0024`, `Q-0038`, `Q-0039` не блокируют текущий срез.

## Следующий шаг

Сессия 15: задачи 3.1–4.3 `add-validate` — статистика и калибровка (кластерный
bootstrap по событиям, страты и Holm, log-loss против Pinnacle baseline), затем
чувствительность lookback/offset и признак `LEAK_SUSPECTED` с учётом
`kickoff_time_missing`.

## Проверки

`mvn verify` — BUILD SUCCESS (84 unit-теста, включая Testcontainers Postgres и
`ModularityTest`; `ReplaySmokeIT` 1/1). `mvn test` по новым тестам —
`ValidationModelsTest` 6, `ValidationReportJsonTest` 2, `MarginRemovalTest` 5,
`ClvCalculatorTest` 5, `CsvFeedAdapterTest` 4, `CoverageReportTest` 3 — 0 ошибок.
`openspec validate add-validate --strict` и `openspec validate --specs --strict` —
зелёные. Ветка `main`.

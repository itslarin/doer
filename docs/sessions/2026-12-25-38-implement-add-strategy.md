---
id: SESSION-2026-12-25-38
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-strategy, ADR-0030, REQ-STRATEGY-001..007, Q-0043, J-01, J-07, REQ-FEED-005]
---

# 2026-12-25 · 38 — реализация `add-strategy`

**Цель сессии:** реализовать change `add-strategy` по `tasks.md` — типы фич и
параметров, `BaselineStrategyConfigJson`, `ArchiveFeatureSource`, `BaselineStrategy`,
интеграцию replay/validation и операционный слой архивного прогона;
синхронизировать основную спеку `strategy`, обновить `STATE.md`.
**Exit:** `mvn verify` и `openspec validate add-strategy --strict` /
`--specs --strict` зелёные; задачи 2.1–6.2 отмечены; `STATE.md`/сессия/коммит
обновлены; change готов к архивации.

## Решили

- **Контракт стратегии и конфигурации.** В `strategy` добавлены `TeamFeatures`,
  `FixtureFeatures`, `FeatureSource`, `BaselineStrategyParams` (все параметры
  обязательны, диапазоны проверяются, дефолтов нет — `Q-0043`),
  `BaselineStrategyConfig`, `BaselineStrategyConfigJson` (`strategy-config-v1`,
  строгий encode/decode, поля признака доказательности в схеме нет).
- **PIT-фичи (`ArchiveFeatureSource`).** Размещён в root `feed` (а не `strategy`),
  чтобы не создать цикл `feed ↔ strategy` и не нарушить Modulith: берёт событие/
  команды из `CatalogRegistry`, результаты — только через
  `history.result(other, asOf, settlementOffsetHours)` при
  `kickoff(other) < kickoff(current)`; Elo (initial/K/home advantage), форма
  (окно, доля очков), дни отдыха; детерминизм, нет истории/идентичности → `null`.
- **Baseline-стратегия (`BaselineStrategy`).** `baseline-elo-form`: вероятности
  `pHome/pDraw/pAway` (сумма 1, (0,1)), полный набор 1X2 котировок выбранного
  `BookmakerId` на `asOf`, выбор максимума `edge = fairProb * odds − 1`,
  `minEdge`, `null` без полного рынка/фич/края; только одиночная 1X2;
  `producesEvidence=true` (свойство реализации), `StubStrategy=false`.
- **Интеграция.** `ReplayRunner`/`RunValidation` используют тот же `StrategyPort`;
  тесты подтверждают `ReplayReport.strategy`, `ValidationReport.input.strategyVersion`,
  `producesEvidence` и отсутствие `NOT_EVIDENCE` у baseline; существующие тесты
  заглушки остаются зелёными.
- **Операционный слой.** Отдельный `archive`-модуль не вводился (импорт внутренних
  адаптеров нарушил бы границы Modulith): `feed` root — `ArchiveCsvFile`,
  `CatalogSeedResult`, `ArchiveCatalogSeeder` (детерминированные id, идемпотентность,
  снимок `catalog-v1`), `ArchiveFeedSession`, `ArchiveFeatureSource`; `exec` root —
  `PaperVenues`; `ledger` root — `InMemoryLedger`; `validate` root — `ArchiveRunner`/
  `ArchiveRunCli`/`ArchiveRunRequest`/`ArchiveRunResult` (CSV → сидер → `LoadArchive`/
  карантин → coverage → baseline → `ReplayRunner`/`RunValidation`). `pom.xml` фиксирует
  `DoerApplicationKt` как `mainClass`, чтобы CLI не конфликтовал при repackage.
- **Тесты.** `StrategyModelsTest`, `BaselineStrategyConfigJsonTest` (схема,
  round-trip, отказ полей/диапазонов), `ArchiveFeatureSourceTest` (PIT без
  текущего/будущего результата, Elo/форма/отдых, `null`), `BaselineStrategyTest`
  (полный/неполный рынок, выбор края, порог, 1X2, `producesEvidence`),
  `BaselineStrategyIntegrationTest` (replay/validation, версия дескриптора),
  `ArchiveCatalogSeederTest`, `ArchiveRunnerTest` (воспроизводимый прогон,
  `ReplayReport`/`ValidationReport`, карантин/идемпотентность).
- **Документы.** `ADR-0030` — фактическая реализация/размещение по root-API
  модулей/тесты; `design.md` — уточнено размещение операционного слоя;
  основная `openspec/specs/strategy/spec.md` синхронизирована с дельтой
  (`REQ-STRATEGY-001…007`); `STATE.md` — фаза, зрелость, Gate 1, следующая
  сессия 39; глоссарий и `04-capability-map` уточнены.

## Отложили

- Архивирование change `add-strategy` — следующий шаг.
- `Q-0007`/`Q-0019`/`Q-0004` (`CAP-INTAKE`), `Q-0021`, `Q-0015`, `Q-0024`,
  `Q-0014`/`Q-0041`, `Q-0005`, `Q-0008`, `Q-0043` (параметр) — вне среза/параметры;
  полные архивные CSV — внешние данные; live и Gate M1 не меняются.

## Следующий шаг

Сессия 39: архивировать change `add-strategy` (перенос в
`openspec/changes/archive/2026-12-25-add-strategy/`, `openspec validate --specs
--strict`), затем выбрать следующий срез и Gate 1.

## Проверки

- `mvn verify` — 262 unit + 15 IT, 0 failures/errors (включая `ArchiveRunnerTest`,
  `ArchiveCatalogSeederTest`, `BaselineStrategyIntegrationTest`, `ReplaySmokeIT`).
- `openspec validate add-strategy --strict` — valid.
- `openspec validate --specs --strict` — 10 passed, 0 failed (`strategy` добавлена).
- `BaselineStrategyConfigJsonTest` — детерминизм, round-trip, сверка со схемой и
  отказ невалидных полей/диапазонов.
- Ветка `main`, коммит при фиксации сессии.

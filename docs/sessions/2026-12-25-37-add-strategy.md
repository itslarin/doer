---
id: SESSION-2026-12-25-37
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-strategy, ADR-0030, REQ-STRATEGY-001..007, Q-0043, J-01, J-07, REQ-FEED-005]
---

# 2026-12-25 · 37 — спецификация `add-strategy` и Gate 1 среза `CAP-STRATEGY`

**Цель сессии:** change `add-strategy` — `ADR-0030`/новая спека `strategy`
(`REQ-STRATEGY-001…007`: контракт и версия, PIT-фичи архива, оценка одиночной
1X2, параметры без дефолта, `producesEvidence`, единый код replay/validation,
границы), машиночитаемые контракты, `design` и `tasks`; довести
`openspec validate add-strategy --strict` до зелёного.
**Exit:** change `add-strategy` с proposal, дельтой `strategy`, design + JSON
schema, tasks; Gate 1 среза пройден; `openspec validate --strict` зелёный;
`STATE.md`/сессия/коммит обновлены.

## Решили

- **`ADR-0030` — контракт `CAP-STRATEGY`.** Зафиксированы:
  - `StrategyPort.assess(fixtureId, quotes, asOf): Assessment?` и
    `StrategyDescriptor(name, version, producesEvidence)` остаются каноническими;
    стратегия не содержит размера/лимитов/ордеров; изменение параметров — новая
    версия;
  - PIT-фичи: `TeamFeatures(elo, form?, restDays?)`, `FixtureFeatures(...)`,
    `FeatureSource.features(fixtureId, asOf): FixtureFeatures?`;
    `ArchiveFeatureSource(history, catalog, settlementOffsetHours)` берёт
    событие/команды из `CatalogRegistry`, результаты — только через
    `history.result(other, asOf, offset)` при `kickoff(other) < kickoff(current)`;
    Elo (старт/K/home advantage), форма (`formWindow`, доля очков), отдых (дни с
    последнего матча); внешние фиды запрещены, нет истории/идентичности — `null`;
  - baseline `baseline-elo-form`: вероятности `pHome/pDraw/pAway` (сумма 1,
    (0,1)), выбор максимума `edge = fairProb * odds − 1` по полному рынку 1X2
    выбранного `quoteBookmaker` на `asOf`; `null` без края/рынка/фич/при
    `edge < minEdge`; только одиночная 1X2;
  - `BaselineStrategyParams` (elo initial/K/home advantage, form window/weight,
    rest days cap/weight, draw probability, min edge, quote bookmaker) — все
    обязательны, без дефолтов (`Q-0043`); `BaselineStrategyConfig` +
    `design/strategy-config.schema.json` (`strategy-config-v1`,
    `additionalProperties: false`, без `produces_evidence`); кодек
    `BaselineStrategyConfigJson` — по задачам;
  - `producesEvidence`: `StubStrategy=false`, `BaselineStrategy=true` (свойство
    реализации, не конфига); при false — пометка «не доказательство» и `GateM1`
    `NOT_EVIDENCE`; при true допуск всё равно решает `GateM1`;
  - единый `StrategyPort` в `ReplayRunner`/`RunValidation`; `ValidationReport.
    input.strategyVersion` = версия дескриптора;
  - операционный слой: новый модуль `archive` — `ArchiveCatalogSeeder` (CSV →
    детерминированный `CatalogRegistry`/`catalog-v1`) и `ArchiveRunner`/
    `ArchiveRunCli` (CSV → сидер → `LoadArchive` + карантин → store → coverage →
    `ReplayRunner`/`RunValidation` с baseline → JSON-отчёты); полные 70 CSV не в
    репозитории, тест на sample-фикстурах.
- **Change `add-strategy` создан.** `proposal.md`; новая спека
  `specs/strategy/spec.md` (`ADDED Requirements`: `REQ-STRATEGY-001…007`,
  19 сценариев); `design.md`; контракт
  `design/strategy-config.schema.json` (разобран как JSON); `tasks.md` — 11
  задач (1/11 — документы/контракты; код не менялся).
- **Gate 1 среза пройден:** спека `L3-implementable`; блокирующих `Q` нет
  (`Q-0007`/`Q-0019`/`Q-0004` — `CAP-INTAKE`; `Q-0021` вне MVP-0; `Q-0015` —
  риск; `Q-0043` — deferred-параметр без дефолта, fail closed; `Q-0042` —
  каталог реализован; `Q-0014`/`Q-0041`/`Q-0024`/`Q-0005`/`Q-0008` — вне
  среза); у каждого требования сценарии и источник; контракты машиночитаемы;
  `openspec validate add-strategy --strict` зелёный.
- **Документы.** `docs/STATE.md` — фаза (активный `add-strategy`, 1/11, Gate 1
  пройден), зрелость (change active, ADR-0030), Gate 1/exit criteria, следующая
  сессия 38; `docs/02-glossary.md` — `Strategy`/`FixtureFeatures`, `Q-0043`;
  `docs/03-domain-model.md` — baseline/PIT-фичи; `docs/04-capability-map.md` —
  срез `CAP-STRATEGY`; `docs/05-nfr.md` — PIT-фичи в `NFR-02`;
  `docs/questions.md` — `Q-0043` со ссылкой на `ADR-0030`, источники.

## Отложили

- Реализацию `add-strategy` (задачи 2.1–6.2) — следующие сессии.
- `Q-0007`/`Q-0019`/`Q-0004` (`CAP-INTAKE`), `Q-0021` (экспрессы), `Q-0015`,
  `Q-0024`, `Q-0014`/`Q-0041`, `Q-0005`, `Q-0008`, `Q-0043` (параметр) — вне
  среза/параметры; live и Gate M1 не меняются (`ADR-0013`).
- Полные архивные CSV — внешние данные; в репо только sample-фикстуры.

## Следующий шаг

Сессия 38: реализация `add-strategy` по `tasks.md` — типы фич/параметров (2.1),
`BaselineStrategyConfigJson` (2.2), `ArchiveFeatureSource` (3.1),
`BaselineStrategy` (3.2–3.3), интеграция replay/validation (4.1), модуль
`archive` (5.1–5.2); `mvn verify` и `openspec validate add-strategy --strict`
зелёные.

## Проверки

- `openspec status --change add-strategy --json` — все 4 артефакта `done`,
  `isPlanningComplete=true`.
- `openspec validate add-strategy --strict` — `Change 'add-strategy' is valid`.
- `openspec validate --specs --strict` — 9 passed, 0 failed (основная спека
  `strategy` создаётся при синхронизации, задача 6.2).
- `design/strategy-config.schema.json` — `ConvertFrom-Json` OK.
- Код не менялся; `mvn verify` не перезапускался. Ветка `main`.

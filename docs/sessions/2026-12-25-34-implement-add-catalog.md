---
id: SESSION-2026-12-25-34
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-catalog, ADR-0029, REQ-CATALOG-001..007, REQ-FEED-006, R-08, Q-0003, Q-0042]
---

# 2026-12-25 · 34 — реализация `add-catalog`

**Цель сессии:** реализовать change `add-catalog` по `tasks.md` — типы каталога и
`TeamId`, `CatalogNormalizer`/`CatalogRegistry`, `CatalogSnapshotJson`,
`CatalogService`, интеграцию `LoadArchive` и замену `ExactMatchCatalog`;
синхронизировать основную спеку `catalog`, обновить `STATE.md`.
**Exit:** `mvn verify` и `openspec validate add-catalog --strict` /
`--specs --strict` зелёные; задачи 2.1–5.2 отмечены; `STATE.md`/сессия/коммит
обновлены; change готов к архивации.

## Решили

- **Модель и реестр (`catalog`, `shared`).** Добавлен `TeamId`; типы `Team`,
  `CatalogEvent`, `CatalogAlias`/`AliasKind`, `VenueMarketMapping` (полная
  биекция исходов), `EventQuery`, `MatchMethod`, `EventCandidate`,
  `EventResolution`, `MarketTypeResolution`, `MatchingConfig`,
  `EventSimilarityScorer`, `CatalogReject`/`CatalogResult` — с инвариантами
  конструкторов. `CatalogNormalizer` — NFC, trim, схлопывание пробелов,
  lowercase ROOT. `CatalogRegistry` — холодная регистрация команд/событий/алиасов/
  venue-рынков: идемпотентность повтора, `TEAM_CONFLICT`/`EVENT_CONFLICT`/
  `ALIAS_CONFLICT`/`MARKET_TYPE_CONFLICT`/`INVALID_MARKET_MAPPING`/`UNKNOWN_TEAM`,
  нормализация, запрет перезаписи конфликта; `snapshot()` — канонический порядок.
- **Снимок `catalog-v1`.** `CatalogSnapshot` + `CatalogSnapshotJson` (encode/decode,
  сортировка массивов и ключей `selection_map`), тест сверки ключей с
  `design/catalog.schema.json`; `CatalogSnapshotJsonTest` — детерминизм и round-trip.
- **Сопоставление (`CatalogService : CatalogApi`).** `resolveEvent`: exact
  (нормализованные лига/дата/канонические имена) → alias (алиасы/канонические имена →
  ids → событие) → fuzzy → probabilistic. `Resolved(fixtureId, method)`,
  `Ambiguous(candidates)` с сортировкой по убыванию оценки и `fixtureId`,
  `NotFound`; `resolveMarketType` — точное отображение или `NotFound`.
  `MatchingConfig` по умолчанию вся `null` (чисел нет, `Q-0042`); без порога/скорера
  шаг не выполняется; оценка скорера вне `[0,1]` — `IllegalArgumentException`;
  разрешение только при единственном кандидате или строгом преимуществе с
  `ambiguityMargin`. `CatalogApi.resolve(...)` оставлен совместимым convenience
  (id только при `Resolved`).
- **Интеграция `CAP-FEED`.** `LoadArchive` вызывает `resolveEvent(EventQuery(...))`;
  `Resolved` → `fixtureId`; `Ambiguous`/`NotFound` → карантин
  `IDENTITY_UNRESOLVED` (detail с причиной/числом кандидатов), FEED не подставляет
  свой резолв; каталог при резолве не мутирует. `ExactMatchCatalog` удалён;
  `CatalogApiTest`, `FeedTestSupport`, `ReplaySmokeIT` и тесты feed переведены на
  `CatalogRegistry` + `CatalogService` (helper `FeedTestSupport.registerFixture`).
- **Тесты.** `CatalogModelsTest` (инварианты), `CatalogRegistryTest` (конфликты/
  идемпотентность/алиасы/рынки), `CatalogServiceTest` (exact/alias/fuzzy/
  probabilistic/ambiguity/fail-closed/рынок), `CatalogSnapshotJsonTest` (JSON и
  схема), `CatalogBoundaryTest` (`Ambiguous`/`NotFound` → карантин, справочник не
  меняется), обновлён `CatalogApiTest`.
- **Документы.** `ADR-0029` — фактическая реализация/тесты/синхронизация;
  `design.md` — уточнён строгий `top > second` при `ambiguityMargin`;
  основная `openspec/specs/catalog/spec.md` создана из дельты (`REQ-CATALOG-001…007`);
  `docs/STATE.md` — фаза (`add-catalog` реализован, 11/11, change активен до
  архивации), зрелость, Gate 1/exit criteria, следующая сессия 35; глоссарий и
  `04-capability-map` уточняют `CatalogRegistry`/`CatalogService`.

## Отложили

- Архивирование change `add-catalog` — следующий шаг (после проверки коммита).
- `Q-0004`/`Q-0007`/`Q-0019` (`CAP-INTAKE`), `Q-0015`, `Q-0024`, `Q-0014`/`Q-0041`,
  `Q-0005`, `Q-0008`, `Q-0042` (параметр) — вне среза/параметры; числовые пороги
  и конкретный скорер в production не задаются; live и Gate M1 не меняются.

## Следующий шаг

Сессия 35: архивировать change `add-catalog` (перенос в
`openspec/changes/archive/2026-12-25-add-catalog/`, проверка
`openspec validate --specs --strict`), затем выбрать следующий срез и Gate 1.

## Проверки

- `mvn verify` — 242 unit + 15 IT, 0 failures/errors
  (`AccountConfigStoreIT` 1, `ControlServiceIT` 6, `OrderReservationServiceIT` 2,
  `ReplaySmokeIT` 1, `TrackRecordStoreIT` 1, `RiskConstitutionStoreIT` 2,
  `StakingPolicyConfigStoreIT` 2).
- `openspec validate add-catalog --strict` — `Change 'add-catalog' is valid`.
- `openspec validate --specs --strict` — 9 passed, 0 failed (`catalog` добавлена).
- `CatalogSnapshotJsonTest` — детерминизм, round-trip и сверка ключей с
  `design/catalog.schema.json`.
- Ветка `main`, коммит при фиксации сессии.

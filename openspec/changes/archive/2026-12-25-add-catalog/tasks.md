# Tasks

## 1. Документы и контракты (Gate 1)
- [x] 1.1 `ADR-0029`; новая спека `catalog` (`REQ-CATALOG-001…007`),
  `design.md`, `design/catalog.schema.json`, `tasks.md`; `openspec validate
  add-catalog --strict` зелёный, JSON-схема разбирается как JSON

## 2. Модель, реестр и снимок
- [x] 2.1 `shared/Model.kt`: `TeamId`; `catalog` — типы `Team`, `CatalogEvent`,
  `CatalogAlias`/`AliasKind`, `VenueMarketMapping`, `EventQuery`, `MatchMethod`,
  `EventCandidate`, `EventResolution`, `MarketTypeResolution`, `MatchingConfig`,
  `CatalogReject`/`CatalogResult`; тесты инвариантов (непустые id, биекция
  исходов, полный `market.selections`)
- [x] 2.2 `CatalogNormalizer` (NFC, trim, схлопывание пробелов, lowercase ROOT);
  `CatalogRegistry` с холодной регистрацией команд/событий/алиасов/рынков,
  идемпотентностью, `ALIAS_CONFLICT`/`EVENT_CONFLICT`/`INVALID_MARKET_MAPPING`/
  `UNKNOWN_TEAM` и нормализацией; юнит-тесты контракта реестра
- [x] 2.3 `CatalogSnapshot` (`catalog-v1`) + `CatalogSnapshotJson`
  (`encode`/`decode`), канонический порядок массивов, round-trip; тест
  `CatalogSnapshotJsonTest` — детерминизм и сверка ключей с
  `design/catalog.schema.json` (`additionalProperties: false`, `required`, `$defs`)

## 3. Сопоставление и карантин
- [x] 3.1 `CatalogService : CatalogApi`: точный шаг и шаг алиасов (нормализованные
  лига/дата/команды, канонические имена и алиасы), типизированный результат
  `Resolved`/`Ambiguous`/`NotFound`, детерминированный порядок кандидатов;
  юнит-тесты `REQ-CATALOG-001`/`002`/`004`
- [x] 3.2 Fuzzy и вероятностный шаги: `EventSimilarityScorer`, `MatchingConfig`
  (пороги и `ambiguityMargin`, значения по умолчанию отсутствуют), fail closed без
  порога/скорера, `Ambiguous` при равенстве/близости кандидатов, ошибка при
  оценке вне `[0,1]`; юнит-тесты `REQ-CATALOG-004`/`005`/`006` с явно заданными
  порогами и скорером
- [x] 3.3 `resolveMarketType`: отображение `(VenueId, venueMarketType)` на
  канонический `Market` и `selectionMap`, `NotFound` для неизвестного/отклонённого
  отображения; юнит-тесты `REQ-CATALOG-003`; тест конфликта/неполного отображения

## 4. Интеграция CAP-FEED
- [x] 4.1 `LoadArchive` использует `CatalogApi.resolveEvent`: `Resolved` →
  `fixtureId`; `Ambiguous`/`NotFound` → карантин `IDENTITY_UNRESOLVED` без
  собственного сопоставления FEED; каталог при резолве не меняется; тесты
  `REQ-CATALOG-007`
- [x] 4.2 Заменить `ExactMatchCatalog` на `CatalogRegistry` + `CatalogService` в
  `CatalogApiTest`/`FeedTestSupport`/`ReplaySmokeIT`; тесты зелёные, `ReplaySmokeIT`
  по-прежнему проходит на Postgres

## 5. Проверки и закрытие
- [x] 5.1 `mvn verify` зелёный (unit + Testcontainers IT), `openspec validate
  add-catalog --strict` и `openspec validate --specs --strict` зелёные; сверить
  сценарии дельты `catalog` с тестами
- [x] 5.2 Синхронизировать основную спеку `catalog` с дельтой (новая
  capability), обновить глоссарий (`TeamId`, `Event`, алиасы), домен,
  `04-capability-map`, `05-nfr` при необходимости, `STATE.md` (зрелость
  `catalog` — `L3-implementable`, Gate 1, следующие сессии), сессию; коммит `spec:`

## Workflow follow-up

- Архивировать change `add-catalog` после реализации и синхронизации основной
  спеки.
- Проверить архивную копию (дельта, design, schema, tasks) и зелёный `openspec
  validate --specs --strict`.

---
id: ARCH
status: draft
maturity: L1-outlined
updated: 2027-01-02
sources: [SCOPE, CAPMAP, DOMAIN, ADR-0014, ADR-0029, ADR-0030, ADR-0040, ADR-0047, ADR-0049, ADR-0050, ADR-0051, ADR-0053, ADR-0055]
open_questions: []
---

# Архитектура кода

Карта модулей (пакетов верхнего уровня `com.example.doer`) и их назначения.
Границы модулей — Spring Modulith (`ModularityTest`: `modules.verify()`),
корневой пакет — `com.example.doer` (`DoerApplication`).

## Конвенция пакетов (ADR-0053)

- Корневой пакет модуля — **только публичный API**: порты, модели/DTO, события,
  публичные use-case-фасады, фабрики и кодек-фасады контрактов.
- Реализация — в `internal`: `internal/domain`, `internal/application`,
  `internal/adapter/inbound|outbound/...`, `internal/configuration`.
- Спортивный слой — подпакет `<module>.<sport>` с `@NamedInterface("<sport>")`,
  в котором только API; реализация — `<module>.<sport>.internal`.
- Межмодульные зависимости — только на корень модуля или на named interface.

## Модули

| Пакет | Capability | Назначение | API и internal |
|---|---|---|---|
| `shared` | — (OPEN, общий словарь) | Идентификаторы, `Money`, перечисления, снимки, события учёта, `ClockPort`/`ReplayClock`, `MarketKey`, `AccountStatus`; спортивные словари: `shared.soccer` (`Market`, `Quote`, `MatchResult`, `toMarketKey`) и `shared.basketball` (`BasketballMarketKey`, `BasketballResult`, `BasketballSettlement`, `BasketballQuote`). Бинов, адаптеров и use case нет. | `shared` (OPEN) — единственный модуль без `internal`. |
| `catalog` | `CAP-CATALOG` | Канонический справочник золотых записей (виды спорта, лиги, команды, игроки): алиасы, `VenueMarketMapping`, нормализация и разрешение сущностей справочника, JSON-снимок; `catalog.basketball` — каталог NBA. По `ADR-0055` события относятся к `CAP-EVENTS`: в текущем коде событийные классы (`CatalogEvent`, резолв событий) ещё находятся в `catalog` и выделяются в модуль `events` (`CAP-EVENTS`, план). | API: `CatalogApi`, `catalogApi(...)`, `CatalogModels`, `CatalogNormalizer`, `CatalogRegistry`, `CatalogSnapshot`, `catalog.basketball`. Internal: `internal/application/CatalogService`, `internal/adapter/outbound/json/CatalogSnapshotJson`. |
| `feed` | `CAP-FEED` | Общие механизмы приёма рыночных данных: `PricePort`, `MarketLinePort` (PIT), `QuarantineSink`, HTTP-контроллер линий; `feed.soccer` — архив Odds-API.io/футбольный CSV/Parquet, `FeedStore`/`HistoryPort`/`ReplayReport`, coverage, PIT-фичи и `ReplayRunner`; `feed.basketball` — адаптер архива Odds-API.io (NBA), coverage и `BasketballFeedFeatureSource`. | API: `MarketLinePort`, `PricePort`, `QuarantineSink`; `feed.soccer`: `ArchiveCsvFile`/`CatalogSeedResult`, `ArchiveFeedSession`, `CoverageReport`, `CoverageReportJson`, `ReplayReport`; `feed.basketball`: `BasketballArchiveLoader`, `BasketballCoverageReport`, `BasketballCoverageReportJson`, `BasketballFeedFeatureSource`, `BasketballFeedModels`. Internal: `internal/adapter/inbound/web`, `feed.soccer.internal.{application,domain,adapter,configuration}`, `feed.basketball.internal.adapter.outbound.json`. |
| `strategy` | `CAP-STRATEGY` | Общие контракты оценки: `StrategyPort`, `StrategyDescriptor`, `StrategyJson`; `strategy.soccer` — `baseline-elo-form`, `totals-poisson-ou25`, PIT-фичи, конфиги, заглушка; `strategy.basketball` — порт, конфиги, PIT-фичи, консенсусная цена и `basketball-totals-pace-ou`. | API: `StrategyPort`, `StrategyDescriptor`; `strategy.soccer`: `StrategyModels`, `TotalsStrategyModels`, `StrategyConfigJson`, `SoccerStrategies`; `strategy.basketball`: `BasketballStrategyModels`, `BasketballTotalsFeatures`, `BasketballTotalsStrategyModels`, `BasketballStrategyConfigs`, `BasketballStrategies`. Internal: `internal/StrategyJson`, `strategy.soccer.internal.{application,adapter/outbound/json}`, `strategy.basketball.internal.{domain,application,adapter/outbound/json}`. |
| `staking` | `CAP-STAKING` | Политики сайзинга (`flat`, `fixed-flat`, `lower/upper-fixed-flat`), `StakingPort`, хранение конфигов (JSON + JDBC). | API: `StakingPort`, `StakingModels` (модели/интерфейсы), `StakingPolicyConfigStore`, `StakingPolicyConfigJson`, `defaultStakingPolicyFactory()`. Internal: `internal/domain/*StakingPolicy`, `internal/application/StakingImplementations`, `internal/adapter/outbound/{jdbc,json}`. |
| `risk` | `CAP-RISK` | Единый risk-контроль: `RiskConstitution`, `AccountRiskControl`, `PolicyContract`, порт и JDBC-хранилище конституции. | API: `RiskPort`, `RiskModels`, `RiskConstitutionStore`, `PolicyContract`, `RiskConstitutionJson`, `minimalRiskControl(...)`, `accountRiskControl(...)`. Internal: `internal/application/{AccountRiskControl,MinimalRiskControl}`, `internal/adapter/outbound/{jdbc,json}`. |
| `exec` | `CAP-EXEC` | Исполнение: `VenuePort`, `OrderReservationService` (check-and-reserve), `FeeModel`, бумажная площадка. | API: `VenuePort`, `FeeModel`, `OrderReservationService` (фасад + `ReservationDecision`), `PaperVenues`. Internal: `internal/application/OrderReservationServiceImpl`, `internal/adapter/outbound/paper/PaperVenueAdapter`. |
| `ledger` | `CAP-LEDGER` | Append-only журнал: `LedgerPort`, `LedgerFold`, проекции, `InMemoryLedger`, JDBC-адаптер и кодек событий. | API: `LedgerPort`, `LedgerProjections`, `inMemoryLedger()`. Internal: `internal/domain/LedgerFold`, `internal/adapter/outbound/{jdbc,memory}`. |
| `control` | `CAP-CONTROL` | Управление счётом: останов/старт, классификатор изменения конфигурации, роли/членство, холодное открытие счёта, журнал открытий, JDBC-хранилища. | API: `AccountConfigModels`, `ControlModels`, `ControlPorts`. Internal: `internal/application/ControlService`, `internal/domain`, `internal/adapter/outbound/jdbc`, `internal/configuration/{ControlConfiguration,ControlProperties}`. |
| `report` | `CAP-REPORT` | Отчётность: `AccountReport`, `AccountMetricsCalculator`, `TrackRecordStore`/агрегатор, `AutoResolutionSource`. | API: `AccountReport`, `AccountReportSummary`, `AutoResolutionSource`, `TrackRecordModels`, `TrackRecordStore`. Internal: `internal/application`, `internal/domain`, `internal/adapter/outbound/{jdbc,json}`, `internal/configuration/ReportConfiguration`. |
| `validate` | `CAP-VALIDATE` | Исследовательский слой: `RunValidation`, `RunSensitivity`, `ValidationReportBuilder`, `Strata`, `ClvCalculator`, `Calibration`, `MarginRemoval`, `SizingStress`, `ClusterBootstrap`, JSON-отчёт, каркас гипотез (`ADR-0040`); `validate.soccer` — футбольный архивный раннер/CLI и футбольные правила/адаптеры гипотез; `validate.basketball` — консенсусный CLV, paper-прогон и исследовательский отчёт. | API: `validate.hypothesis.HypothesisCli`; `validate.soccer`: `ArchiveRunCli`, `ArchiveRunner` (+ request/result); `validate.basketball`: `BasketballArchiveRunCli`, `BasketballArchiveRunner` (+ request/result). Internal: `internal/{application,domain,adapter/outbound/json}`, `internal/hypothesis/{domain,application,adapter/outbound/json}`, `soccer.internal.{domain,application,adapter,configuration}`, `basketball.internal.{domain,application,adapter/outbound/json}`. |

## Вид спорта — измерение (ADR-0050, ADR-0051, ADR-0053)

Пакеты верхнего уровня — capability-модули и `shared`; отдельного
верхнеуровневого пакета вида спорта нет. Спортивный слой — подпакет
`<sport>` внутри модуля, который он обслуживает: в нём только публичный API с
`@NamedInterface("<sport>")`, реализация — в `<module>.<sport>.internal`.

Футбол (`ADR-0051`):
- `shared.soccer` — `Market`, `Market.selections`, `Quote`, `MatchResult`,
  `Market.toMarketKey()`, `MarketKey.toSoccerMarket()`;
- `feed.soccer` — API архива (`ArchiveCsvFile`, `CatalogSeedResult`,
  `ArchiveFeedSession`, `CoverageReport`, `CoverageReportJson`, `ReplayReport`);
  реализация — в `feed.soccer.internal` (CSV/Parquet-адаптеры, `FeedStore`,
  `HistoryPort`, `ReplayRunner`, coverage/PIT-фичи, `SourceFile`, конфигурация);
- `strategy.soccer` — API моделей/конфигов и фабрика `SoccerStrategies`;
  реализации `BaselineStrategy`, `TotalsPoissonStrategy`, `StubStrategy` и
  кодeки — в `strategy.soccer.internal`;
- `validate.soccer` — API `ArchiveRunner`/`ArchiveRunCli`; правила, источники и
  `ParquetLineMatchSource` — в `validate.soccer.internal`.

Баскетбол (`ADR-0050`):
- `shared.basketball` — `Period`, `BasketballMarketType`,
  `BasketballMarketKey`, `BasketballResult`, `BasketballSettlement`,
  `BasketballQuote`;
- `catalog.basketball` — каталог NBA и идентичность;
- `feed.basketball` — API архива/coverage/feature-source; кодек — в
  `feed.basketball.internal.adapter.outbound.json`;
- `strategy.basketball` — API порта/моделей/конфигов и фабрика
  `BasketballStrategies`; реализации и кодeки — в `strategy.basketball.internal`;
- `validate.basketball` — API `BasketballArchiveRunner`/`BasketballArchiveRunCli`;
  CLV, replay, отчёт и JSON — в `validate.basketball.internal`.

Подпакеты `catalog.basketball`, `feed.basketball`, `strategy.basketball`,
`validate.basketball` помечены `@NamedInterface("basketball")`, а
`feed.soccer`, `strategy.soccer`, `validate.soccer` —
`@NamedInterface("soccer")` (`package-info.java`): это явный межмодульный API
спортивных слоёв. `BasketballFeedFeatureSource` и `ArchiveFeatureSource`
лежат в соответствующих `feed.<sport>.internal`: `feed` уже зависит от
`strategy`, обратная зависимость создала бы цикл модулей. Корневые порты
`PricePort`/`StrategyPort` и часть `validate`/`report` пока используют
`shared.soccer.Quote`/`Market`; генерализация этих контрактов — `Q-0060`
(deferred).

## Соответствие capability ↔ пакет

- Один пакет на capability: `CAP-CATALOG`, `CAP-FEED`, `CAP-STRATEGY`,
  `CAP-STAKING`, `CAP-RISK`, `CAP-EXEC`, `CAP-LEDGER`, `CAP-CONTROL`,
  `CAP-REPORT`, `CAP-VALIDATE`.
- Баскетбольные требования влиты в общие capability (`ADR-0050`):
  `CAP-CATALOG` (`REQ-CATALOG-008..009`), `CAP-FEED` (`REQ-FEED-013..015`),
  `CAP-STRATEGY` (`REQ-STRATEGY-013..017`), `CAP-LEDGER` (`REQ-LEDGER-009`),
  `CAP-VALIDATE` (`REQ-VALIDATE-015..017`); бывшие `CAP-BASKETBALL*` —
  `deprecated`.
- Футбольный спортивный слой (`ADR-0051`) — подпакеты `shared.soccer`,
  `feed.soccer`, `strategy.soccer`, `validate.soccer` общих capability;
  отдельных футбольных capability нет (требования `CAP-CATALOG`/`CAP-FEED`/
  `CAP-STRATEGY`/`CAP-VALIDATE`/`CAP-LEDGER` остаются общими).
- `CAP-INTAKE`, `CAP-DETECT` — в карте capability, но пакетов и реализации нет.
- `CAP-EVENTS` (`events`, `ADR-0055`) — в карте capability, пакета и реализации
  пока нет: событийный код временно остаётся в `catalog` до отдельного change.
- `validate.hypothesis` — исследовательский слой оценки гипотез
  (`ADR-0040`, `ADR-0042`, `ADR-0044`), отдельной capability не имеет и
  относится к `CAP-VALIDATE`; реализация — в `validate.internal.hypothesis`,
  публичный CLI — `validate.hypothesis.HypothesisCli`.
- `shared` не соответствует capability: общий словарь и чистые правила видов
  спорта (`shared.soccer`, `shared.basketball`).
- Корни модулей `feed`/`strategy`/`validate` — общие механизмы; конкретный
  вид спорта — только в `*.soccer`/`*.basketball` (`ADR-0051`).

## Правила

- `shared` — единственный модуль `OPEN` (`shared/package-info.java`):
  доступен всем, но в нём запрещены `@Service`/`@Component`/`@Repository`,
  use cases, адаптеры и зависимости на другие модули (ArchUnit-проверка —
  `ModularityTest`). Спортивные подпакеты `shared.<sport>` — только чистые
  типы и stateless-функции.
- Межмодульные типы спортивного слоя находятся в подпакете с
  `@NamedInterface("<sport>")`; реализации спортивного слоя — в
  `<module>.<sport>.internal`, а не в самом named-interface пакете.
- `..domain..` и `..internal.domain..` не зависят от Spring, адаптеров и
  `jakarta.persistence` (`ModularityTest`).
- Идентификаторы не генерируются БД (`ADR-0016`, `ModularityTest`).
- Корни модулей содержат только API; реализации — в `internal`
  (`ADR-0053`).

## Где реализовано/обеспечено

- `src/main/kotlin/com/example/doer/<модуль>/` — публичный API модулей.
- `src/main/kotlin/com/example/doer/<модуль>/internal/` — реализация модулей.
- `src/main/kotlin/com/example/doer/<модуль>/<sport>/` и
  `.../<sport>/internal/` — API и реализация спортивных слоёв.
- `src/test/kotlin/com/example/doer/ModularityTest.kt` — проверка границ
  модулей и правил ArchUnit.
- `docs/04-capability-map.md` — владение и статусы capability.
- `docs/adr/ADR-0053-module-api-internal-packages.md` — решение о конвенции пакетов.

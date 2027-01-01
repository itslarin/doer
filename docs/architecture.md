---
id: ARCH
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [SCOPE, CAPMAP, DOMAIN, ADR-0014, ADR-0029, ADR-0030, ADR-0040, ADR-0047, ADR-0049, ADR-0050]
open_questions: []
---

# Архитектура кода

Карта модулей (пакетов верхнего уровня `com.example.doer`) и их назначения.
Границы модулей — Spring Modulith (`ModularityTest`: `modules.verify()`),
корневой пакет — `com.example.doer` (`DoerApplication`).

## Модули

| Пакет | Capability | Назначение | Слои в пакете |
|---|---|---|---|
| `shared` | — (OPEN, общий словарь) | Идентификаторы, `Money`, перечисления, снимки, события учёта, `ClockPort`/`ReplayClock`, `MarketKey`, `AccountStatus`; `shared.basketball` — чистые спортивные типы, ключи и правила (`BasketballSettlement`, `BasketballQuote`). Бинов, адаптеров и use case нет. | плоско, `basketball` |
| `catalog` | `CAP-CATALOG` | Канонический справочник: команды/события (`Team`, `CatalogEvent`), алиасы, `VenueMarketMapping`, нормализация и матчинг, `CatalogService`/`CatalogRegistry`, JSON-снимок; `catalog.basketball` — типы/ключ и каталог NBA. | `adapter/outbound/json`, `basketball` |
| `feed` | `CAP-FEED` | Приём рыночных данных: `PricePort`, `MarketLinePort` (PIT), `HistoryPort`, `FeedStore`, карантин, покрытие; адаптеры CSV/Parquet, replay-runner, HTTP-контроллер линий, сидинг каталога из архива, PIT-фичи для стратегий; `feed.basketball` — адаптер архива Odds-API.io, coverage и `BasketballFeedFeatureSource`. | `application`, `domain`, `adapter/inbound/*`, `adapter/outbound/*`, `basketball` |
| `strategy` | `CAP-STRATEGY` | Порт и модели оценки: `StrategyPort`, `Assessment`, конфиги стратегий (JSON), `baseline-elo-form`, `totals-poisson-ou25`, заглушка; `strategy.basketball` — порт, конфиги, PIT-фичи, консенсусная цена и `basketball-totals-pace-ou`. | плоско, `basketball` |
| `staking` | `CAP-STAKING` | Политики сайзинга (`flat`, `fixed-flat`, `lower/upper-fixed-flat`), `StakingPort`, хранение конфигов (JSON + JDBC). | `adapter/outbound/jdbc` |
| `risk` | `CAP-RISK` | Единый risk-гейт: `RiskConstitution`, `AccountRiskGate`, `AccountAdmissionService`, `PolicyContract`, порт и JDBC-хранилище конституции. | `adapter/outbound/jdbc` |
| `exec` | `CAP-EXEC` | Исполнение: `VenuePort`, `OrderReservationService` (check-and-reserve), `FeeModel`, бумажная площадка `PaperVenueAdapter`. | `adapter/outbound/paper` |
| `ledger` | `CAP-LEDGER` | Append-only журнал: `LedgerPort`, `LedgerFold`, проекции, `InMemoryLedger`, JDBC-адаптер и кодек событий. | `domain`, `adapter/outbound/jdbc` |
| `control` | `CAP-CONTROL` | Управление счётом: останов/старт, классификатор изменения конфигурации, роли/членство, холодное открытие счёта, журнал открытий, JDBC-хранилища. | `application`, `domain`, `adapter/outbound/jdbc` |
| `report` | `CAP-REPORT` | Отчётность: `AccountReport`, `AccountMetricsCalculator`, `TrackRecordStore`/агрегатор, `AutoResolutionSource`, `M1Criteria` (исследовательская метрика). | `application`, `domain`, `adapter/outbound/*` |
| `validate` | `CAP-VALIDATE` | Исследовательский слой: replay-валидация архива, CLV, снятие маржи, калибровка, bootstrap, `GateM1`, sizing stress; вложенный `hypothesis` — оценка гипотез (`ADR-0040`); `validate.basketball` — консенсусный CLV, paper-прогон и отчёт `MVP-0b`. | `application`, `domain`, `adapter/outbound/json`, `hypothesis/*`, `basketball` |

## Вид спорта — измерение (ADR-0050)

Пакеты верхнего уровня — capability-модули и `shared`; отдельного
верхнеуровневого пакета вида спорта нет. Спортивный слой — подпакет
`basketball` внутри модуля, который он обслуживает:

- `shared.basketball` — чистые типы, ключи и правила вида спорта
  (`Period`, `BasketballMarketType`, `BasketballMarketKey`, `BasketballResult`,
  `BasketballSettlement`, `BasketballQuote`);
- `catalog.basketball` — каталог NBA и идентичность;
- `feed.basketball` — архив Odds-API.io, coverage и `BasketballFeedFeatureSource`;
- `strategy.basketball` — порт, конфиги, фичи и стратегии;
- `validate.basketball` — консенсусный CLV, replay, отчёт и CLI.

Подпакеты `catalog.basketball`, `feed.basketball`, `strategy.basketball`,
`validate.basketball` помечены `@NamedInterface("basketball")`
(`package-info.java`) — это явный межмодульный API спортивного слоя.
`BasketballFeedFeatureSource` лежит в `feed.basketball`, как
`ArchiveFeatureSource` футбола: `feed` уже зависит от `strategy`, обратная
зависимость создала бы цикл модулей.

## Соответствие capability ↔ пакет

- Один пакет на capability: `CAP-CATALOG`, `CAP-FEED`, `CAP-STRATEGY`,
  `CAP-STAKING`, `CAP-RISK`, `CAP-EXEC`, `CAP-LEDGER`, `CAP-CONTROL`,
  `CAP-REPORT`, `CAP-VALIDATE`.
- Баскетбольные требования влиты в общие capability (`ADR-0050`):
  `CAP-CATALOG` (`REQ-CATALOG-008..009`), `CAP-FEED` (`REQ-FEED-013..015`),
  `CAP-STRATEGY` (`REQ-STRATEGY-013..017`), `CAP-LEDGER` (`REQ-LEDGER-009`),
  `CAP-VALIDATE` (`REQ-VALIDATE-015..017`); бывшие `CAP-BASKETBALL*` —
  `deprecated`.
- `CAP-INTAKE`, `CAP-DETECT` — в карте capability, но пакетов и реализации нет.
- `validate.hypothesis` — исследовательский слой оценки гипотез
  (`ADR-0040`, `ADR-0042`, `ADR-0044`), отдельной capability не имеет и
  относится к `CAP-VALIDATE`.
- `shared` не соответствует capability: общий словарь и чистые правила видов
  спорта.

## Правила

- `shared` — единственный модуль `OPEN` (`shared/package-info.java`):
  доступен всем, но в нём запрещены `@Service`/`@Component`/`@Repository`,
  use cases, адаптеры и зависимости на другие модули (ArchUnit-проверка —
  `ModularityTest`). Спортивные подпакеты `shared.<sport>` — только чистые
  типы и stateless-функции.
- Межмодульные типы спортивного слоя находятся в подпакете с
  `@NamedInterface("basketball")`; корневые API модулей не расширяются
  спортивными классами.
- `..domain..` не зависит от Spring, адаптеров и `jakarta.persistence`
  (`ModularityTest`).
- Идентификаторы не генерируются БД (`ADR-0016`, `ModularityTest`).
- Слои подпакетов (`domain` / `application` / `adapter`) используются не во
  всех модулях единообразно — текущее состояние зафиксировано в таблице;
  выравнивание слоёв — отдельное решение.

## Где реализовано/обеспечено

- `src/main/kotlin/com/example/doer/<модуль>/` — код модулей.
- `src/test/kotlin/com/example/doer/ModularityTest.kt` — проверка границ
  модулей и правил ArchUnit.
- `docs/04-capability-map.md` — владение и статусы capability.

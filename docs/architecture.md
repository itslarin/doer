---
id: ARCH
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [SCOPE, CAPMAP, DOMAIN, ADR-0014, ADR-0029, ADR-0030, ADR-0040, ADR-0047, ADR-0049]
open_questions: []
---

# Архитектура кода

Карта модулей (пакетов верхнего уровня `com.example.doer`) и их назначения.
Границы модулей — Spring Modulith (`ModularityTest`: `modules.verify()`),
корневой пакет — `com.example.doer` (`DoerApplication`).

## Модули

| Пакет | Capability | Назначение | Слои в пакете |
|---|---|---|---|
| `shared` | — (OPEN, общий словарь) | Идентификаторы, `Money`, перечисления, снимки, события учёта, `ClockPort`/`ReplayClock`, `MarketKey`, `AccountStatus`. Логики, бинов и адаптеров нет. | плоско |
| `catalog` | `CAP-CATALOG` | Канонический справочник: команды/события (`Team`, `CatalogEvent`), алиасы, `VenueMarketMapping`, нормализация и матчинг, `CatalogService`/`CatalogRegistry`, JSON-снимок. | `adapter/outbound/json` |
| `feed` | `CAP-FEED` | Приём рыночных данных: `PricePort`, `MarketLinePort` (PIT), `HistoryPort`, `FeedStore`, карантин, покрытие; адаптеры CSV/Parquet, replay-runner, HTTP-контроллер линий, сидинг каталога из архива, PIT-фичи для стратегий. | `application`, `domain`, `adapter/inbound/*`, `adapter/outbound/*` |
| `strategy` | `CAP-STRATEGY` | Порт и модели оценки: `StrategyPort`, `Assessment`, конфиги стратегий (JSON), `baseline-elo-form`, `totals-poisson-ou25`, заглушка. | плоско |
| `staking` | `CAP-STAKING` | Политики сайзинга (`flat`, `fixed-flat`, `lower/upper-fixed-flat`), `StakingPort`, хранение конфигов (JSON + JDBC). | `adapter/outbound/jdbc` |
| `risk` | `CAP-RISK` | Единый risk-гейт: `RiskConstitution`, `AccountRiskGate`, `AccountAdmissionService`, `PolicyContract`, порт и JDBC-хранилище конституции. | `adapter/outbound/jdbc` |
| `exec` | `CAP-EXEC` | Исполнение: `VenuePort`, `OrderReservationService` (check-and-reserve), `FeeModel`, бумажная площадка `PaperVenueAdapter`. | `adapter/outbound/paper` |
| `ledger` | `CAP-LEDGER` | Append-only журнал: `LedgerPort`, `LedgerFold`, проекции, `InMemoryLedger`, JDBC-адаптер и кодек событий. | `domain`, `adapter/outbound/jdbc` |
| `control` | `CAP-CONTROL` | Управление счётом: останов/старт, классификатор изменения конфигурации, роли/членство, холодное открытие счёта, журнал открытий, JDBC-хранилища. | `application`, `domain`, `adapter/outbound/jdbc` |
| `report` | `CAP-REPORT` | Отчётность: `AccountReport`, `AccountMetricsCalculator`, `TrackRecordStore`/агрегатор, `AutoResolutionSource`, `M1Criteria` (исследовательская метрика). | `application`, `domain`, `adapter/outbound/*` |
| `validate` | `CAP-VALIDATE` | Исследовательский слой: replay-валидация архива, CLV, снятие маржи, калибровка, bootstrap, `GateM1`, sizing stress; вложенный `hypothesis` — оценка гипотез (`ADR-0040`). | `application`, `domain`, `adapter/outbound/json`, `hypothesis/*` |
| `basketball` | `CAP-BASKETBALL` + `-FEED` + `-STRATEGY` + `-VALIDATE` | Параллельный срез `MVP-0b` (NBA, FT): доменные типы, свой каталог/feed-загрузчик, стратегия `basketball-totals-pace-ou`, своя валидация. | `catalog`, `domain`, `feed`, `strategy`, `validate` |

## Соответствие capability ↔ пакет

- Один пакет на capability: `CAP-CATALOG`, `CAP-FEED`, `CAP-STRATEGY`,
  `CAP-STAKING`, `CAP-RISK`, `CAP-EXEC`, `CAP-LEDGER`, `CAP-CONTROL`,
  `CAP-REPORT`, `CAP-VALIDATE`.
- `basketball` покрывает четыре capability (`CAP-BASKETBALL`,
  `CAP-BASKETBALL-FEED`, `CAP-BASKETBALL-STRATEGY`, `CAP-BASKETBALL-VALIDATE`)
  как один параллельный срез (`ADR-0047`).
- `CAP-INTAKE`, `CAP-DETECT` — в карте capability, но пакетов и реализации нет.
- `validate.hypothesis` — исследовательский слой оценки гипотез
  (`ADR-0040`, `ADR-0042`, `ADR-0044`), отдельной capability не имеет и
  относится к `CAP-VALIDATE`.
- `shared` не соответствует capability: общий словарь без поведения.

## Правила

- `shared` — единственный модуль `OPEN` (`shared/package-info.java`):
  доступен всем, но в нём запрещены `@Service`/`@Component`/`@Repository` и
  зависимости на `..adapter..`. Сейчас это правило зафиксировано в javadoc;
  как ArchUnit-проверка оно ещё не оформлено.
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

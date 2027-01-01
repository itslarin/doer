---
id: ADR-0051
status: accepted
maturity: L2-specified
updated: 2027-01-01
sources: [ADR-0030, ADR-0041, ADR-0047, ADR-0050, Q-0054]
open_questions: [Q-0054, Q-0055, Q-0060]
---
# ADR-0051: Футбол — спортивный слой `*.football`, общие механизмы в корне модулей

## Контекст
`ADR-0050` ввёл правило: вид спорта — измерение, а не модуль. Баскетбол получил
явные подпакеты `*.basketball`, но футбол — первый вид спорта проекта — остался
«размазан» по корням общих модулей: футбольные типы (`Market` 1X2/OU 2.5,
`MatchResult`, `Quote`) лежали в `shared`, загрузка CSV/Parquet-архива,
PIT-фичи, стратегии `baseline-elo-form`/`totals-poisson-ou25`, архивный
раннер и часть правил гипотез — в корне `feed`/`strategy`/`validate`. Это
двойной стандарт по отношению к `ADR-0050` и смешивает спортивную специфику с
общими механизмами.

Рассматривались варианты:
1. оставить футбол неявным базовым слоем в корне — быстро, но двойной стандарт;
2. перенести все футбольные классы в `*.football` целиком — единообразно, но
   большой рефакторинг L3-спек и общих механизмов;
3. **гибрид (выбран)**: общие механизмы остаются в корне модулей, явно
   футбольные типы/адаптеры/стратегии/правила выносятся в `*.football`.
   Остаточная футбольная форма общих контрактов (`Quote`/`Market` в `PricePort`/
   `StrategyPort`) фиксируется как временная и выносится в будущую генерализацию
   (`Q-0060`).

## Решение
1. **Спортивный слой футбола — подпакеты `*.football`.**
   - `shared.football` — футбольные типы и правила: `Market` (`X1X2`,
     `OU_2_5`), `Market.selections`, `Quote`, `MatchResult`,
     `Market.toMarketKey()`, `MarketKey.toFootballMarket()`. Бинов, адаптеров,
     use case и зависимостей на другие модули нет (как `shared.basketball`).
   - `feed.football` — загрузка архива и его адаптеры: `FeedProperties`,
     `FeedStore`, `HistoryPort`, `ReplayReport`/`BetOutcome`/`ClvSkeleton`,
     `CoverageReport`/`CoverageReportJson`, `ArchiveFeatureSource`,
     `ArchiveTotalsFeatureSource`, `ArchiveFeedSession`, `ArchiveCatalogSeeder`,
     `CsvFeedAdapter` и CSV-схемы, `LoadArchive`/`BuildCoverageReport`,
     `ReplayRunner`, `ParquetMarketLineAdapter`, `MarketLineConfiguration`,
     `SourceFile`/`SchemaVariant`.
   - `strategy.football` — футбольные стратегии и модели: `BaselineStrategy` с
     конфигом и параметрами, `TotalsPoissonStrategy` с конфигом и моделями,
     `StrategyModels` (PIT-фичи, `FeatureSource`, `StrategyConfig`),
     `StubStrategy`, диспетчер `StrategyConfigJson`.
   - `validate.football` — футбольный архивный раннер/CLI (`ArchiveRunner`,
     `ArchiveRunCli`) и футбольные правила/адаптеры гипотез:
     `LineDropObservationRule`, `LineObservationConfiguration`,
     `LineObservationSource`, `ParquetLineMatchSource`,
     `ReplayObservationSource`.
   Подпакеты `feed.football`, `strategy.football`, `validate.football` (как и
   `*.basketball`) объявляются `@NamedInterface("football")` — явный
   межмодульный API; `shared.football` находится в OPEN-модуле `shared`.
   Пакеты `*.football` плоские: спортивный слой одного модуля — одна точка входа.
2. **Общие механизмы остаются в корне.**
   - `feed`: `MarketLinePort` (`LineMarket`/`LineQuery`/`LineHistoryQuery`/
     `MarketLine`/`MarketLineBatchSource`), `PricePort`, `QuarantineSink`
     (контракт карантина), `MarketLineController` (HTTP API).
   - `strategy`: `StrategyPort`, `StrategyDescriptor`, `StrategyJson`.
   - `validate`: `application` (`RunValidation`, `RunSensitivity`,
     `ValidationReportBuilder`), `domain` (`GateM1`, `Strata`, `ClvCalculator`,
     `Calibration`, `MarginRemoval`, `SizingStress`, `ClusterBootstrap`,
     `ValidationModels`), `adapter/outbound/json`, каркас гипотез
     `validate.hypothesis` (`domain`, `application`-интерфейсы,
     `adapter/outbound/json`, `HypothesisCli`).
   - `catalog` — общий справочник; `risk`/`staking`/`exec`/`ledger`/`control`/
     `report` — общий денежно-рисковый контур, не меняются.
3. **Временная зависимость от футбольной формы.** Корневые `PricePort`,
   `StrategyPort` и часть `validate`/`report` пока используют
   `shared.football.Quote`/`Market`; их генерализация под несколько видов спорта
   — отдельное будущее решение (`Q-0060`). Спортивные типы и правила —
   раздельны (как `ADR-0047`/`ADR-0050`).
4. **Поведение и требования не меняются.** Спеки `CAP-FEED`/`CAP-STRATEGY`/
   `CAP-VALIDATE`/`CAP-CATALOG`/`CAP-LEDGER` остаются в силе: перенос кода
   структурный, формат отчётов, `MarketKey`, gate M1/`PolicyCertificate`,
   данные архива и прогоны не меняются. `validate.hypothesis` остаётся общим
   каркасом проверки гипотез (`ADR-0040`), футбольные правила наблюдений
   вынесены в `validate.football`.
5. **Порядок.** ADR → перенос кода и тестов → обновление
   `docs/architecture.md`, `docs/02-glossary.md`, `docs/STATE.md`.
   `ModularityTest` и тесты подтверждают, что границы и поведение сохранены.

## Следствия
- Пакеты верхнего уровня не меняются (11 модулей, `ADR-0050`); внутри модулей
  спортивные слои теперь явные: `*.football` и `*.basketball`.
- `feed.football` — named interface для `validate`; `strategy.football` —
  named interface для `feed` (направление зависимости `feed` → `strategy`
  сохранено, цикла нет); `validate.football` — named interface модуля
  `validate`.
- `docs/architecture.md` фиксирует состав корня и спортивных подпакетов,
  `docs/02-glossary.md` — термин `Sport` с перечнем слоёв.
- `Q-0060` (deferred): когда и как генерализировать футбольно-ориентированные
  корневые контракты (`Quote`/`Market`, `PricePort`, `StrategyPort`,
  `validate.application`) под несколько видов спорта.

## Компромиссы
- Часть общих контрактов всё ещё содержит футбольную форму (`Quote.market:
  Market`, `StrategyPort.assess(... List<Quote>)`); это осознанный
  промежуточный шаг, зафиксированный `Q-0060`, а не скрытая генерализация.
- `feed.football` и `strategy.football` — плоские пакеты без внутренних слоёв
  `domain/application/adapter`; выравнивание слоёв остаётся отдельным решением
  (`docs/architecture.md`, правило о неединообразии слоёв).
- Перенос ~40 файлов и тестов механический; поведение проверяется существующими
  тестами, новых функций не добавляется.

## Открытые вопросы
- `Q-0054` — что генерализовать после первого сквозного прогона `MVP-0b`
  (deferred).
- `Q-0055` — расширение баскетбола на периоды/четвертные линии (deferred).
- `Q-0060` — генерализация футбольно-ориентированных корневых контрактов
  (deferred; новый вопрос).

## Где реализовано/обеспечено
- `src/main/kotlin/com/example/doer/shared/football/` — футбольные типы и
  правила (`FootballModels.kt`).
- `src/main/kotlin/com/example/doer/feed/football/` — архивный feed-слой,
  `package-info.java` с `@NamedInterface("football")`.
- `src/main/kotlin/com/example/doer/strategy/football/` — футбольные стратегии
  и конфиги, `package-info.java` с `@NamedInterface("football")`.
- `src/main/kotlin/com/example/doer/validate/football/` — архивный раннер/CLI и
  футбольные правила/адаптеры гипотез, `package-info.java` с
  `@NamedInterface("football")`.
- Тесты перенесены в `feed/football`, `strategy/football`,
  `validate/football`; `ModularityTest` проверяет границы модулей и `shared`.
- `docs/architecture.md`, `docs/02-glossary.md`, `docs/STATE.md`,
  `docs/questions.md` (`Q-0060`).

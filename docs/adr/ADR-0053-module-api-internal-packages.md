---
id: ADR-0053
status: accepted
maturity: L2-specified
updated: 2027-01-01
sources: [ADR-0014, ADR-0030, ADR-0040, ADR-0050, ADR-0051]
open_questions: []
---
# ADR-0053: Пакеты модулей — API в корне, реализация в `internal`

## Контекст
Spring Modulith выводит модули из прямых подпакетов корневого пакета
`com.example.doer`: типы корневого пакета модуля доступны другим модулям, а
подпакеты по умолчанию считаются внутренними. До этого решения код модулей был
устроен неоднородно: часть реализаций (сервисы, in-memory/paper-адаптеры,
JSON-кодеки, CLI-раннеры) лежала в корне модуля или в спортивных подпакетах
`<module>.<sport>`, открытых через `@NamedInterface`, и де-факто становилась
межмодульным API (`feed` импортировал `ledger.InMemoryLedger`,
`exec.PaperVenues`, `exec.OrderReservationService`; `validate` —
`risk.MinimalRiskControl`, `exec.PaperVenues` и внутренние кодеки).

## Решение
1. **Корневой пакет модуля — только публичный API.** В нём остаются порты,
   модели/DTO, события, публичные use-case-фасады и фабрики, а также публичные
   кодек-фасады контрактов. Всё, что не предназначено другим модулям, находится
   в `internal`.
2. **Внутренняя реализация — в `internal`**:
   `internal/domain`, `internal/application`, `internal/adapter/inbound|outbound/...`,
   `internal/configuration`. Модуль может не иметь всех слоёв, если они пусты.
3. **Вид спорта — измерение модуля.** `<module>.<sport>` содержит только
   публичный API спортивного слоя и помечен `@NamedInterface("<sport>")`;
   реализация — в `<module>.<sport>.internal` (подпакеты named interface не
   открываются по конвенции Spring Modulith). Это распространяется на
   `catalog.basketball`, `feed.basketball`, `feed.soccer`,
   `strategy.basketball`, `strategy.soccer`, `validate.basketball`,
   `validate.soccer`.
4. **Публичные фабрики и фасады** остаются в API, чтобы другие модули не
   зависели от `internal`:
   - `catalog.catalogApi(registry, ...)` — фабрика `CatalogApi`;
   - `exec.OrderReservationService` и `exec.PaperVenues` — тонкие фасады над
     `exec.internal.application` и `exec.internal.adapter.outbound.paper`;
   - `ledger.inMemoryLedger()` — фабрика ledger для paper/replay;
   - `risk.minimalRiskControl(...)`, `risk.accountRiskControl(...)`;
   - `staking.defaultStakingPolicyFactory()`;
   - `strategy.soccer.SoccerStrategies`, `strategy.basketball.BasketballStrategies`;
   - публичные кодек-фасады `risk.RiskConstitutionJson`,
     `staking.StakingPolicyConfigJson`, `feed.soccer.CoverageReportJson`,
     `feed.basketball.BasketballCoverageReportJson`,
     `strategy.soccer.StrategyConfigJson`,
     `strategy.basketball.BasketballStrategyConfigs`.
5. **`validate.hypothesis`** — внутренний исследовательский слой
   (`validate.internal.hypothesis.{domain,application,adapter}`); публичная
   точка входа CLI — `validate.hypothesis.HypothesisCli`.
6. **`shared`** остаётся единственным `OPEN`-модулем без изменения границ.
7. **Межмодульные зависимости** допустимы только к корню модуля или к
   `@NamedInterface`-пакетам. Это проверяется `ModularityTest` (`modules.verify()`)
   и ArchUnit-правилами.

## Последствия
- Реализации, ранее лежавшие в корне или спортивных API-пакетах, перенесены в
  `internal`: сервисы (`CatalogService`, `ControlService`, `OrderReservationServiceImpl`,
  use cases `report`/`validate`), доменные правила, JDBC/JSON/CSV/Parquet/paper/
  memory-адаптеры, конфигурации Spring и конкретные стратегии/политики.
- Публичный API модулей стал уже; чужие модули используют порты, фабрики и
  фасады из корня/API-пакета.
- Спортивные `@NamedInterface` больше не экспортируют адаптеры, кодeки и CLI
  целиком: в них остаются только типы API.
- `docs/architecture.md` обновлён под новую раскладку.

## Где реализовано/обеспечено
- `src/main/kotlin/com/example/doer/<module>/` — публичный API модуля.
- `src/main/kotlin/com/example/doer/<module>/internal/` — реализация модуля.
- `src/main/kotlin/com/example/doer/<module>/<sport>/` — спортивный API
  (`@NamedInterface`), `src/main/kotlin/com/example/doer/<module>/<sport>/internal/` — реализация.
- `src/main/kotlin/com/example/doer/*/package-info.java` — named interfaces
  спортивных API-пакетов и описание `shared`.
- `src/test/kotlin/com/example/doer/ModularityTest.kt` — `modules.verify()` и
  ArchUnit-проверки границ.
- `docs/architecture.md` — карта модулей, слоёв и правил.

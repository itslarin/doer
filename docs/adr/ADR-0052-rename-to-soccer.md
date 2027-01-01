---
id: ADR-0052
status: accepted
maturity: L2-specified
updated: 2027-01-01
sources: [ADR-0047, ADR-0050, ADR-0051, Q-0060]
open_questions: [Q-0060]
---
# ADR-0052: Переименование спортивного слоя football → soccer

## Контекст
`ADR-0050`/`ADR-0051` ввели спортивные подпакеты `<sport>` и словари
`shared.<sport>`. Для первого вида спорта использовался идентификатор
`football`: пакеты `*.football`, `@NamedInterface("football")`, файл
`FootballModels.kt`, функция `toFootballMarket()`, namespace `MarketKey`
`football:*` и англоязычные упоминания в коде/документации. Принято
использовать единый идентификатор вида спорта `soccer` во всех собственных
именах и контрактах.

## Решение
1. Во всех собственных именах кода и документации `football` заменяется на
   `soccer` (регистр сохраняется):
   - пакеты `shared.soccer`, `feed.soccer`, `strategy.soccer`,
     `validate.soccer`; тестовые пакеты `*.soccer`;
   - `@NamedInterface("soccer")` в `feed.soccer`, `strategy.soccer`,
     `validate.soccer`;
   - файл `shared/soccer/SoccerModels.kt`, функция `toSoccerMarket()`;
   - namespace `MarketKey` — `soccer:<family>:<period>[:<params>]`
     (например, `soccer:1x2:ft`, `soccer:ou:ft:2.5`).
2. `MarketKey` с префиксом `football:*` больше не принимается спортивным
   слоем; обратная совместимость ключей не поддерживается (`ADR-0047` п. 10).
   Канонические JSON-схемы и спеки используют `soccer:*`.
3. **Не переименовываются** внешние и сырые артефакты, где `football` —
   часть имени источника или значения данных:
   - сырьё в `data/` (в т.ч. колонка `Football` в Odds-API.io `closing_odds.csv`
     и `events.csv`, README/provenance архивов, `data/hypotheses/` с URL
     источника);
   - внешние имена `football-data.co.uk` и Kaggle-датасета
     `archangel0x01/football-odds-movements-2018-2026` в документации;
   - литерал `Football/NBA/NHL` в сценарной формулировке загрузки сырья
     (`REQ-FEED-013`/deprecated `basketball-feed`) — это фактическое значение
     колонки сырого CSV.
4. **Порядок.** ADR → замена в коде и тестах → замена в документации и
   спеках → проверка `ModularityTest` и всех тестов.

## Следствия
- Имена спортивных слоёв и `MarketKey` единообразно используют `soccer` и
  `basketball`; `Q-0060` (генерализация корневых контрактов) не меняется.
- Старые отчёты/данные вне репозитория с `football:*` в `Stratum.market` не
  совместимы с новым кодом без миграции; в репозитории отчёты прогонов
  используют `Market`-enum и не затронуты, реестр гипотез хранит только
  внешнее имя источника.
- Документация и пути в ADR обновлены под `*.soccer`; исключения перечислены
  в п. 3.

## Открытые вопросы
- `Q-0060` — когда и как генерализировать корневые контракты
  `Quote`/`Market`/`PricePort`/`StrategyPort` (deferred; не зависит от
  переименования).

## Где реализовано/обеспечено
- `src/main/kotlin/com/example/doer/shared/soccer/SoccerModels.kt` — `Market`,
  `Quote`, `MatchResult`, `toMarketKey()`, `toSoccerMarket()` с ключами
  `soccer:*`.
- `src/main/kotlin/com/example/doer/feed/soccer/`,
  `strategy/soccer/`, `validate/soccer/` — спортивные слои и
  `package-info.java` с `@NamedInterface("soccer")`.
- Тесты: `feed/soccer`, `strategy/soccer`, `validate/soccer`; обновлены
  ожидания `soccer:*` в `MarketKeyTest`, `RiskConstitutionContractTest`,
  `LedgerEventCodecTest` и др.
- Спеки `openspec/specs/` и схемы `openspec/schemas/` — namespace `soccer:*`;
  `docs/architecture.md`, `docs/glossary/_index.md`, `docs/STATE.md`.

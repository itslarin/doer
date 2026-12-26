# Design: add-totals-poisson-strategy

## Контекст
См. `proposal.md`, `docs/adr/ADR-0045-totals-poisson-strategy.md` и
`specs/strategy/spec.md`. Baseline `baseline-elo-form` (`ADR-0030`) оценивает
только 1X2 по `FixtureFeatures` (Elo/форма/отдых). В архиве
`data/archive/` есть `FTHG`/`FTAG` и полные PREMATCH/CLOSING котировки
`OU_2_5` (`MARKET_AVG`), `ReplayRunner` уже исполняет и рассчитывает
`OU_2_5` (`OVER`/`UNDER`), но стратегия, PIT-фич голов и выбора стратегии в
CLI/раннере нет. `Q-0048` (числовые гиперпараметры totals) — deferred.

## Goals / Non-Goals
**Goals:**
- Отдельная PIT-модель голов и стратегия `totals-poisson-ou25` для одиночной
  ставки `OU_2_5`, не ломающая baseline 1X2 и его конфиг.
- Явный конфиг без дефолтов и `producesEvidence`; выбор стратегии по имени в
  `ArchiveRunCli`/`ArchiveRunner`.
- Тесты PIT/формулы/конфига/интеграции и первый paper-прогон на архиве без
  изменения Gate M1.

**Non-Goals:**
- bivariate Poisson/Dixon-Coles, сила лиги/рейтинги голов, несколько ставок на
  событие/композиция, live-адаптеры, `PolicyCertificate`, пересмотр Gate M1.
- Заполнение числовых значений `Q-0048` в коде: в paper-прогоне они задаются
  явным конфигом.

## Decisions

### 1. Контракт totals-фич и конфигурации (`strategy`)
Добавляются типы в `strategy`:
```kotlin
data class TeamTotalsFeatures(
    val matches: Int,       // число учтённых матчей в окне, 0..N
    val goalsFor: Int,      // сумма забитых за окно
    val goalsAgainst: Int,  // сумма пропущенных за окно
)
data class TotalsFeatures(
    val fixtureId: FixtureId,
    val asOf: Instant,
    val homeTeamId: TeamId,
    val awayTeamId: TeamId,
    val home: TeamTotalsFeatures,
    val away: TeamTotalsFeatures,
    val leagueAverageGoals: BigDecimal, // средний тотал лиги на матч, > 0
)
fun interface TotalsFeatureSource {
    fun features(fixtureId: FixtureId, asOf: Instant): TotalsFeatures?
}
```
`TotalsPoissonStrategyParams(windowMatches, smoothingMatches, homeFactor,
minEdge, quoteBookmaker)` — все поля обязательны, без дефолтов:
`windowMatches >= 1`, `smoothingMatches > 0`, `homeFactor > 0`,
`minEdge >= 0`, `quoteBookmaker` непустой.

`TotalsPoissonStrategyConfig(schemaVersion = "strategy-config-v1", accountId,
descriptor, params)` — отдельный data class с `descriptor.name =
"totals-poisson-ou25"`, непустой версией, `producesEvidence=true` (свойство
реализации). Вводится общий sealed-интерфейс `StrategyConfig` (`schemaVersion`,
`accountId`, `descriptor`, `quoteBookmaker`), который реализуют и
`BaselineStrategyConfig`, и `TotalsPoissonStrategyConfig`; `ArchiveRunRequest`
принимает `StrategyConfig`.

### 2. JSON-конфигурация
`strategy-config-v1` остаётся общим конвертом (`schema_version`,
`account_id`, `descriptor{name,version}`, `params`); вариант `params`
выбирается по `descriptor.name`. Для baseline схема и
`BaselineStrategyConfigJson` не меняются. Для totals:
- `design/totals-poisson-config.schema.json`: `additionalProperties: false`,
  `descriptor.name` const `totals-poisson-ou25`, обязательные параметры
  `window_matches` (integer >= 1), `smoothing_matches` (positive decimal),
  `home_factor` (positive decimal), `min_edge` (non-negative decimal),
  `quote_bookmaker` (string minLength 1); поля `produces_evidence` нет;
- `TotalsPoissonStrategyConfigJson` — детерминированный encode/decode с
  проверкой ключей и диапазонов;
- `StrategyConfigJson.decode` разбирает `descriptor.name` и делегирует
  baseline/totals-кодеку; неизвестное имя отклоняется до загрузки архива.
  Общий JSON-парсер/рендерер вынесен во внутренний `StrategyJson`, чтобы не
  дублировать реализацию.

### 3. PIT-фичи голов (`ArchiveTotalsFeatureSource` в `feed`)
`ArchiveTotalsFeatureSource(history, catalog, params, settlementOffsetHours)`
реализует `TotalsFeatureSource` и размещается в root `feed` (как и
`ArchiveFeatureSource`, чтобы не создавать цикл `feed ↔ strategy`).

- Текущее событие/команды/лига — из `CatalogRegistry`; нет события/команды/
  `kickoff` — `null`.
- Индекс завершённых матчей строится один раз по `history.seasons()`/
  `fixtures()`; для матча берётся `MatchResult` только со статусом `FINISHED`
  и непустыми `goalsHome`/`goalsAway`; `availableAt = kickoff +
  settlementOffsetHours`; результат запрашивается через
  `history.result(other, availableAt, offset)`.
- PIT-граница: учитываются только матчи с `kickoff(other) <
  kickoff(current)` и `availableAt <= asOf`; результат текущего/будущих
  матчей не попадает даже при позднем `asOf`. Хронологический индекс +
  скользящее состояние по горизонту `Duration(asOf, kickoff(current))`
  (`ADR-0031`) дают ту же математику, что полный пересчёт; при обратном
  порядке запросов состояние сбрасывается и пересчитывается.
- Команда: последние `windowMatches` известных завершённых матчей команды
  (все лиги), хранятся пары `(забито, пропущено)`; фичи — `matches` (размер
  окна), суммы `goalsFor`/`goalsAgainst`. Нет матчей у команды — `0/0/0`.
- Лига: `leagueAverageGoals` = суммарные голы / число известных завершённых
  матчей той же `leagueCode` (по всем доступным сезонам до `asOf` и до
  текущего матча). Нет ни одного известного матча лиги — `null` (fail closed).
- `settlementOffsetHours == null` — fallback без индекса, с той же PIT-
  проверкой через `history.result(..., asOf, null)`.

### 4. Модель и стратегия (`TotalsPoissonStrategy`)
`TotalsPoissonStrategy(features, config)` реализует `StrategyPort`,
`descriptor` из конфига с `producesEvidence=true`; `assess`:
1. `snapshot = features.features(fixtureId, asOf) ?: return null`;
2. `base = leagueAverageGoals / 2`;
   для команды `attack = ((goalsFor + k*base)/(matches + k))/base`,
   `defense = ((goalsAgainst + k*base)/(matches + k))/base`, где `k =
   smoothingMatches`;
3. `λ_home = base * attack_home * defense_away * homeFactor`,
   `λ_away = base * attack_away * defense_home`, `λ_total = λ_home + λ_away`;
4. независимый Poisson: `P(UNDER 2.5) = exp(-λ_total) * (1 + λ_total +
   λ_total²/2)`, `P(OVER 2.5) = 1 − P(UNDER 2.5)`; вероятности в (0,1),
   сумма 1, округление до 12 знаков;
5. из `quotes` берутся только `Market.OU_2_5`, `bookmakerId ==
   quoteBookmaker`, `asOf` не позже `asOf`; для `OVER`/`UNDER` — последняя
   по `(asOf, snapshot.ordinal)`; нужны обе стороны, иначе `null`;
6. для каждого исхода `edge = p * odds − 1`; выбирается ровно один исход с
   максимальным `edge` (при равенстве — по ordinal `OVER`/`UNDER`); если
   максимум `< minEdge` — `null`;
7. `Assessment(fixtureId, selection, fairProb, edge)` без размера/лимитов/
   ордеров; только одиночная ставка `OU_2_5`.

`producesEvidence=true` — свойство реализации, не конфига; допуск по-прежнему
определяет `GateM1`.

### 5. Интеграция с архивным прогоном
- `ArchiveFeedSession.totalsFeatureSource(params, settlementOffsetHours)`
  создаёт `ArchiveTotalsFeatureSource`.
- `ArchiveRunner` выбирает стратегию по типу `StrategyConfig`:
  baseline → `BaselineStrategy`/`ArchiveFeatureSource`; totals →
  `TotalsPoissonStrategy`/`ArchiveTotalsFeatureSource`; `quoteBookmaker`
  берётся из конфига и передаётся в replay.
- `ArchiveRunCli` читает JSON через `StrategyConfigJson.decode` (BOM
  снимается как раньше), пишет `strategy-config.json`/`run-manifest.json`
  без изменения схемы манифеста (`strategy.name/version/config_schema_version`).
- `ReplayRunner`/`RunValidation` не меняются: они уже передают PIT-котировки
  и рассчитывают `OU_2_5` по `result.outcomeOu25`. В архиве нет полного
  Pinnacle closing для `OU_2_5`, поэтому CLV/калибровка по тоталам могут быть
  недоступны; `GateM1` остаётся жёстким и выдаст отказ, а не ослабление.

## Risks / Trade-offs
- Независимый Poisson игнорирует корреляцию голов и низовые счета; для первого
  среза это осознанное упрощение, не доказательство края.
- Использование `MARKET_AVG` как источника котировки и поля `OU_2_5` не
  гарантирует край; модель может быть хуже рынка.
- `leagueAverageGoals` по всем известным матчам лиги чувствителен к ранним
  сезонам; сглаживание `k` уменьшает влияние малого окна команды, но не
  заменяет калибровку.
- Нет Pinnacle closing `OU_2_5` в CSV-архиве → CLV-эталон в текущем срезе
  недоступен; это ограничение данных, а не смягчение Gate M1 (нужен отдельный
  источник или иной эталон).
- Хронологический индекс/скользящее состояние усложняют код; цена — скорость
  на полном архиве при сохранении PIT-семантики.
- Числовые значения `Q-0048` не заданы: без явного конфига стратегия не
  запускается (fail closed).

## Migration Plan
1. `ADR-0045`, proposal, дельта `specs/strategy/spec.md`, `design.md`,
   `design/totals-poisson-config.schema.json`, `tasks.md`;
   `openspec validate add-totals-poisson-strategy --strict`.
2. Типы/конфиг/JSON-кодеки/dispatcher + тесты.
3. `ArchiveTotalsFeatureSource` + тесты PIT/окна/лиги/скользящего состояния.
4. `TotalsPoissonStrategy` + тесты формулы/рынка/края/порога.
5. Интеграция `ArchiveFeedSession`/`ArchiveRunner`/`ArchiveRunCli` + тесты
   runner/CLI totals.
6. `mvn clean verify`, `openspec validate --specs --strict`; первый paper-прогон
   на `data/archive/` с явным конфигом в `data/runs/`; документы/`STATE.md`/
   сессия; синхронизация спеки и архивация change; коммит.

Откат: удалить новые strategy/feed-классы и totals-кодек/схему, вернуть
`BaselineStrategyConfigJson.decode` в CLI и `BaselineStrategyConfig` в
`ArchiveRunRequest`; baseline, денежные модули и БД не затрагиваются.

## Open Questions
- `Q-0048` — числовые гиперпараметры/пороги totals-стратегии: параметры без
  дефолтов, fail closed; не блокирует Gate 1.
- `Q-0049` — в CSV-архиве нет полного Pinnacle closing для `OU_2_5`: CLV/
  калибровка totals недоступны, Gate M1 отказывает; нужен отдельный источник
  или решение по эталону; не блокирует реализацию/exploratory-прогон.
- `Q-0043` — baseline-параметры; `Q-0024`/`Q-0005`/`Q-0008` — live/вне среза;
  `Q-0021` — композиция/экспрессы вне MVP-0.

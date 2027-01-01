# Design: add-strategy

## Контекст

См. `proposal.md`, `docs/adr/ADR-0030-strategy-baseline-and-pit-features.md` и
`specs/strategy/spec.md`. Сейчас `strategy/StrategyPort.kt` определяет
`StrategyDescriptor(name, version, producesEvidence)` и
`StrategyPort.assess(fixtureId, quotes, asOf): Assessment?`; `StubStrategy` всегда
возвращает HOME с `producesEvidence=false`. `ReplayRunner` (в `feed.adapter.inbound.replay`)
вызывает стратегию на PIT-котировках (`HistoryPort.quotes(..., asOf)`), затем
`StakingPolicy` → `RiskPort.decide` → paper venue → ledger; `RunValidation` использует
`ReplayRunSource` поверх `ReplayRunner` и пишет `ValidationReport.input.strategyVersion`
из `ReplayReport.strategy.version`. `HistoryPort` уже принимает `asOf` и не отдаёт
`result` до `kickoff + settlement_offset`; `CatalogRegistry` даёт событие и `TeamId`
по `FixtureId`. Полных архивных CSV в репозитории нет (только sample-фикстуры);
операционного импортёра каталога и раннера архива нет. `Q-0043` (числовые
параметры baseline-стратегии) — deferred.

## Goals / Non-Goals

**Goals:**
- `L3-implementable` контракт `CAP-STRATEGY`: версионируемая стратегия, PIT-фичи
  архива, оценка одиночной 1X2 ставки, честный `producesEvidence`, границы.
- Baseline-стратегия и её машиночитаемый конфиг `strategy-config-v1` без дефолтов.
- Интеграция в `ReplayRunner`/`RunValidation` и воспроизводимый операционный
  прогон архива (импорт каталога из CSV → `LoadArchive` → store → стратегия →
  отчёт/валидация).

**Non-Goals:**
- `CAP-INTAKE`/сигналы, композиция/экспрессы (`Q-0021`), OU 2.5 в baseline,
  `CAP-DETECT`, live (`ADR-0013`), Gate M1.
- Числовые значения `Q-0043`, обучение/калибровка модели на результатах,
  внешние фиды.

## Decisions

### 1. Контракт стратегии и фич (`strategy`)

`StrategyPort`/`StrategyDescriptor`/`Assessment` остаются существующими
контрактами (`strategy/StrategyPort.kt`, `shared/Model.kt`). Добавляются:

```kotlin
data class TeamFeatures(
    val elo: BigDecimal,       // рейтинг после известных завершённых матчей
    val form: BigDecimal?,     // доля очков последних formWindow матчей, [0,1]; null без матчей
    val restDays: Int?,        // дней с последнего известного матча; null без матчей
)

data class FixtureFeatures(
    val fixtureId: FixtureId,
    val asOf: Instant,
    val homeTeamId: TeamId,
    val awayTeamId: TeamId,
    val home: TeamFeatures,
    val away: TeamFeatures,
)

fun interface FeatureSource {
    fun features(fixtureId: FixtureId, asOf: Instant): FixtureFeatures?
}
```

`FixtureFeatures` — снимок только на `asOf`; `FeatureSource` не бросает исключение
при отсутствии истории/идентичности, а возвращает `null` (fail closed). Кэш/индекс
реализации не должен раскрывать данные позже `asOf`.

### 2. Архивные PIT-фичи (`ArchiveFeatureSource`)

`ArchiveFeatureSource(history: HistoryPort, catalog: CatalogRegistry,
settlementOffsetHours: Int? = null)` реализует `FeatureSource`:

- текущее событие и команды берутся из `catalog.event(fixtureId)`; нет события —
  `null`;
- прошлые матчи перечисляются по `history.seasons()`/`history.fixtures(season)`
  (сортировка по `kickoff`, затем `FixtureId`); результат запрашивается через
  `history.result(other, asOf, settlementOffsetHours)` и учитывается только
  ненулевой `FINISHED` с `kickoff(other) < kickoff(current)` (дополнительная
  защита: результат текущего/будущего матча не попадает даже при необычном offset);
- Elo: старт `eloInitialRating` для неизвестной команды; для каждого известного
  результата 1X2 в хронологическом порядке
  `expectedHome = 1 / (1 + 10^((eloAway − eloHome − homeAdvantage) / 400))`,
  `actual = 1/0.5/0` (победа/ничья/поражение хозяев), обновление обеих команд
  `elo += eloKFactor * (actual − expected)`; домашний фактор `eloHomeAdvantage`
  входит в ожидание;
- форма: последние `formWindow` известных завершённых матчей команды,
  `points/(3 * min(formWindow, played))` (победа 3, ничья 1), `null` если `played=0`;
- отдых: `Duration.between(lastKickoff, currentKickoff).toDays()`, `null` без
  прошлого матча; при отрицательном/неизвестном времени — `null`/0 без угадывания;
- фичи детерминированы при фиксированных данных и `asOf`; внешние фиды не
  используются. Для больших архивов реализация может вести хронологический
  индекс/кэш, но обязан сохранять PIT-границу (никаких результатов позже `asOf`).

### 3. Параметры baseline (`strategy-config-v1`)

```kotlin
data class BaselineStrategyParams(
    val eloInitialRating: BigDecimal,
    val eloKFactor: BigDecimal,
    val eloHomeAdvantage: BigDecimal,
    val formWindow: Int,
    val restDaysCap: Int,
    val formWeight: BigDecimal,
    val restWeight: BigDecimal,
    val drawProbability: BigDecimal,
    val minEdge: BigDecimal,
    val quoteBookmaker: BookmakerId,
)
```

Валидация без дефолтов: `eloInitialRating > 0`, `eloKFactor > 0`,
`eloHomeAdvantage >= 0`, `formWindow >= 1`, `restDaysCap >= 1`,
`formWeight >= 0`, `restWeight >= 0`, `drawProbability ∈ (0,1)`,
`minEdge >= 0`, `quoteBookmaker` непустой. Все поля обязательны; ни один
числовой параметр не имеет значения по умолчанию (`Q-0043`).

```kotlin
data class BaselineStrategyConfig(
    val schemaVersion: String = "strategy-config-v1",
    val accountId: AccountId,
    val descriptor: StrategyDescriptor, // name/version; producesEvidence — свойство реализации
    val params: BaselineStrategyParams,
)
```

JSON-контракт `design/strategy-config.schema.json`: `schema_version` const
`strategy-config-v1`, `account_id`, `descriptor{name,version}`, `params` со всеми
обязательными полями (decimal-строки и целые), `additionalProperties: false`;
поля `produces_evidence` в схеме нет — флаг нельзя включить конфигурацией.
`BaselineStrategyConfigJson` — детерминированный `encode`/`decode` с проверкой
диапазонов; `descriptor.name` для baseline — `baseline-elo-form`.

### 4. Baseline-стратегия и оценка 1X2

```kotlin
class BaselineStrategy(
    private val features: FeatureSource,
    private val config: BaselineStrategyConfig,
) : StrategyPort {
    override val descriptor: StrategyDescriptor
        get() = StrategyDescriptor(config.descriptor.name, config.descriptor.version, producesEvidence = true)
    override fun assess(fixtureId: FixtureId, quotes: List<Quote>, asOf: Instant): Assessment?
}
```

Модель (чистая функция от фич и котировок):
- `formCentered(team) = (form ?: 0.5) * 2 − 1` (в [-1,1]);
- `restAdj(team) = restDays?.let { min(it, restDaysCap) / restDaysCap * 2 − 1 } ?: 0`;
- `ratingHome = eloHome + eloHomeAdvantage + formWeight * formCentered(home) +
  restWeight * restAdj(home)`, `ratingAway` аналогично без home advantage;
- `pairHome = 1 / (1 + 10^(-(ratingHome − ratingAway) / 400))`;
- `pDraw = drawProbability`, `pHome = (1 − pDraw) * pairHome`,
  `pAway = (1 − pDraw) * (1 − pairHome)` — сумма 1, каждая в (0,1);
- котировки: среди `quotes` с `bookmakerId == quoteBookmaker` и
  `market == Market.X1X2` для каждого `Selection` (HOME, DRAW, AWAY) берётся
  последняя по `(asOf, snapshot.ordinal)`; нужны все три, иначе `null`;
- для каждого исхода `edge = p * odds − 1`; выбирается исход с максимальным
  `edge`; если максимум `< minEdge` или фичи недоступны — `null`;
- `Assessment(fixtureId, selection, fairProb = p, edge = maxEdge)`; никаких
  размера/лимитов/ордеров.

`descriptor.producesEvidence = true` — baseline является реальной моделью, а не
заглушкой (`StubStrategy` остаётся `false`); `GateM1` продолжает проверять
CLV/ROI/стресс и вправе отказать. Конфигурация не может изменить флаг.

### 5. Интеграция replay/validation

`ReplayRunner` уже принимает `StrategyPort` и передаёт PIT-котировки; baseline
подключается вместо `StubStrategy` с тем же `quoteBookmaker` (параметр стратегии
должен совпадать с `ReplayRunner.quoteBookmaker`; раннер проверяет/передаёт явно).
`ReplayReport.strategy` и notice формируются из дескриптора; `RunValidation`
получает версию через `ReplayReport.strategy.version` →
`ValidationInput.strategyVersion`, отдельной логики решений не добавляется.
`StubStrategy` остаётся для smoke-прогонов/совместимости; `producesEvidence=false`
явно помечается в `ReplayReport`/`ValidationReport` и блокируется `GateM1`
(`NOT_EVIDENCE`).

### 6. Операционный слой архивного прогона

Отдельный модуль `archive` не вводится: импорт внутренних адаптеров
feed/validate/exec нарушил бы границы Spring Modulith. Операционный слой
распределён по публичным root-API существующих модулей:

- `feed` (root `com.example.doer.feed`): `ArchiveCsvFile`, `CatalogSeedResult`,
  `ArchiveCatalogSeeder` (разбор CSV существующим `CsvFeedAdapter` — только
  идентификационные поля, регистрация команд/событий в `CatalogRegistry` с
  детерминированными UUID от нормализованного ключа, идемпотентно, снимок
  `catalog-v1`, число отклонённых строк; `LoadArchive`-карантин не подменяется),
  `ArchiveFeedSession` (сидер → `LoadArchive` по каждому файлу в
  `InMemoryFeedStore`/`SourceFileStore` → `BuildCoverageReport` → фабрики
  `featureSource`/`replay`) и `ArchiveFeatureSource` (PIT-фичи; размещён в `feed`,
  чтобы `feed ↔ strategy` не образовали цикл).
- `exec` (root): `PaperVenues.create(venueId, clock)` — публичная фабрика paper
  venue поверх внутреннего `PaperVenueAdapter`.
- `ledger` (root): `InMemoryLedger` — in-memory реализация `LedgerPort` для
  воспроизводимого прогона (та же свёртка `LedgerFold`).
- `validate` (root `com.example.doer.validate`): `ArchiveRunner`,
  `ArchiveRunCli`, `ArchiveRunRequest`/`ArchiveRunResult`. Вход — CSV-файлы,
  сезоны/лиги, явные `BaselineStrategyConfig`, `FlatStakingPolicy`/реестр, paper
  `MinimalRiskGate`, accountId/genesis, lookback/offset; шаги:
  `ArchiveFeedSession.load` → `BaselineStrategy`/`ArchiveFeatureSource` →
  `ReplayRunner`/`RunValidation` → `ReplayReport`/`ValidationReport` и сводка
  карантина/покрытия. CLI пишет `replay-summary.json`; `pom.xml` фиксирует
  `DoerApplicationKt` как `mainClass`, чтобы CLI не конфликтовал при repackage.
- Полные 70 архивных CSV (27 997 матчей) в репозиторий не входят — тесты
  используют sample/синтетические фикстуры, реальный запуск требует внешнего
  файла/пути.

### 7. Тесты и контракты

- `BaselineStrategyConfigJsonTest`: round-trip, схема `strategy-config.schema.json`,
  отказ без обязательного параметра, отказ диапазонов, в схеме нет поля
  признака доказательности.
- `ArchiveFeatureSourceTest`: PIT (результат текущего/будущего матча не входит),
  хронологический Elo/форма/отдых, детерминизм, отсутствие истории/каталога → `null`.
- `BaselineStrategyTest`: полный/неполный рынок, выбор максимального края,
  `edge = p*odds − 1`, порог `minEdge`, нет фич → `null`, только 1X2, параметры
  явные, `producesEvidence=true` против `StubStrategy=false`.
- `BaselineStrategyIntegrationTest`: `ReplayRunner`/`RunValidation` с baseline,
  `ReplayReport.strategy`, `ValidationReport.input.strategyVersion`, `GateM1`
  `NOT_EVIDENCE` для заглушки и проверка метрик для baseline.
- `ArchiveCatalogSeederTest`/`ArchiveRunnerTest`: sample/синтетический архив →
  каталог → `LoadArchive` → store → baseline → `ReplayReport`/`ValidationReport`;
  карантин/идемпотентность/воспроизводимость; полный архив — внешние файлы.

## Risks / Trade-offs

- Модель baseline простая (Elo + форма + отдых), не гарантирует край; это
  осознанный baseline для проверки инфраструктуры и первых прогонов, не
  доказательство прибыли.
- Большие архивы: наивный пересчёт фич на каждый матч O(n²); реализация
  использует хронологический индекс/кэш с PIT-границей, цена — сложность кода.
- Числовые параметры `Q-0043` не заданы: без явного конфига стратегия не
  работает (fail closed); это осознанно, значения появятся в конфигурации версии.
- Полные архивные CSV отсутствуют в репо: `ArchiveRunner` проверяется на sample,
  реальный прогон требует внешних данных; 25/26 ограничен по покрытию Pinnacle.
- Операционный слой встроен в публичные root-API существующих модулей
  (`feed`/`exec`/`ledger`/`validate`), а не в отдельный `archive`-модуль: композитор
  не ломает границы Modulith и циклов не создаёт (`validate` уже зависит от
  `feed`/`exec`/`ledger`/`risk`/`staking`; `feed` root не зависит от `validate`).

## Migration Plan

1. `ADR-0030`, proposal, новая спека `strategy`, `design.md`,
   `design/strategy-config.schema.json`, `tasks.md` (сессия 37 — Gate 1);
   `openspec validate add-strategy --strict`.
2. `strategy` типы фич/параметров/конфига + JSON-кодек; тесты контракта.
3. `ArchiveFeatureSource` (PIT) + `BaselineStrategy` + тесты; проверка
   `producesEvidence`/`StubStrategy`.
4. Тесты интеграции `ReplayRunner`/`RunValidation` с baseline.
5. Операционный слой: `ArchiveCatalogSeeder`/`ArchiveFeedSession`/
   `ArchiveFeatureSource` в `feed` root, `PaperVenues` в `exec` root,
   `InMemoryLedger` в `ledger` root, `ArchiveRunner`/`ArchiveRunCli` в `validate`
   root; тесты на sample/синтетических фикстурах; внешние CSV — по пути.
6. `mvn verify`, `openspec validate --specs --strict`, синхронизация основной
   спеки `strategy`, документы/`STATE.md`, архивация change, сессия/коммит.

Откат: изменения локальны (`strategy`/`feed`/`validate`/`exec`/`ledger`, `pom.xml`,
тесты); существующие `StubStrategy`/`ReplayRunner`/`RunValidation` сохраняют
совместимость; денежные модули/схемы БД не меняются, миграций БД нет.

## Open Questions

- `Q-0043` — числовые гиперпараметры/пороги baseline-стратегии: параметры без
  дефолтов, fail closed; не блокирует Gate 1.
- `Q-0007`/`Q-0019`/`Q-0004` — `CAP-INTAKE`; `Q-0021` — экспрессы вне MVP-0;
  `Q-0042` — каталог уже реализован; `Q-0014`/`Q-0041`/`Q-0024`/`Q-0005`/
  `Q-0008` — вне среза/параметры.

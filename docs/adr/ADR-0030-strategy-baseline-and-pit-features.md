---
id: ADR-0030
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [Q-0043, Q-0021, R-08, REQ-FEED-005, J-01, J-07, ADR-0007, ADR-0010, ADR-0015, ADR-0020, ADR-0024, ADR-0027, sessions/2026-12-25-36-choose-strategy-slice, sessions/2026-12-25-37-add-strategy]
open_questions: [Q-0043]
---
# ADR-0030: Baseline-стратегия, PIT-фичи архива и границы CAP-STRATEGY

## Контекст
`CAP-STRATEGY` выбран срезом сессии 36 как следующий MVP-0 слой для осмысленного
архивного/paper-прогона. В коде есть `StrategyPort`/`StrategyDescriptor`/
`StubStrategy` (`producesEvidence=false`, всегда HOME), `ReplayRunner` и
`RunValidation` уже вызывают `StrategyPort` на PIT-котировках и несут версию
дескриптора в `ValidationInput.strategyVersion`. Для прогона на архиве не хватает
реальной стратегии, PIT-фич (Elo, форма, домашний фактор, дни отдыха), честного
`producesEvidence` и операционного слоя (импорт каталога из CSV + раннер). Числовые
параметры baseline в артефактах отсутствуют — `Q-0043` (deferred). `CAP-INTAKE`
(`Q-0007`/`Q-0019`/`Q-0004`) не нужен для архивного replay; экспрессы (`Q-0021`)
вне MVP-0.

## Решение

1. **Контракт стратегии.** `StrategyPort.assess(fixtureId, quotes, asOf):
   Assessment?` и `StrategyDescriptor(name, version, producesEvidence)` остаются
   каноническими. Стратегия не содержит размера ставки, лимитов, ордеров и
   исполнения — это `StakingPolicy`/`RiskPort`/`CAP-EXEC`. Версия неизменяема;
   изменение кода/параметров — новая версия дескриптора. `Assessment` содержит
   `fixtureId`, `selection`, `fairProb` и `edge`.

2. **Фичи из архива с PIT.** Новые типы в `strategy`:
   `TeamFeatures(elo, form?, restDays?)`,
   `FixtureFeatures(fixtureId, asOf, homeTeamId, awayTeamId, home, away)`,
   `FeatureSource.features(fixtureId, asOf): FixtureFeatures?`.
   `ArchiveFeatureSource(history, catalog, settlementOffsetHours)` берёт событие/
   команды из `CatalogRegistry`, перечисляет прошлые матчи через
   `HistoryPort.seasons()/fixtures()` и запрашивает результаты только через
   `history.result(other, asOf, offset)`, дополнительно требуя
   `kickoff(other) < kickoff(current)`. Внешние фиды не используются; результаты
   текущего и будущих матчей не попадают в фичи; при тех же данных и `asOf`
   снимок детерминирован; нет события/команд/истории — `null` (fail closed).
   Elo: старт `eloInitialRating`, обновление по завершённым 1X2 результатам
   `expectedHome = 1/(1+10^((eloAway − eloHome − homeAdvantage)/400))`, `K *
   (actual − expected)`; форма — доля очков последних `formWindow` матчей
   (`points/(3*min(formWindow, played))`, null без матчей); отдых — дни с
   последнего известного матча (`null` без прошлого матча).

3. **Baseline-модель и оценка 1X2.** `BaselineStrategyParams` — все параметры
   обязательны, без дефолтов (`Q-0043`): `eloInitialRating`, `eloKFactor`,
   `eloHomeAdvantage`, `formWindow`, `formWeight`, `restDaysCap`, `restWeight`,
   `drawProbability`, `minEdge`, `quoteBookmaker`. Валидация диапазонов:
   положительные Elo-параметры, неотрицательные home advantage/веса/`minEdge`,
   `formWindow/restDaysCap >= 1`, `drawProbability ∈ (0,1)`, непустой bookmaker.
   `BaselineStrategy(features, config)` реализует `StrategyPort`:
   `formCentered = (form ?: 0.5)*2 − 1`, `restAdj = min(restDays, cap)/cap*2 − 1`
   (0 при null), `ratingHome = eloHome + eloHomeAdvantage + formWeight*formCentered
   + restWeight*restAdj`, `ratingAway` без home advantage,
   `pairHome = 1/(1+10^(-(ratingHome-ratingAway)/400))`,
   `pDraw = drawProbability`, `pHome = (1−pDraw)*pairHome`,
   `pAway = (1−pDraw)*(1−pairHome)` (сумма 1, каждая в (0,1)). Из `quotes` берутся
   только `Market.X1X2` выбранного `quoteBookmaker`; для каждого `Selection`
   — последняя котировка по `(asOf, snapshot.ordinal)`; нужны все три исхода;
   `edge = p * odds − 1`, выбирается максимум; если максимум `< minEdge` или
   фич/рынка нет — `null`. Размер/лимиты/ордера не порождаются. Baseline
   оценивает только одиночную 1X2; OU 2.5, экспрессы и сигнальная композиция
   вне baseline (новая версия/плагин).

4. **Конфигурация `strategy-config-v1`.** `BaselineStrategyConfig(schemaVersion,
   accountId, descriptor{name,version}, params)`; JSON-схема
   `design/strategy-config.schema.json` (`additionalProperties: false`, все поля
   обязательны, decimal-строки/целые); `BaselineStrategyConfigJson` —
   детерминированный `encode`/`decode` с проверкой диапазонов. Имя baseline —
   `baseline-elo-form`; `produces_evidence` в схеме отсутствует — флаг нельзя
   включить конфигом. Значения `Q-0043` не зашиваются; без явной валидной
   конфигурации стратегия не запускается (fail closed).

5. **Честный `producesEvidence`.** Флаг — свойство реализации, не
   пользовательская настройка: `StubStrategy` — `false`, `BaselineStrategy` —
   `true` (реальная модель, не заглушка). При `false` `ReplayReport`/
   `ValidationReport` явно помечают результат как не-доказательство, а `GateM1`
   отказывает `NOT_EVIDENCE`. При `true` допуск всё равно определяет `GateM1`
   по CLV/ROI/стрессу; флаг не является сертификатом.

6. **Единый код replay/validation.** `ReplayRunner` и `RunValidation` используют
   один и тот же `StrategyPort` с PIT-котировками; `ReplayReport.strategy`
   отражает дескриптор, `ValidationReport.input.strategyVersion` равен
   `descriptor.version`; отдельной логики принятия решений в отчётах нет.
   `quoteBookmaker` baseline должен совпадать с `ReplayRunner.quoteBookmaker`;
   раннер/интеграция передают его явно. `StubStrategy` сохраняется для
   smoke/совместимости.

7. **Операционный слой архивного прогона (`archive`).** Новый пакет/модуль
   `com.example.doer.archive` (не импортируется денежными модулями, циклов нет):
   - `ArchiveCatalogSeeder` — разбирает CSV-файлы архива существующим
     `CsvFeedAdapter` (только идентификационные поля), регистрирует команды/
     события в `CatalogRegistry` с детерминированными UUID от нормализованного
     ключа (идемпотентно) и возвращает `CatalogSnapshot`/число отклонённых строк;
     карантин `LoadArchive` не подменяется;
   - `ArchiveRunner`/`ArchiveRunCli` — путь/байты CSV, сезоны/лиги, явные
     `BaselineStrategyConfig`, `FlatStakingPolicy`/реестр, `RiskPort` (paper
     `MinimalRiskGate` либо настроенный `AccountRiskGate`), accountId/genesis,
     lookback/offset; шаги: сидер каталога → `LoadArchive` в `InMemoryFeedStore` +
     `SourceFileStore` → `BuildCoverageReport` → `ReplayRunner`/`RunValidation` с
     baseline → `ReplayReport`/`ValidationReport` JSON и сводка карантина.
   Полные 70 архивных CSV (27 997 матчей) в репозиторий не входят — тест
   использует sample-фикстуры, реальный прогон требует внешнего пути; 25/26 не
   может быть единственным основанием допуска (ограниченное покрытие Pinnacle).
   Альтернатива «оставить только тестовые фикстуры без раннера» отвергнута:
   без воспроизводимого запуска exit criteria архива не проверяемы. Альтернатива
   «сразу БД/CLI с персистентным store» отвергнута как лишняя для MVP-0
   (in-memory + JSON-отчёты достаточно для прогона; адаптер можно добавить позже).

## Компромиссы
- Baseline простой (Elo + форма + отдых), не гарантирует край; это фундамент для
  первых архивных прогонов, а не доказательство прибыли.
- Наивный пересчёт фич O(n²) на полном архиве; реализация может вести
  хронологический индекс/кэш, сохраняя PIT-границу; цена — сложность кода.
- Числа `Q-0043` не заданы: без явного конфига стратегия не работает (fail
  closed), зато нет скрытых дефолтов; значения появляются в версии конфигурации.
- Полные CSV отсутствуют в репозитории: нужно предоставить внешние файлы;
  sample-тест проверяет только сквозной контур.
- `archive` зависит от многих модулей; это операционный композитор, а не новая
  денежная capability; циклов нет, так как денежные модули его не импортируют.
- Одиночная 1X2 в baseline: OU 2.5/экспрессы откладываются в новую версию/
  плагин; для первых прогонов это приемлемо.

## Миграция и откат
- Изменения затрагивают `strategy` (новые типы/классы), новый `archive` и тесты;
  существующие `StrategyPort`, `StubStrategy`, `ReplayRunner`, `RunValidation`
  остаются совместимыми. Миграций БД нет, денежные модули не меняются.
- `StubStrategy` не удаляется; baseline включается явной конфигурацией.
- Откат: удалить новый модуль/классы стратегии и вернуть `StubStrategy` в вызовах;
  состояние ledger/счетов не затрагивается.

## Открытые вопросы
- `Q-0043` — числовые гиперпараметры/пороги baseline: параметры без дефолта,
  fail closed; не блокирует Gate 1.
- `Q-0007`/`Q-0019`/`Q-0004` — `CAP-INTAKE`; `Q-0021` — экспрессы; `Q-0014`/
  `Q-0041`/`Q-0024`/`Q-0005`/`Q-0008` — вне среза/параметры.

## Где реализовано/обеспечено
- Требования: `openspec/changes/add-strategy/specs/strategy/spec.md`
  (`REQ-STRATEGY-001…007`); после архивации — `openspec/specs/strategy/spec.md`.
- Контракты: `openspec/changes/add-strategy/design.md`,
  `openspec/changes/add-strategy/design/strategy-config.schema.json`
  (`strategy-config-v1`).
- Существующие точки: `src/main/kotlin/com/example/doer/strategy/StrategyPort.kt`,
  `src/main/kotlin/com/example/doer/strategy/StubStrategy.kt`,
  `src/main/kotlin/com/example/doer/feed/HistoryPort.kt`,
  `src/main/kotlin/com/example/doer/feed/adapter/in/replay/ReplayRunner.kt`,
  `src/main/kotlin/com/example/doer/validate/application/RunValidation.kt`,
  `src/main/kotlin/com/example/doer/catalog/CatalogRegistry.kt`,
  `src/main/kotlin/com/example/doer/catalog/CatalogSnapshot.kt`.
- Реализация кода — по `openspec/changes/add-strategy/tasks.md` (сессия 37 —
  планирование; `ArchiveFeatureSource`, `BaselineStrategy`,
  `BaselineStrategyConfigJson`, `ArchiveCatalogSeeder`, `ArchiveRunner` на момент
  сессии 37 ещё не созданы); синхронизация основной спеки и архивация — по
  задачам change.
- Сессия: `docs/sessions/2026-12-25-37-add-strategy.md`.

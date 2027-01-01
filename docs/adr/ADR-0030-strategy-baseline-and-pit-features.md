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
   Сама реализация `ArchiveFeatureSource` размещена в `feed` (root-пакет
   `com.example.doer.feed`), а не в `strategy`: `HistoryPort`/`CatalogRegistry` —
   публичные root-типы `feed`/`catalog`, а `feed` уже зависит от `strategy`;
   размещение в `strategy` создало бы цикл `feed ↔ strategy` и нарушило бы
   Modulith. `ArchiveFeatureSource(history, catalog, params, settlementOffsetHours)` берёт событие/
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
   обязательны, decimal-строки/целые); `BaselineStrategyConfigJson`
   (root-пакет `strategy`) — детерминированный `encode`/`decode` с проверкой
   диапазонов. Имя baseline — `baseline-elo-form`; поля признака
   доказательности в схеме нет — флаг нельзя включить конфигом. Значения
   `Q-0043` не зашиваются; без явной валидной конфигурации стратегия не
   запускается (fail closed).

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

7. **Операционный слой архивного прогона.** Отдельный модуль `archive` не
   вводится: его импорты внутренних адаптеров feed/validate/exec нарушили бы
   границы Spring Modulith. Вместо этого:
   - в `feed` (root-пакет `com.example.doer.feed`) — `ArchiveCsvFile`,
     `CatalogSeedResult`, `ArchiveCatalogSeeder` (разбор CSV существующим
     `CsvFeedAdapter`, регистрация команд/событий в `CatalogRegistry` с
     детерминированными UUID от нормализованного ключа, идемпотентно, снимок
     `catalog-v1`, число отклонённых строк; карантин `LoadArchive` не
     подменяется), `ArchiveFeedSession` (сидер → `LoadArchive` в
     `InMemoryFeedStore`/`SourceFileStore` → `BuildCoverageReport` → фабрика
     `featureSource`/`replay`) и `ArchiveFeatureSource`;
   - в `exec` (root) — публичная фабрика `PaperVenues.create`;
   - в `ledger` (root) — `InMemoryLedger` для воспроизводимого paper-прогона;
   - в `validate` (root) — `ArchiveRunner`/`ArchiveRunCli`/`ArchiveRunRequest`/
     `ArchiveRunResult`: путь/байты CSV, сезоны/лиги, явные
     `BaselineStrategyConfig`, `FlatStakingPolicy`/реестр, paper `MinimalRiskGate`,
     accountId/genesis, lookback/offset; шаги: `ArchiveFeedSession` → baseline →
     `ReplayRunner`/`RunValidation` → `ReplayReport`/`ValidationReport` и сводка
     карантина/покрытия; CLI пишет `replay-summary.json`.
   Полные 70 архивных CSV (27 997 матчей) в репозиторий не входят — тест
   использует sample/синтетические фикстуры, реальный прогон требует внешнего
   пути (изменено `ADR-0032`: с сессии 41 полные CSV хранятся в репозитории
   `data/archive/`); 25/26 не может быть единственным основанием допуска (ограниченное
   покрытие Pinnacle). `spring-boot-maven-plugin` явно фиксирует `DoerApplicationKt`
   как mainClass, чтобы CLI архивного прогона не конфликтовал при repackage.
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
  sample-тест проверяет только сквозной контур (изменено `ADR-0032`: архив
  хранится в `data/archive/`).
- Операционный слой распределён по root-API существующих модулей (`feed`/
  `exec`/`ledger`/`validate`), чтобы не нарушать границы Spring Modulith; это
  композитор, а не новая денежная capability; циклов нет (`validate` уже зависит
  от `feed`/`exec`/`ledger`/`risk`/`staking`; `feed` root не зависит от
  `validate`).
- Одиночная 1X2 в baseline: OU 2.5/экспрессы откладываются в новую версию/
  плагин; для первых прогонов это приемлемо.

## Миграция и откат
- Изменения затрагивают `strategy` (новые типы/классы), новый `archive` и тесты;
  существующие `StrategyPort`, `StubStrategy`, `ReplayRunner`, `RunValidation`
  остаются совместимыми. Миграций БД нет, денежные модули не меняются.
- `StubStrategy` не удаляется; baseline включается явной конфигурацией.
- Откат: удалить новые классы стратегии/операционного слоя и вернуть
  `StubStrategy` в вызовах; состояние ledger/счетов не затрагивается.
- Изменения в существующих модулях: `feed` root получил операционные классы,
  `exec` root — `PaperVenues`, `ledger` root — `InMemoryLedger`, `pom.xml` —
  явный `mainClass`; поведение существующих типов не меняется.

## Открытые вопросы
- `Q-0043` — числовые гиперпараметры/пороги baseline: параметры без дефолта,
  fail closed; не блокирует Gate 1.
- `Q-0007`/`Q-0019`/`Q-0004` — `CAP-INTAKE`; `Q-0021` — экспрессы; `Q-0014`/
  `Q-0041`/`Q-0024`/`Q-0005`/`Q-0008` — вне среза/параметры.

## Где реализовано/обеспечено
- Требования: основная спека `openspec/specs/strategy/spec.md`
  (`REQ-STRATEGY-001…007`, синхронизирована с дельтой); дельта
  `openspec/changes/archive/2026-12-25-add-strategy/specs/strategy/spec.md`.
- Контракты: `openspec/changes/archive/2026-12-25-add-strategy/design.md`,
  `openspec/changes/archive/2026-12-25-add-strategy/design/strategy-config.schema.json`
  (`strategy-config-v1`).
- Реализация (сессия 38, `tasks.md` 11/11):
  - `src/main/kotlin/com/example/doer/strategy/StrategyModels.kt`
    (`TeamFeatures`, `FixtureFeatures`, `FeatureSource`,
    `BaselineStrategyParams`, `BaselineStrategyConfig`),
    `BaselineStrategy.kt`, `BaselineStrategyConfigJson.kt`;
  - `src/main/kotlin/com/example/doer/feed/ArchiveFeatureSource.kt`
    (PIT-фичи), `ArchiveCatalogSeeder.kt` (`ArchiveCsvFile`, `CatalogSeedResult`,
    `ArchiveCatalogSeeder`), `ArchiveFeedSession.kt` (загрузка/карантин/coverage/
    replay-фабрика в root-API `feed`);
  - `src/main/kotlin/com/example/doer/validate/ArchiveRunner.kt`
    (`ArchiveRunRequest`, `ArchiveRunResult`, `ArchiveRunner`),
    `ArchiveRunCli.kt`; `src/main/kotlin/com/example/doer/exec/PaperVenues.kt`;
    `src/main/kotlin/com/example/doer/ledger/InMemoryLedger.kt`;
    `pom.xml` — явный `mainClass=DoerApplicationKt`;
  - существующие `strategy/StrategyPort.kt`, `strategy/StubStrategy.kt`,
    `feed/HistoryPort.kt`, `feed/adapter/inbound/replay/ReplayRunner.kt`,
    `validate/application/RunValidation.kt` используются без изменения поведения.
- Тесты: `strategy/StrategyModelsTest.kt`,
  `strategy/BaselineStrategyConfigJsonTest.kt`,
  `strategy/BaselineStrategyTest.kt`,
  `strategy/BaselineStrategyIntegrationTest.kt`,
  `feed/ArchiveFeatureSourceTest.kt`,
  `archive/ArchiveCatalogSeederTest.kt`, `archive/ArchiveRunnerTest.kt`;
  `mvn verify` — 262 unit + 15 IT, 0 failures/errors.
- Change `add-strategy` архивирован (`2026-12-25-add-strategy`, 11/11 задач).
- Сессии: `docs/sessions/2026-12-25-37-add-strategy.md`,
  `docs/sessions/2026-12-25-38-implement-add-strategy.md`,
  `docs/sessions/2026-12-25-39-archive-add-strategy.md`.

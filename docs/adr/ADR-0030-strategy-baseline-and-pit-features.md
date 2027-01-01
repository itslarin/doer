---
id: ADR-0030
status: accepted
maturity: L3-implementable
updated: 2027-01-01
sources: [Q-0043, Q-0044, Q-0048, Q-0049, Q-0021, R-08, REQ-FEED-005, J-01, J-07, ADR-0007, ADR-0010, ADR-0020, ADR-0021, ADR-0024, ADR-0027]
open_questions: [Q-0043, Q-0044, Q-0048]
---
# ADR-0030: Baseline-стратегия, PIT-фичи архива и границы CAP-STRATEGY

## Контекст
`CAP-STRATEGY` выбран как следующий MVP-0 слой для осмысленного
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
   `openspec/schemas/strategy-config.schema.json` (`additionalProperties: false`, все поля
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
   Полные 70 архивных CSV (27 997 матчей) хранятся в репозитории
   `data/archive/` — единственная каноническая копия снимка (см. раздел ниже и
   `data/archive/README.md`); тест использует sample/синтетические фикстуры.
   25/26 не может быть единственным основанием допуска (ограниченное покрытие
   Pinnacle). `spring-boot-maven-plugin` явно фиксирует `DoerApplicationKt`
   как mainClass, чтобы CLI архивного прогона не конфликтовал при repackage.
   Альтернатива «оставить только тестовые фикстуры без раннера» отвергнута:
   без воспроизводимого запуска exit criteria архива не проверяемы. Альтернатива
   «сразу БД/CLI с персистентным store» отвергнута как лишняя для MVP-0
   (in-memory + JSON-отчёты достаточно для прогона; адаптер можно добавить позже).

## Архивный прогон: пакетный режим, версии и системное время

- **Раскладка входа — явная, без угадывания.** `ArchiveRunCli`: `--season <id>` —
  плоский `--archive-dir/*.csv`, всем файлам назначается сезон `<id>`;
  `--seasons <a,b,...>` — пакетный режим, сезон `<id>` читается из подкаталога
  `<archive-dir>/<id>/*.csv`, файлы сортируются по сезону и имени. Режимы
  взаимоисключающи; без обоих — явная ошибка. `league` — опциональный
  фильтр/метаданные, лига строки берётся из `Div` CSV (`REQ-FEED-006`). URL сырья —
  `archive://<season>/<file>`, `season` строки = сезон файла. Автоопределение
  сезона из имени файла и запуск одного сезона отвергнуты.
- **Артефакты.** В `--output-dir` детерминированно пишутся `replay-summary.json`
  (с `seasons`), `validation-report.json` (`validate-report-v1`, при
  `runValidation=true`, в CLI всегда), `coverage-report.json`
  (`coverage-report-v1`: `rows`, `season_clv`, `season_market_clv`; доли —
  decimal-строки, порядок канонический, `coverage-report.schema.json`) и
  `source/` (`SourceFileStore`: sha256 + provenance). `ArchiveRunResult.replay`
  агрегирует базовые replay-прогоны сезонов тем же объединением, что
  `RunValidation` (атрибуция сезона сохраняется). `strategy-config-v1` читается
  как UTF-8, ведущий BOM снимается CLI до декодирования; JSON-парсер остаётся
  строгим; параметры без дефолтов (`Q-0043`).
- **Производительность без изменения PIT.** `ArchiveFeatureSource` один раз
  строит хронологический индекс завершённых матчей (`availableAt = kickoff +
  settlementOffsetHours`) и ведёт скользящее состояние Elo/формы/отдыха по ключу
  горизонта `asOf` (при обратном ходе времени состояние пересоздаётся); результат
  совпадает с полным пересчётом (`REQ-STRATEGY-002`). `InMemoryFeedStore` кэширует
  активный набор и индексирует по `FixtureId`/сезону (инвалидация при `save`);
  `CatalogRegistry` получает точный поиск события по `(league,date,home,away)`;
  `InMemoryLedger` кэширует свёртку и сбрасывает её при `append`. Всё остаётся
  in-memory paper-прогоном без БД; live-адаптеры разрешены `ADR-0049`, Gate M1 и
  пороги не меняются.
- **Полный архив в репозитории.** 70 исходных CSV football-data.co.uk (10 лиг ×
  7 сезонов; сезоны `1920,2021,2122,2223,2324,2425,2526`; лиги
  `E0,E1,E2,E3,SP1,I1,D1,F1,N1,P1`; 13 261 070 байт; 27 997 матчей) лежат в
  `data/archive/<season>/<league>.csv` — единственная каноническая копия архива
  для paper-прогонов; temp-копия не источник истины. Рядом
  `data/archive/README.md` (источник, раскладка, запуск) и
  `data/archive/sha256sums.txt` (sha256 каждого файла). Сырьё считается
  неизменяемым снимком на дату фиксации (`NFR-01`), а не «последней версией с
  сайта»; `SourceFileStore` сохраняет sha256/provenance в `source/` каждого
  прогона. Новый сезон дополняется новыми файлами и новым манифестом; старые
  файлы молча не переписываются. Запуск: `--archive-dir data/archive --seasons ...`;
  внешний путь отвергнут — прогоны не воспроизводились бы из чистого клона.
- **Версионируемое хранение результатов.** `ArchiveRunCli` поддерживает
  `--runs-dir <dir>`: создаёт `<dir>/<UTC timestamp>` с системным временем в
  формате `uuuu-MM-dd'T'HH-mm-ss'Z'`; если каталог уже существует, берётся первый
  свободный суффикс `-2`, `-3`, …; прошлые версии не перезаписываются. Плоский
  `--output-dir` (с `source/`) сохраняется для ad-hoc запусков; режимы
  взаимоисключающи. В версии: `replay-summary.json`, `validation-report.json`,
  `coverage-report.json`, `strategy-config.json` (точная входная конфигурация без
  BOM) и `run-manifest.json` (`archive-run-manifest-v1`); raw-сырьё не
  дублируется, входы перечислены в манифесте с sha256 и ссылаются на
  `data/archive/sha256sums.txt`. При выборе политики по имени пишется манифест v2 с блоком `staking_policy{name,version,params}` вместо `staking_fraction` (`ADR-0027`, `REQ-STRATEGY-010`), исторические v1-манифесты не переписываются. Манифест v1: `generated_at`, `report_id`,
  `archive_dir`, `seasons`, `league`, `strategy` (имя/версия/версия схемы
  конфига/файл), `parameters` (счёт, genesis, банкролл, доля ставки, lookback,
  offset, версии политики/конституции, seed, replicates), `inputs`
  (`season`, `file`, `sha256`), `outputs`; схема `run-manifest.schema.json`.
  Версии лежат в `data/runs/<timestamp>/` (~130–140 КБ JSON каждая); пока
  хранятся все версии, автоочистки нет (`Q-0044`, deferred).
- **Системное время вместо `--generated-at`.** Флаг `--generated-at` удалён; если
  он передан, CLI завершается ошибкой с пояснением, чтобы старые скрипты не
  считали флаг учтённым. Время берётся из системы один раз на прогон:
  `Instant.now()` в UTC с точностью до секунды (`truncatedTo(SECONDS)`); это
  единое значение используется для `generated_at` в `validation-report.json` и
  `run-manifest.json`, `retrievedAt` входов и имени версии в `--runs-dir`. Отчёты
  детерминированы по содержанию при тех же CSV/конфиге/seed/репликах; системное
  `generated_at` — единственное отличающееся поле (в тестах/сравнении его
  маскируют). Исторические версии, созданные до изменения, остаются как есть; для
  live-аудита потребуется доверенный `ClockPort`.

## Totals-стратегия `totals-poisson-ou25`

- **PIT-фичи голов.** Типы `TeamTotalsFeatures(matches, goalsFor, goalsAgainst)`,
  `TotalsFeatures(fixtureId, asOf, homeTeamId, awayTeamId, home, away,
  leagueAverageGoals)` и порт `TotalsFeatureSource.features(fixtureId, asOf)`.
  `ArchiveTotalsFeatureSource` в root `feed` (как `ArchiveFeatureSource`, чтобы не
  создать цикл `feed ↔ strategy`) учитывает только `FINISHED`-матчи с непустыми
  голами, `kickoff < kickoff(current)` и `availableAt = kickoff +
  settlementOffsetHours <= asOf`; результат — через
  `history.result(other, availableAt, offset)`. Окно команды — последние
  `window_matches` матчей (все лиги): число матчей и суммы забитых/пропущенных;
  нет матчей — `0/0/0`. Средний тотал лиги — средние суммарные голы по всем
  известным матчам той же `leagueCode` до `asOf` и до текущего матча; нет матчей
  лиги или средний ≤ 0 — `null` (fail closed). При `settlementOffsetHours == null`
  есть fallback без индекса.
- **Модель и стратегия.** `TotalsPoissonStrategyParams(windowMatches,
  smoothingMatches, homeFactor, minEdge, quoteBookmaker)` — все обязательны, без
  дефолтов. `base = leagueAverageGoals/2`,
  `attack_i = ((goalsFor_i + k*base)/(matches_i + k))/base`,
  `defense_i = ((goalsAgainst_i + k*base)/(matches_i + k))/base`,
  `λ_home = base*attack_home*defense_away*homeFactor`,
  `λ_away = base*attack_away*defense_home`,
  `P(UNDER 2.5) = exp(-λ_total)*(1 + λ_total + λ_total²/2)`,
  `P(OVER 2.5) = 1 − P(UNDER 2.5)`; вероятности в (0,1), сумма 1, округление до
  12 знаков. Берутся только `Quote` с `Market.OU_2_5`, выбранным `BookmakerId`,
  `asOf <= asOf`; для `OVER`/`UNDER` — последняя по `(asOf, snapshot.ordinal)`;
  нужны обе стороны. Для каждой стороны `edge = p*odds − 1`; выбирается один
  исход с максимальным `edge` (при равенстве — по `Selection.ordinal`), при
  `edge < minEdge` — `null`. `Assessment` не содержит размера/лимитов/ордеров;
  `descriptor` — `(totals-poisson-ou25, version, producesEvidence=true)`; допуск
  даёт только `GateM1`.
- **Конфигурация.** `strategy-config-v1` по схеме
  `totals-poisson-config.schema.json`: `descriptor.name` const
  `totals-poisson-ou25`, параметры `window_matches`, `smoothing_matches`,
  `home_factor`, `min_edge`, `quote_bookmaker`, `additionalProperties: false`,
  без `produces_evidence`. Общий `sealed interface StrategyConfig` (baseline и
  totals), `StrategyJson` — общий парсер/рендерер, `StrategyConfigJson` выбирает
  кодек по `descriptor.name`; неизвестное имя отклоняется до загрузки архива;
  изменение параметров требует новой версии дескриптора.
- **Интеграция.** `ArchiveFeedSession.totalsFeatureSource` создаёт
  `ArchiveTotalsFeatureSource`; `ArchiveRunner` выбирает
  `BaselineStrategy`/`TotalsPoissonStrategy` и соответствующий PIT-источник по
  типу `StrategyConfig`; `quoteBookmaker` берётся из конфигурации;
  `ArchiveRunCli` декодирует конфиг, сохраняет `strategy-config.json` и пишет
  манифест `archive-run-manifest-v2` без изменения схемы. `ReplayRunner` и
  `RunValidation` не менялись.
- **Границы и результаты.** Gate M1, `PolicyCertificate`, `Market`/`Selection`,
  денежные capability и live-границы не меняются. `producesEvidence=true` —
  свойство реализации, не сертификат. После подключения Pinnacle closing
  `OU_2_5` (`ADR-0021`, `REQ-FEED-012`) CLV и калибровка тоталов считаются, но
  модель их проваливает (`CALIBRATION_FAILED`, отрицательный CLV, `REFUSED`);
  Gate M1 не ослабляется. Числовые значения `Q-0048` (deferred) для live не
  фиксируются; в paper/тестах задаются явно. Первый exploratory-прогон
  `data/runs/2026-12-26T17-55-45Z/` (17 528 ставок, ROI −7.72%, `REFUSED`);
  перепрогон `data/runs/2026-12-27T00-06-49Z/` (17 532 ставки, ROI −7.69%,
  `CALIBRATION_FAILED`, `REFUSED`). Откат: удалить totals-классы/кодек/схему,
  вернуть `BaselineStrategyConfigJson.decode` и `BaselineStrategyConfig`.

## Компромиссы
- Baseline простой (Elo + форма + отдых), не гарантирует край; это фундамент для
  первых архивных прогонов, а не доказательство прибыли.
- Наивный пересчёт фич O(n²) на полном архиве; реализация может вести
  хронологический индекс/кэш, сохраняя PIT-границу; цена — сложность кода.
- Числа `Q-0043` не заданы: без явного конфига стратегия не работает (fail
  closed), зато нет скрытых дефолтов; значения появляются в версии конфигурации.
- Полные CSV хранятся в `data/archive/` (~13,3 МБ): репозиторий растёт, зато
  прогоны воспроизводимы из чистого клона; sample-тест проверяет сквозной контур.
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
- `Q-0043` — числовые гиперпараметры/пороги baseline; `Q-0048` — числовые
  гиперпараметры totals: параметры без дефолта, fail closed; не блокируют Gate 1.
- `Q-0044` — лимит/политика хранения и очистки версий прогонов в `data/runs/`
  (deferred; пока храним все версии).
- `Q-0049` — закрыт 2026-12-27 (`ADR-0021`, `REQ-FEED-012`): Pinnacle closing
  `OU_2_5` найден в `data/archive/` (`PC>2.5`/`PC<2.5`, покрытие 91,8%;
  25/26 — 44,5%); перепрогон totals `data/runs/2026-12-27T00-06-49Z/` —
  `CALIBRATION_FAILED`, Gate M1 не ослаблен.
- `Q-0007`/`Q-0019`/`Q-0004` — `CAP-INTAKE`; `Q-0021` — экспрессы; `Q-0014`/
  `Q-0041`/`Q-0024`/`Q-0005`/`Q-0008` — вне среза/параметры.

## Где реализовано/обеспечено
- Требования: `openspec/specs/strategy/spec.md` (`REQ-STRATEGY-001…012`).
- Контракты: `openspec/schemas/strategy-config.schema.json` (`strategy-config-v1`),
  `openspec/schemas/coverage-report.schema.json`,
  `openspec/schemas/run-manifest.schema.json`,
  `openspec/schemas/run-manifest-v2.schema.json`,
  `openspec/schemas/totals-poisson-config.schema.json`.
- Реализация:
  - `src/main/kotlin/com/example/doer/strategy/soccer/StrategyModels.kt`
    (`TeamFeatures`, `FixtureFeatures`, `FeatureSource`, `StrategyConfig`,
    `BaselineStrategyParams`, `BaselineStrategyConfig`),
    `BaselineStrategy.kt`, `StrategyJson.kt`, `BaselineStrategyConfigJson.kt`,
    `StrategyConfigJson.kt`; totals: `TotalsStrategyModels.kt`,
    `TotalsPoissonStrategy.kt`, `TotalsPoissonStrategyConfigJson.kt`;
  - `src/main/kotlin/com/example/doer/feed/soccer/internal/application/ArchiveFeatureSource.kt`
    (PIT-фичи), `ArchiveTotalsFeatureSource.kt` (PIT-фичи голов),
    `CoverageReportJson.kt`, `ArchiveCatalogSeeder.kt` (`ArchiveCsvFile`,
    `CatalogSeedResult`, `ArchiveCatalogSeeder`), `ArchiveFeedSession.kt`
    (загрузка/карантин/coverage/replay-фабрика в root-API `feed`);
  - `src/main/kotlin/com/example/doer/validate/soccer/ArchiveRunner.kt`
    (`ArchiveRunRequest`, `ArchiveRunResult`, `ArchiveRunner`),
    `ArchiveRunCli.kt`; `src/main/kotlin/com/example/doer/exec/PaperVenues.kt`;
    `src/main/kotlin/com/example/doer/ledger/internal/adapter/outbound/memory/InMemoryLedger.kt`;
    `pom.xml` — явный `mainClass=DoerApplicationKt`;
  - существующие `strategy/StrategyPort.kt`, `strategy/soccer/internal/application/StubStrategy.kt`,
    `feed/soccer/internal/application/HistoryPort.kt`, `feed/soccer/internal/application/ReplayRunner.kt`,
    `validate/internal/application/RunValidation.kt` используются без изменения поведения.
- Данные и прогоны: `data/archive/` (`README.md`, `sha256sums.txt`),
  `data/runs/README.md`.
- Тесты: `strategy/soccer/StrategyModelsTest.kt`,
  `strategy/soccer/BaselineStrategyConfigJsonTest.kt`,
  `strategy/soccer/BaselineStrategyTest.kt`,
  `strategy/soccer/BaselineStrategyIntegrationTest.kt`,
  `strategy/soccer/TotalsPoissonStrategyTest.kt`,
  `strategy/soccer/TotalsStrategyModelsTest.kt`,
  `strategy/soccer/TotalsPoissonStrategyConfigJsonTest.kt`,
  `feed/soccer/ArchiveFeatureSourceTest.kt`, `feed/soccer/ArchiveTotalsFeatureSourceTest.kt`,
  `feed/soccer/CoverageReportJsonTest.kt`,
  `validate/soccer/ArchiveCatalogSeederTest.kt`, `validate/soccer/ArchiveRunnerTest.kt`,
  `validate/soccer/ArchiveRunCliTest.kt`.

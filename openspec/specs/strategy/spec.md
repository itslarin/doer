# strategy Specification

## Purpose
Владение версионируемыми стратегиями оценки одиночных ставок: вероятностная оценка по point-in-time фичам архива, край и честный признак доказательности.

## Requirements

### Requirement: REQ-STRATEGY-001 Контракт и версия стратегии
Нормативность: MUST.
Стратегия реализует `StrategyPort`: `assess(fixtureId, quotes, asOf) -> Assessment?`
и имеет дескриптор `(name, version, producesEvidence)`; версия неизменяема и
фиксирует код/параметры. Стратегия не содержит размера ставки, лимитов, ордеров и
исполнения — это зона `CAP-STAKING`/`CAP-RISK`/`CAP-EXEC`.
Источник: `ADR-0007`, `ADR-0027`, `ADR-0030`, `J-01`, `J-07`.

#### Scenario: Оценка не содержит размера ставки
- **WHEN** стратегия возвращает `Assessment`
- **THEN** в нём нет размера ставки, лимитов или ордера
- **AND** размер появляется только в `StakingPolicy` и едином risk-гейте

#### Scenario: Версия фиксирует поведение
- **WHEN** изменены параметры или версия baseline-стратегии
- **THEN** создаётся новая версия дескриптора
- **AND** прежние прогоны сохраняют прежнюю версию в отчёте

### Requirement: REQ-STRATEGY-002 Point-in-time фичи архива
Нормативность: MUST.
Фичи baseline-стратегии — Elo команды, форма (доля очков за окно), домашний фактор
и дни отдыха — строятся только из завершённых матчей архива, результат которых
известен к `asOf` (PIT через `HistoryPort`). Внешние фиды и результаты
текущего/будущих матчей недоступны; при тех же данных и `asOf` фичи детерминированы.
Источник: `REQ-FEED-005`, `ADR-0024`, `ADR-0030`, `NFR-02`, `J-07`, `04-capability-map`.

#### Scenario: Результат текущего матча не виден до расчёта
- **WHEN** фичи запрошены на `asOf` раньше `kickoff + settlement_offset`
- **THEN** результат текущего матча и будущих матчей в фичи не входит
- **AND** учитываются только результаты, раскрытые к `asOf`

#### Scenario: Фичи детерминированы и только из архива
- **WHEN** фичи запрошены дважды с тем же `asOf` и теми же данными
- **THEN** снимок фич совпадает
- **AND** внешние источники и фиды не используются

#### Scenario: Нет истории или идентичности
- **WHEN** для события нет истории или неизвестны команды каталога
- **THEN** фичи недоступны, а стратегия возвращает `null`
- **AND** сущность не угадывается

### Requirement: REQ-STRATEGY-003 Оценка одиночной 1X2 ставки
Нормативность: MUST.
Baseline-стратегия оценивает одиночную ставку 1X2: по PIT-фичам считает
`pHome`/`pDraw`/`pAway` (сумма 1, каждая в (0,1)), выбирает не более одного исхода
с максимальным `edge = fairProb * odds − 1` по полному набору котировок выбранного
`BookmakerId` на `asOf`. Без полного рынка, фич или при `edge < min_edge` — `null`.
Источник: `J-01`, `ADR-0030`, `REQ-FEED-005`.

#### Scenario: Полный рынок и край выше порога
- **WHEN** на `asOf` есть все три котировки 1X2 выбранного `BookmakerId`, фичи известны и `edge ≥ min_edge`
- **THEN** возвращается `Assessment` с выбранным исходом, `fairProb` в (0,1) и `edge = fairProb * odds − 1`

#### Scenario: Нет полного рынка или края
- **WHEN** набор котировок 1X2 неполон, фичи недоступны или все `edge < min_edge`
- **THEN** стратегия возвращает `null`
- **AND** ставка не предлагается

#### Scenario: Не более одного исхода
- **WHEN** несколько исходов имеют положительный край выше порога
- **THEN** возвращается ровно один `Assessment` с максимальным `edge`
- **AND** остальные исходы в этом событии не предлагаются

### Requirement: REQ-STRATEGY-004 Параметры baseline без дефолта
Нормативность: MUST.
Параметры baseline (Elo initial/K/home advantage, окно и вес формы, вес и предел
дней отдыха, вероятность ничьей, `min_edge`, `BookmakerId` котировки) задаются явно
в конфигурации версии по `strategy-config-v1`; числовых значений по умолчанию в
коде нет. Отсутствие или невалидность параметров — отказ (fail closed); изменение
параметров — новая версия.
Источник: `Q-0043`, `ADR-0030`.

#### Scenario: Параметр не задан
- **WHEN** в конфигурации baseline отсутствует обязательный параметр
- **THEN** конфигурация отклоняется
- **AND** стратегия не выдаёт оценку, значение по умолчанию не подставляется

#### Scenario: Невалидный диапазон
- **WHEN** параметр вне допустимого диапазона или пуст
- **THEN** конфигурация отклоняется с типизированной ошибкой
- **AND** невалидная стратегия не запускается

#### Scenario: Значения заданы явно
- **WHEN** в paper/тестах переданы валидные параметры версии
- **THEN** стратегия применяет именно эти значения
- **AND** изменение любого параметра требует новой версии

### Requirement: REQ-STRATEGY-005 Честный producesEvidence
Нормативность: MUST.
`producesEvidence` — свойство реализации стратегии, не пользовательский флаг
конфигурации: `StubStrategy` — `false`, baseline-модель — `true`. При `false`
`ReplayReport`/`ValidationReport` явно помечают результат как не-доказательство, а
`GateM1` отказывает `NOT_EVIDENCE`. При `true` допуск всё равно определяет
`GateM1` (CLV/ROI/стресс), а не флаг.
Источник: `ADR-0010`, `REQ-VALIDATE-003`, `ADR-0030`, `J-07`.

#### Scenario: Заглушка не является доказательством
- **WHEN** прогон выполнен со `StubStrategy`
- **THEN** `producesEvidence=false`, отчёт помечен «не доказательство»
- **AND** `GateM1` отказывает с кодом `NOT_EVIDENCE`

#### Scenario: Baseline не обходит GateM1
- **WHEN** прогон baseline-стратегии не проходит CLV/ROI/стресс-критерии
- **THEN** `GateM1` отказывает с причинами и числами
- **AND** `producesEvidence=true` не является сертификатом

#### Scenario: Флаг нельзя включить конфигурацией
- **WHEN** конфигурация стратегии содержит попытку задать `producesEvidence`
- **THEN** конфигурация отклоняется по схеме
- **AND** заглушка остаётся `producesEvidence=false`

### Requirement: REQ-STRATEGY-006 Единый код в replay и validation
Нормативность: MUST.
`ReplayRunner` и `RunValidation` используют один и тот же `StrategyPort` с
PIT-данными: `ReplayReport.strategy` отражает дескриптор, а
`ValidationReport.input.strategyVersion` совпадает с версией дескриптора. Отдельной
логики принятия решения в отчёте или валидации нет; выход стратегии без
специальных случаев идёт в `StakingPolicy` и единый risk-гейт.
Источник: `ADR-0030`, `J-01`, `J-07`.

#### Scenario: Один код для replay и validation
- **WHEN** `RunValidation` выполняет базовый replay
- **THEN** используется тот же `StrategyPort`, что и в `ReplayRunner`
- **AND** `ValidationReport.input.strategyVersion` равен версии дескриптора

#### Scenario: Отчёт сохраняет дескриптор
- **WHEN** сформирован `ReplayReport`
- **THEN** `strategy` содержит имя, версию и `producesEvidence` использованной стратегии
- **AND** notice соответствует `producesEvidence`

### Requirement: REQ-STRATEGY-007 Границы MVP-0
Нормативность: MUST.
Baseline-срез ограничен MVP-0: только одиночные ставки 1X2, фичи только из архива
(без внешних фидов), без сигналов intake, композиции/экспрессов, размера ставки,
лимитов и исполнения. OU 2.5, экспрессы и сигнальные оценки вне baseline и
добавляются новой версией/плагином; стратегия не обещает прибыль.
Источник: `01-scope`, `04-capability-map`, `Q-0021`, `ADR-0030`.

#### Scenario: Только одиночная 1X2
- **WHEN** у события есть только котировки OU 2.5 или нет полного 1X2
- **THEN** baseline-стратегия возвращает `null`
- **AND** не строит экспресс или композицию из нескольких событий

#### Scenario: Нет внешних фидов
- **WHEN** baseline-стратегия оценивает событие
- **THEN** на входе только PIT-фичи архива и котировки
- **AND** внешние источники, новости и сигналы не запрашиваются

#### Scenario: Размер ставки не рождается в стратегии
- **WHEN** стратегия вернула `Assessment`
- **THEN** размер ставки определяется `StakingPolicy` и ограничивается risk-гейтом
- **AND** стратегия не создаёт ордер и не исполняет сделку

### Requirement: REQ-STRATEGY-008 Операционный прогон архива
Нормативность: MUST.
`ArchiveRunner`/`ArchiveRunCli` выполняют воспроизводимый paper-прогон одного
или нескольких сезонов с явным `strategy-config-v1`, пишут
`replay-summary.json`, `validation-report.json` (`validate-report-v1`),
`coverage-report.json` (`coverage-report-v1`) и сохраняют сырьё; БД не нужна,
Gate M1 и PIT-семантика не меняются.
Источник: `ADR-0030`, `ADR-0024`, `REQ-STRATEGY-002`,
`REQ-STRATEGY-006`, `REQ-VALIDATE-001`, `J-07`.

#### Scenario: Пакетный прогон нескольких сезонов
- **WHEN** CLI запущен с `--seasons 1920,2425` и подкаталогами `<archive-dir>/<season>/*.csv`
- **THEN** все файлы загружаются с сезоном своего подкаталога
- **AND** `ValidationReport.input.seasons` содержит оба сезона
- **AND** ставки и покрытие сохраняют атрибуцию сезона

#### Scenario: Полные артефакты прогона
- **WHEN** архивный прогон завершён с `runValidation=true`
- **THEN** в `--output-dir` записаны `replay-summary.json`,
  `validation-report.json` и `coverage-report.json`
- **AND** `validation-report.json` декодируется как `ValidationReport`
  контракта `validate-report-v1`
- **AND** сырьё сохранено в `source/` с sha256

#### Scenario: Детерминизм при повторном запуске
- **WHEN** два прогона выполнены с теми же CSV, конфигом, seed и числом реплик
- **THEN** `replay-summary.json`, `coverage-report.json` и
  `validation-report.json` (кроме системного `generated_at`) совпадают
- **AND** число ставок, P&L и вердикт Gate M1 совпадают

#### Scenario: Время генерации системное
- **WHEN** CLI запускается без параметра времени
- **THEN** `generated_at` отчётов/манифеста, `retrievedAt` и имя версии берутся
  из системного времени UTC, зафиксированного один раз на прогон
- **AND** передача устаревшего `--generated-at` завершается ошибкой
- **AND** ручной параметр времени отсутствует

#### Scenario: Индексация не меняет PIT-фичи
- **WHEN** фичи запрошены для матча на `asOf` при индексированном источнике
- **THEN** Elo/форма/отдых совпадают с пересчётом по завершённым матчам,
  известным к `asOf` и имеющим `kickoff < kickoff(current)`
- **AND** результаты текущего/будущих матчей и внешние фиды не используются

### Requirement: REQ-STRATEGY-009 Версионируемое хранение результатов прогона
Нормативность: MUST.
`ArchiveRunCli` поддерживает `--runs-dir`: каждый прогон пишет результаты в
новый подкаталог с датой и временем UTC в имени (при совпадении — суффикс
`-2`, `-3`, …), не перезаписывая прошлые версии. В версии — отчёты,
`strategy-config.json` и `run-manifest.json`; raw-сырьё не дублируется.
Источник: `ADR-0030`, `REQ-STRATEGY-008`, `NFR-01`, `J-07`.

#### Scenario: Новая версия не перезаписывает прошлую
- **WHEN** CLI запущен дважды подряд с `--runs-dir data/runs`
- **THEN** созданы два уникальных каталога с системными датой и временем в имени
  (при совпадении секунды — второй с суффиксом `-2`)
- **AND** файлы первой версии не изменены

#### Scenario: Состав версии и провенанс
- **WHEN** прогон завершён в режиме `--runs-dir`
- **THEN** в каталоге есть `replay-summary.json`, `validation-report.json`,
  `coverage-report.json`, `strategy-config.json`, `run-manifest.json`
- **AND** манифест `archive-run-manifest-v2` (в исторических версиях — v1) содержит сезоны, параметры, sha256
  входных файлов и список выходов
- **AND** `source/raw` в версии не дублируется

#### Scenario: Результаты хранятся в репозитории
- **WHEN** выполнены прогоны полного архива
- **THEN** версии лежат в `data/runs/<timestamp>/` и доступны для сравнения
- **AND** прошлые версии сохраняются при добавлении новых

### Requirement: REQ-STRATEGY-010 StakingPolicy по имени в архивном прогоне
Нормативность: MUST.
`ArchiveRunCli` выбирает `StakingPolicy` по имени и явным параметрам через
`AccountStakingPolicyConfig` и `DefaultStakingPolicyFactory`; одна политика
используется в replay, validation и сайте/стрессе. Неизвестная политика или
невалидные параметры отклоняются до загрузки архива; манифест
`archive-run-manifest-v2` фиксирует `staking_policy{name,version,params}`.
Источник: `ADR-0030`, `ADR-0027`, `REQ-STAKING-001`, `REQ-STAKING-002`,
`REQ-STRATEGY-008`.

#### Scenario: Политика задаётся по имени и параметрам
- **WHEN** CLI запущен с `--staking-policy flat-fraction --staking-version v2 --staking-param fraction_of_available=0.02`
- **THEN** прогон использует `FlatStakingPolicy` с долей 0.02 и версией `v2`
- **AND** манифест версии содержит `staking_policy{name,version,params}`
- **AND** `replay-summary.json` содержит имя и версию политики

#### Scenario: Неизвестная политика или невалидные параметры
- **WHEN** указано неизвестное имя политики, неполный набор параметров или значение вне диапазона
- **THEN** запуск завершается ошибкой до загрузки архива
- **AND** каталог версии/вывода не создаётся

#### Scenario: Устаревший `--staking-fraction`
- **WHEN** команда передаёт `--staking-fraction`
- **THEN** CLI отклоняет флаг с подсказкой использовать `--staking-policy`/`--staking-param`
- **AND** значение не подставляется молча

#### Scenario: Одна политика на всех этапах
- **WHEN** прогон выполняется с заданной политикой
- **THEN** `ReplayRunner`, `RunValidation` и `SizingStress` получают один и тот же
  registry политики
- **AND** метрики отчёта согласованы с выбранными параметрами

### Requirement: REQ-STRATEGY-011 PIT-фичи голов и Poisson-оценка тотала 2.5
Нормативность: MUST.
`totals-poisson-ou25` оценивает одиночную `OU_2_5` по PIT-фичам голов и
независимому Poisson: один исход с максимальным краем по полному рынку
выбранного `BookmakerId` или `null`. `producesEvidence=true`; допуск даёт
только `GateM1`.
Источник: `ADR-0030`, `REQ-STRATEGY-002`, `REQ-STRATEGY-005`,
`REQ-FEED-005`, `J-01`, `J-07`.

#### Scenario: PIT-граница голов
- **WHEN** фичи запрошены на `asOf` раньше раскрытия результата текущего матча
  или при позднем `asOf`
- **THEN** текущий и будущие матчи в окно команды и средний тотал лиги не входят
- **AND** учитываются только завершённые матчи с `kickoff < kickoff(current)`,
  раскрытые к `asOf`, с непустыми голами, последние `window_matches` по команде
  и матчи той же `leagueCode` для среднего лиги

#### Scenario: Формула и выбор исхода
- **WHEN** фичи и полный рынок `OU_2_5` выбранного `BookmakerId` доступны и
  максимальный край не ниже `min_edge`
- **THEN** при `base = leagueAverageGoals/2`,
  `attack_i = ((goalsFor_i + k*base)/(matches_i + k))/base`,
  `defense_i = ((goalsAgainst_i + k*base)/(matches_i + k))/base`,
  `λ_home = base*attack_home*defense_away*homeFactor`,
  `λ_away = base*attack_away*defense_home`,
  `P(UNDER 2.5) = exp(-λ_total)*(1 + λ_total + λ_total²/2)`,
  `P(OVER 2.5) = 1 − P(UNDER 2.5)` вероятности лежат в (0,1) и дают в сумме 1
- **AND** по последней котировке каждой стороны на `asOf` возвращается один
  `Assessment` с исходом максимального `edge = fairProb * odds − 1`

#### Scenario: Недостаточно данных или края
- **WHEN** нет истории лиги, отсутствует фича команды/полный рынок `OU_2_5`,
  котировки относятся к другому букмекеру или все `edge < min_edge`
- **THEN** стратегия возвращает `null`
- **AND** ставка не предлагается; для отсутствующей истории команды при
  `smoothing_matches > 0` атака/защита равны среднему лиги

#### Scenario: Только OU 2.5 и честный producesEvidence
- **WHEN** у события есть только котировки 1X2 или стратегия вернула оценку
- **THEN** стратегия не оценивает 1X2 и возвращает `null` без полного `OU_2_5`
- **AND** `producesEvidence=true` не является сертификатом и не обходит
  CLV/ROI/стресс-проверки `GateM1`

### Requirement: REQ-STRATEGY-012 Параметры и конфигурация totals-стратегии
Нормативность: MUST.
Параметры `totals-poisson-ou25` задаются явно в `strategy-config-v1` по
схеме `totals-poisson-config.schema.json`, без дефолтов и
`produces_evidence` (`Q-0048`). Невалидная или неизвестная конфигурация
отклоняется до загрузки архива; CLI и `ArchiveRunner` выбирают стратегию и
PIT-источник по `descriptor.name`; имя/версия есть в отчётах.
Источник: `ADR-0030`, `Q-0048`, `REQ-STRATEGY-004`, `REQ-STRATEGY-008`.

#### Scenario: Явные параметры и машиночитаемая схема
- **WHEN** totals-конфигурация декодируется и кодируется повторно
- **THEN** результат детерминирован, совпадает с исходными значениями и
  соответствует ключам `totals-poisson-config.schema.json`
- **AND** в JSON нет поля `produces_evidence`

#### Scenario: Невалидная или неизвестная конфигурация
- **WHEN** отсутствует обязательный параметр, значение вне диапазона или
  `descriptor.name` не соответствует известной стратегии
- **THEN** CLI завершается ошибкой до создания каталога версии и загрузки
  архива
- **AND** значение по умолчанию не подставляется

#### Scenario: Выбор стратегии в архивном прогоне
- **WHEN** CLI запущен с totals-конфигурацией
- **THEN** `ArchiveRunner` использует `TotalsPoissonStrategy` и
  `ArchiveTotalsFeatureSource`
- **AND** `ReplayReport`/`ValidationReport`/манифест отражают
  `totals-poisson-ou25` и версию из конфигурации; baseline-конфигурация
  продолжает работать без изменений

### Requirement: REQ-STRATEGY-013 Контракт баскетбольной стратегии и producesEvidence
Нормативность: MUST.
Вид спорта: `basketball` (`MVP-0b`, `ADR-0050`). Есть `BasketballStrategyPort` с
`descriptor`, `priceSource`, `assess` и `entryPrice`. `BasketballAssessment`
содержит `BasketballMarketKey`, допустимый `Selection`, `fairProb` в `(0,1)`,
`edge = fairProb × odds − 1`; ставок/лимитов/ордеров нет. `producesEvidence` —
свойство реализации. Реализации: `stub-basketball-home-ml` (`false`) и
`basketball-totals-pace-ou` (`true`).
Источник: `ADR-0047`, `ADR-0050`, `Q-0056`, `REQ-STRATEGY-001/005`.

#### Scenario: Заглушка возвращает оценку HOME на ML
- **WHEN** на `asOf` есть полная котировка `ML` у `quote_bookmaker`
- **THEN** `stub-basketball-home-ml` возвращает `BasketballAssessment` с ключом `BasketballMarketKey(ML, FT, null)`, `HOME`, `fairProb` в `(0,1)` и `edge = fairProb × odds − 1`
- **AND** `producesEvidence=false`, `priceSource=quote_bookmaker`, а в оценке нет ставки/лимитов/ордера

#### Scenario: Нет полной котировки
- **WHEN** у выбранного букмекера отсутствует полная 2-way котировка `ML` на `asOf`
- **THEN** стратегия возвращает `null`
- **AND** ставка не предлагается, значение по умолчанию не подставляется

#### Scenario: producesEvidence нельзя включить конфигурацией
- **WHEN** конфигурация стратегии пытается задать `produces_evidence=true`
- **THEN** конфигурация отклоняется по схеме
- **AND** заглушка остаётся `producesEvidence=false`

### Requirement: REQ-STRATEGY-014 Явная конфигурация и выбор баскетбольной стратегии в прогоне
Нормативность: MUST.
Вид спорта: `basketball` (`MVP-0b`, `ADR-0050`). Параметры задаются явно в
`basketball-strategy-config-v1` (openspec/schemas/basketball-strategy-config.schema.json):
`descriptor{name, version}`, `quote_bookmaker`, `params`; без дефолтов и
`produces_evidence`. Невалидная конфигурация отклоняется до загрузки архива и
создания каталога вывода; раннер выбирает стратегию по `descriptor.name`,
дескриптор и `quote_bookmaker` попадают в отчёт.
Источник: `ADR-0047` (п. 1, 6), `ADR-0050`, `Q-0056`, `REQ-STRATEGY-004`,
`REQ-STRATEGY-012`.

#### Scenario: Детерминированный round-trip конфигурации
- **WHEN** валидная конфигурация заглушки декодируется и кодируется повторно
- **THEN** результат детерминирован, совпадает с исходными значениями и соответствует `basketball-strategy-config.schema.json`
- **AND** в JSON нет поля `produces_evidence`, параметры `params` — пустой объект

#### Scenario: Неизвестная или невалидная конфигурация
- **WHEN** отсутствует `quote_bookmaker`, `descriptor.name` неизвестен или `params` содержит лишний параметр
- **THEN** CLI/раннер завершается ошибкой до загрузки архива
- **AND** каталог вывода не создаётся, значение по умолчанию не подставляется

#### Scenario: Дескриптор в отчёте
- **WHEN** прогон выполнен с конфигурацией заглушки
- **THEN** отчёт содержит `strategy{name, version, produces_evidence}` и `quote_bookmaker` из конфигурации
- **AND** отчёт помечен как не-доказательство

### Requirement: REQ-STRATEGY-015 PIT-модель вероятности баскетбольного тотала
Нормативность: MUST.
Вид спорта: `basketball` (`MVP-0b`, `ADR-0050`). `basketball-totals-pace-ou`
оценивает полуцелые `Totals` по PIT-фичам: средние очки за/против команд за
`window_matches` со сглаживанием `shrinkage_matches` к среднему лиги; только
завершённые матчи с результатом, раскрытым к `asOf` с offset.
`μ = ((avgForHome+avgAgainstAway)/2 + (avgForAway+avgAgainstHome)/2) × home_factor`;
`P(OVER)=1−Φ((line−μ)/sigma)`, `P(UNDER)=1−P(OVER)`; без истории/линии — `null`.
Источник: `ADR-0047`, `ADR-0050`, `Q-0056`, `REQ-FEED-014`.

#### Scenario: PIT-граница фич
- **WHEN** фичи запрошены на `asOf` раньше раскрытия результата предыдущего матча
- **THEN** его результат не входит в окно команды и среднее лиги
- **AND** текущий/будущие матчи не входят в фичи

#### Scenario: Формула и выбор стороны
- **WHEN** доступны PIT-фичи и полуцелая линия `Totals` с `P(OVER)` в `(0,1)`
- **THEN** `edgeOver = P(OVER) × overOdds − 1`, `edgeUnder = P(UNDER) × underOdds − 1`; выбирается сторона с максимальным `edge ≥ min_edge`
- **AND** при `edge < min_edge`, отсутствии истории или целой линии возвращается `null`

### Requirement: REQ-STRATEGY-016 Консенсусная входная цена баскетбольного тотала
Нормативность: MUST.
Вид спорта: `basketball` (`MVP-0b`, `ADR-0050`). Для события выбирается
полуцелая линия `Totals` с максимумом различных букмекеров с полной 2-way
котировкой (тай-брейк — ближе к медиане линий, затем каноническая строка),
требуется ≥ `min_consensus_bookmakers`. Входная цена стороны — равновесное
среднее сырых decimal-кэфов на линии (scale 6 HALF_UP), источник `MARKET_AVG`.
Нет подходящей линии — ставка пропускается, ранний прематч не синтезируется.
Источник: `ADR-0047`, `ADR-0050`, `Q-0056`, `Q-0052`, `REQ-STRATEGY-013`.

#### Scenario: Линия с максимальным покрытием
- **WHEN** на событии есть полуцелые линии с разным числом книг
- **THEN** выбирается линия с наибольшим числом книг, тай-брейк — ближе к медиане линий, затем каноническая строка
- **AND** `overOdds`/`underOdds` — среднее сырых кэфов книг этой линии, `priceSource=MARKET_AVG`

#### Scenario: Нет линии или мало книг
- **WHEN** число книг на выбранной линии меньше `min_consensus_bookmakers` или полуцелой линии нет
- **THEN** `entryPrice`/`assess` возвращают `null`
- **AND** ставка не предлагается, другой источник цены не подставляется

#### Scenario: Максимальный охват
- **WHEN** `min_consensus_bookmakers=1`
- **THEN** оцениваются все события с полуцелой линией `Totals` (в архиве 2025-26 — 962 из 963)
- **AND** событие без полуцелой линии пропускается

### Requirement: REQ-STRATEGY-017 Явная конфигурация и интеграция стратегии баскетбольного тотала
Нормативность: MUST.
Вид спорта: `basketball` (`MVP-0b`, `ADR-0050`). Параметры задаются явно в
`basketball-totals-strategy-config-v1` по схеме
`openspec/schemas/basketball-totals-strategy-config.schema.json`:
`descriptor{name,version}` и шесть параметров модели/консенсуса; без дефолтов и
`produces_evidence`. Невалидная конфигурация отклоняется до загрузки
архива/создания вывода; раннер/CLI выбирают стратегию по `descriptor.name` и
цену у стратегии; в отчёте `quote_bookmaker=MARKET_AVG`.
Источник: `ADR-0047`, `ADR-0050`, `Q-0056`.

#### Scenario: Явные параметры и отказ от дефолтов
- **WHEN** декодируется валидная конфигурация тотала
- **THEN** round-trip детерминирован, значения совпадают со схемой
- **AND** отсутствие/лишний параметр, `produces_evidence` или значение вне диапазона отклоняются до загрузки архива

#### Scenario: Цена входа у стратегии
- **WHEN** paper-прогон выполнен с конфигурацией `basketball-totals-pace-ou`
- **THEN** ставка использует `entryPrice` консенсуса `MARKET_AVG`, `LegIntent.market` — `basketball:totals:ft:<line>`
- **AND** отчёт содержит `quote_bookmaker=MARKET_AVG`, остаётся `research_only=true`, `gate_m1_evidence=false`, `certificate=null`

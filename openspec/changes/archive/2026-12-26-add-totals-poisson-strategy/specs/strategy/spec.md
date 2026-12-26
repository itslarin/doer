# strategy Specification

## ADDED Requirements

### Requirement: REQ-STRATEGY-011 PIT-фичи голов и Poisson-оценка тотала 2.5
Нормативность: MUST.
`totals-poisson-ou25` оценивает одиночную `OU_2_5` по PIT-фичам голов и
независимому Poisson: один исход с максимальным краем по полному рынку
выбранного `BookmakerId` или `null`. `producesEvidence=true`; допуск даёт
только `GateM1`.
Источник: `ADR-0045`, `ADR-0030`, `REQ-STRATEGY-002`, `REQ-STRATEGY-005`,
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
Источник: `ADR-0045`, `Q-0048`, `REQ-STRATEGY-004`, `REQ-STRATEGY-008`.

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

# feed Specification

## ADDED Requirements

### Requirement: REQ-FEED-008 Порт рыночных линий `latest` и `history`
Нормативность: MUST.
Порт `MarketLinePort` предоставляет `latest` (последняя линия на `asOf`) и
`history` (тики в `[from, to]`) для `FixtureId`, `BookmakerId`, `LineMarket`
(`X1X2`/`AH`/`OU`); результат `MarketLine` содержит полный набор исходов и
`at` — время исполнимой линии (архив — `ts_utc`, без `observedAt`). Тики позже
границы, устаревшие при `maxAge` и интерполяция запрещены; live-адаптера нет
(`ADR-0013`).
Источник: `ADR-0041`, `Q-0045`, `REQ-FEED-005`.

#### Scenario: Последняя линия на момент T
- **WHEN** запрошен `latest` для события/рынка на `asOf = T`
- **THEN** возвращается последняя линия с `at <= T` (по одному букмекеру или
  последняя по каждому букмекеру, если фильтр не задан)
- **AND** тики с `at > T` не возвращаются

#### Scenario: История линии за период
- **WHEN** запрошен `history` для события/рынка в `[from, to]`
- **THEN** возвращаются все тики в замкнутом диапазоне в хронологическом порядке
- **AND** пропущенные значения не интерполируются

#### Scenario: `asOf` — время исполнимой линии
- **WHEN** исторический тик имеет `ts_utc <= asOf`
- **THEN** он возвращается с `at = ts_utc` как линия, исполнимая в этот момент
- **AND** отдельный `observedAt`/`availableAt` не запрашивается и не возвращается

#### Scenario: Устаревание и будущий live-адаптер
- **WHEN** в `latest` задан `maxAge` и линия старше границы
- **THEN** она не включается в ответ
- **AND** live-адаптер, реализующий тот же порт, отсутствует в сборке до
  прохождения Gate M1 (`ADR-0013`)

### Requirement: REQ-FEED-009 Исторический Parquet-адаптер архива движения линий
Нормативность: MUST.
Исторический адаптер `MarketLinePort` читает `data/archive-movement/` (корень и
`rest/`): `odds_1x2/ah/ou.parquet`; новое хранилище и копии сырья не создаются.
`bookmaker` → `BookmakerId`, `suspended != 0` и невалидные коэффициенты
отбрасываются; `FixtureId.value` — числовой `match_id` архива до маппинга
`CAP-CATALOG`. `PricePort`/`HistoryPort`, CSV, `ArchiveRunCli`, `Market` и
денежные capability не меняются.
Источник: `ADR-0041`, `ADR-0038`, `ADR-0039`, `Q-0045`.

#### Scenario: Обе части архива
- **WHEN** запрошена линия события из среза или из `rest/`
- **THEN** адаптер читает соответствующую часть `data/archive-movement/`
- **AND** возвращает `at` из `ts_utc` без копирования Parquet в новое хранилище

#### Scenario: Рынки и линия
- **WHEN** запрошены `X1X2`, `AH` или `OU`
- **THEN** для `X1X2` `line = null` и исходы `HOME`/`DRAW`/`AWAY`
- **AND** для `AH`/`OU` возвращается значение линии и исходы
  `HOME`/`AWAY` или `OVER`/`UNDER` соответственно

#### Scenario: Невалидные и приостановленные тики
- **WHEN** тик имеет `suspended != 0` или неполный/невалидный коэффициент
- **THEN** тик не включается в `latest` и `history`
- **AND** остальные тики события не меняются

#### Scenario: Границы существующих контрактов
- **WHEN** адаптер добавлен в сборку
- **THEN** CSV-адаптер, `ArchiveRunCli`, `PricePort`/`HistoryPort`, `Market`,
  Gate M1 и `PolicyCertificate` не меняются

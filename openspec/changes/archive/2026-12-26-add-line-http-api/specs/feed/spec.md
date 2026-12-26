# feed Specification

## ADDED Requirements

### Requirement: REQ-FEED-010 Read-only HTTP API рыночных линий
Нормативность: MUST.
Read-only HTTP API над `MarketLinePort`: `GET /api/lines/latest` и
`GET /api/lines/history` с параметрами из контракта `ADR-0044`. Ответ
`{"lines":[...]}` с `fixture_id`/`bookmaker_id`/`market`/`line`/`at`/`odds`
(decimal-строки; пусто — 200 `{"lines":[]}`), ошибка — 400 `{"error":"..."}`.
Записи нет; auth/rate limit вне среза.
Источник: `ADR-0044`, `ADR-0041`, `REQ-FEED-008`.

#### Scenario: Последняя линия по HTTP
- **WHEN** клиент запрашивает `latest` с корректными `fixtureId`, `market`,
  `asOf`
- **THEN** ответ `200 {"lines":[...]}` содержит поля
  `fixture_id`/`bookmaker_id`/`market`/`line`/`at`/`odds`
- **AND** значения `odds` и `line` переданы decimal-строками

#### Scenario: История и пустой результат
- **WHEN** клиент запрашивает `history` за корректный диапазон
- **THEN** ответ содержит тики в `{"lines":[...]}`
- **AND** при отсутствии тиков возвращается `200 {"lines":[]}`

#### Scenario: Некорректный запрос
- **WHEN** параметр отсутствует, рынок неизвестен, время не ISO-8601 или
  `line` передан для `X1X2`
- **THEN** ответ `400 {"error":"..."}` без изменения состояния сервиса

### Requirement: REQ-FEED-011 Батч-история линий
Нормативность: MUST.
`MarketLineBatchSource.historyBatch` возвращает историю линий по набору
`FixtureId` с той же PIT-семантикой, что `MarketLinePort.history` (замкнутый
`[from, to]`, без будущих тиков и интерполяции, опциональный `line`).
`ParquetMarketLineAdapter` реализует батч; `LineObservationSource` использует
его чанками, если порт его реализует, иначе откатывается на `history` по одному
событию; результаты наблюдений эквивалентны.
Источник: `ADR-0044`, `ADR-0042`, `REQ-FEED-008`.

#### Scenario: Батч эквивалентен одиночным запросам
- **WHEN** запрошен `historyBatch` для набора событий
- **THEN** для каждого события результат совпадает с `history` за тот же
  диапазон и фильтр линии
- **AND** тики возвращаются в хронологическом порядке

#### Scenario: Fallback без батч-порта
- **WHEN** `LineObservationSource` получает порт без `MarketLineBatchSource`
- **THEN** он вызывает `history` по каждому событию
- **AND** формирует те же наблюдения и компаратор

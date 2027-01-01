# basketball-feed Specification (DEPRECATED)

> **DEPRECATED (`ADR-0050`):** capability `CAP-BASKETBALL-FEED` упразднена; требования
> перенесены в общие capability. См. статусы требований ниже; файл сохранён
> для истории ID.

## Purpose
Собственный feed-адаптер баскетбольного среза `MVP-0b`: неизменяемое сырьё
Odds-API.io 2025-26 с provenance и атрибуцией CC BY 4.0, point-in-time закрывающие
котировки и результаты NBA, карантин и отчёт покрытия/пригодности к
исследовательскому консенсусному CLV.

## Requirements

### Requirement: REQ-BASKETBALL-FEED-001 Адаптер архива Odds-API.io, provenance и атрибуция
Нормативность: MUST.
Статус: deprecated → `REQ-FEED-013` (`ADR-0050`).
Адаптер читает неизменённые `events.csv`/`closing_odds.csv` Odds-API.io 2025-26 v1.1.0 только для NBA. Сырьё хранится с sha256, URL, версией, CC BY 4.0 и атрибуцией Odds-API.io в README/ATTRIBUTION и отчётах; `parserVersion=basketball-odds-api-v1`. Неизвестная схема отклоняет файл; невалидные строки — в карантин; загрузка идемпотентна.
Источник: `ADR-0047` (п. 5, 6), `Q-0050`, `Q-0051`, `REQ-FEED-001`,
`REQ-FEED-002`, `REQ-FEED-006`.

#### Scenario: Отбор NBA и провенанс с атрибуцией
- **WHEN** загружается сырьё, содержащее Football/NBA/NHL, с корректными `events.csv` и `closing_odds.csv`
- **THEN** в баскетбольный набор попадают только 963 события NBA и их котировки, строки других видов спорта/лиг учтены как отфильтрованные
- **AND** provenance содержит sha256, URL, версию v1.1.0, лицензию CC BY 4.0 и точный текст атрибуции «Closing odds data from Odds-API.io (https://odds-api.io/historical-odds-api), licensed under CC BY 4.0.»

#### Scenario: Неизвестная схема
- **WHEN** в CSV отсутствует обязательная колонка или заголовок не соответствует data dictionary
- **THEN** загрузка файла отклоняется целиком до записи
- **AND** частично загруженных записей не возникает

#### Scenario: Невалидная строка и карантин
- **WHEN** строка имеет неполную 2-way котировку, коэффициент ≤ 1, overround 2-way вне 1.0–1.25, четвертную/пустую линию, `shootout=true`, дубликат ключа `event_id/bookmaker/market` или несовпадение счёта/результата с `events`
- **THEN** строка помещается в карантин с типизированной причиной
- **AND** остальные валидные строки не меняются, значение по умолчанию не подставляется

#### Scenario: Идемпотентная повторная загрузка
- **WHEN** то же сырьё с той же контрольной суммой загружается повторно
- **THEN** дубликаты котировок/событий не создаются
- **AND** прежние производные записи и атрибуция сохраняются

### Requirement: REQ-BASKETBALL-FEED-002 PIT закрытия, нормализация котировок и результатов
Нормативность: MUST.
Статус: deprecated → `REQ-FEED-014` (`ADR-0050`).
`closing_odds` NBA нормализуется в `BasketballQuote` с `CLOSING`, `odds>1`, `asOf=kickoff_utc`, `asOfKnown=true`; `PREMATCH` не создаётся. `events.csv` даёт `BasketballResult` (финальный счёт с OT). PIT: котировка видна при `asOf <= T`; результат — не раньше `kickoff + settlement_offset_hours` (offset явный), до срока `PENDING`.
Источник: `ADR-0047` (п. 5, 6, 8), `Q-0050`, `Q-0051`, `REQ-FEED-003`,
`REQ-FEED-005`, `REQ-FEED-012`.

#### Scenario: Закрывающий снимок и PIT-граница
- **WHEN** котировки запрошены на `asOf` раньше `kickoff`, равный `kickoff` или позже
- **THEN** до `kickoff` закрывающий снимок не возвращается
- **AND** при `asOf >= kickoff` возвращается `CLOSING` с `asOf = kickoff` и полным набором исходов рынка

#### Scenario: Результат недоступен до settlement offset
- **WHEN** результат запрошен на момент `T < kickoff + settlement_offset_hours`
- **THEN** возвращается `PENDING`/отсутствие результата, матч не считается выигрышем/проигрышем
- **AND** при `T >= kickoff + settlement_offset_hours` доступен финальный счёт включая OT; счёт из `closing_odds` не просвечивает через котировки

#### Scenario: Нормализация рынков и линий
- **WHEN** строка `ML`/`Spread`/`Totals` валидна
- **THEN** `Spread` маппится как handicap домашней команды, `Totals` — как линия тотала, исходы — `HOME`/`AWAY` или `OVER`/`UNDER`
- **AND** линия целая/`.5` канонизируется, `parserVersion=basketball-odds-api-v1`

#### Scenario: Матч без regulation-счёта
- **WHEN** у события отсутствует `home_score_regulation`/`away_score_regulation`
- **THEN** событие и его финальный счёт загружаются, FT-расчёт возможен
- **AND** отсутствие regulation-счёта не подменяет FT-счёт

### Requirement: REQ-BASKETBALL-FEED-003 Покрытие и пригодность к консенсусному CLV
Нормативность: MUST.
Статус: deprecated → `REQ-FEED-015` (`ADR-0050`).
Отчёт `basketball-coverage-report-v1` (openspec/schemas/basketball-coverage-report.schema.json) содержит provenance/атрибуцию, `rows` сезон×рынок×букмекер, `consensus` и `exclusions`. Группа — событие + `BasketballMarketKey` (та же линия) с полной 2-way котировкой ≥3 букмекеров. Покрытие считается из принятых строк, не из `coverage.csv`; Pinnacle не требуется.
Источник: `ADR-0047` (п. 9), `Q-0052`, `REQ-FEED-007`, `REQ-VALIDATE-006`.

#### Scenario: Группа ≥3 букмекеров на одной линии
- **WHEN** у события NBA, рынка и одной линии есть полные 2-way котировки трёх и более разных букмекеров
- **THEN** событие пригодно для консенсусного CLV по этому рынку/линии
- **AND** котировки букмекеров с другой линией не входят в группу и учитываются отдельно

#### Scenario: Покрытие по букмекеру, рынку и сезону
- **WHEN** у букмекера нет строк `TOTALS` в сезоне
- **THEN** в `rows` для него есть строка с нулевым покрытием по `TOTALS`
- **AND** `consensus`/`exclusions` показывают долю событий без группы и причину исключения (`FEWER_THAN_3_BOOKMAKERS_ON_SAME_LINE`/`INCOMPLETE_TWO_WAY_QUOTE`)

#### Scenario: Метрика без Pinnacle
- **WHEN** в архиве нет Pinnacle
- **THEN** отчёт всё равно формирует покрытие по консенсусу ≥3 букмекеров на одной линии
- **AND** в отчёте нет подмены эталона Pinnacle/одиночным букмекером

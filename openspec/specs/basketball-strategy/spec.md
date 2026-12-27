# basketball-strategy Specification

## Purpose
Собственный контракт баскетбольной стратегии `MVP-0b`: версионируемая оценка
одиночной ставки по явной конфигурации без дефолтов, честный `producesEvidence` и
заглушка для сквозного paper-прогона; содержательная модель и фичи отложены в
`Q-0056`.

## Requirements

### Requirement: REQ-BASKETBALL-STRATEGY-001 Контракт баскетбольной стратегии и producesEvidence
Нормативность: MUST.
Есть свой `BasketballStrategyPort` и дескриптор `(name, version, producesEvidence)`. `BasketballAssessment` содержит `BasketballMarketKey`, допустимый `Selection`, `fairProb` в `(0,1)`, `edge = fairProb × odds − 1`; ставки/лимитов/ордеров нет. `producesEvidence` — свойство реализации; реализация — заглушка `stub-basketball-home-ml` (`false`); модель — `Q-0056`.
Источник: `ADR-0047` (п. 4, 6), `Q-0054`, `Q-0056`, `REQ-STRATEGY-001`,
`REQ-STRATEGY-005`, `ADR-0015`.

#### Scenario: Заглушка возвращает оценку HOME на ML
- **WHEN** на `asOf` есть полная котировка `ML` у `quote_bookmaker`
- **THEN** `stub-basketball-home-ml` возвращает `BasketballAssessment` с ключом `BasketballMarketKey(ML, FT, null)`, `HOME`, `fairProb` в `(0,1)` и `edge = fairProb × odds − 1`
- **AND** `producesEvidence=false`, а в оценке нет ставки/лимитов/ордера

#### Scenario: Нет полной котировки
- **WHEN** у выбранного букмекера отсутствует полная 2-way котировка `ML` на `asOf`
- **THEN** стратегия возвращает `null`
- **AND** ставка не предлагается, значение по умолчанию не подставляется

#### Scenario: producesEvidence нельзя включить конфигурацией
- **WHEN** конфигурация стратегии пытается задать `produces_evidence=true`
- **THEN** конфигурация отклоняется по схеме
- **AND** заглушка остаётся `producesEvidence=false`

### Requirement: REQ-BASKETBALL-STRATEGY-002 Явная конфигурация и выбор стратегии в прогоне
Нормативность: MUST.
Параметры задаются явно в `basketball-strategy-config-v1` (design/basketball-strategy-config.schema.json): `descriptor{name, version}`, `quote_bookmaker`, `params`; без дефолтов и `produces_evidence`. Невалидная конфигурация отклоняется до загрузки архива и создания каталога вывода; раннер выбирает стратегию по `descriptor.name`, дескриптор и `quote_bookmaker` попадают в отчёт.
Источник: `ADR-0047` (п. 1, 6), `Q-0056`, `REQ-STRATEGY-004`,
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

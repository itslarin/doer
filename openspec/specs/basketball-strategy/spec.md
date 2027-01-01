# basketball-strategy Specification (DEPRECATED)

> **DEPRECATED (`ADR-0050`):** capability `CAP-BASKETBALL-STRATEGY` упразднена; требования
> перенесены в общие capability. См. статусы требований ниже; файл сохранён
> для истории ID.

## Purpose
Собственный контракт баскетбольной стратегии `MVP-0b`: версионируемая оценка
одиночной ставки по явной конфигурации без дефолтов, честный `producesEvidence` и
заглушка и содержательная стратегия тотала `basketball-totals-pace-ou` (`Q-0056` закрыт).

## Requirements

### Requirement: REQ-BASKETBALL-STRATEGY-001 Контракт баскетбольной стратегии и producesEvidence
Нормативность: MUST.
Статус: deprecated → `REQ-STRATEGY-013` (`ADR-0050`).
Есть `BasketballStrategyPort` с `descriptor`, `priceSource`, `assess` и `entryPrice`. `BasketballAssessment` содержит `BasketballMarketKey`, допустимый `Selection`, `fairProb` в `(0,1)`, `edge = fairProb × odds − 1`; ставок/лимитов/ордеров нет. `producesEvidence` — свойство реализации. Реализации: `stub-basketball-home-ml` (`false`) и `basketball-totals-pace-ou` (`true`).
Источник: `ADR-0047`, `Q-0056`, `REQ-STRATEGY-001/005`.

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

### Requirement: REQ-BASKETBALL-STRATEGY-002 Явная конфигурация и выбор стратегии в прогоне
Нормативность: MUST.
Статус: deprecated → `REQ-STRATEGY-014` (`ADR-0050`).
Параметры задаются явно в `basketball-strategy-config-v1` (openspec/schemas/basketball-strategy-config.schema.json): `descriptor{name, version}`, `quote_bookmaker`, `params`; без дефолтов и `produces_evidence`. Невалидная конфигурация отклоняется до загрузки архива и создания каталога вывода; раннер выбирает стратегию по `descriptor.name`, дескриптор и `quote_bookmaker` попадают в отчёт.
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

### Requirement: REQ-BASKETBALL-STRATEGY-003 PIT-модель вероятности тотала
Нормативность: MUST.
Статус: deprecated → `REQ-STRATEGY-015` (`ADR-0050`).
`basketball-totals-pace-ou` оценивает полуцелые `Totals` по PIT-фичам:
средние очки за/против команд за `window_matches` со сглаживанием
`shrinkage_matches` к среднему лиги; только завершённые матчи с результатом,
раскрытым к `asOf` с offset. `μ = ((avgForHome+avgAgainstAway)/2 +
(avgForAway+avgAgainstHome)/2) × home_factor`; `P(OVER)=1−Φ((line−μ)/sigma)`,
`P(UNDER)=1−P(OVER)`; без истории/линии — `null`.
Источник: `ADR-0047`, `Q-0056`, `REQ-BASKETBALL-FEED-002`.

#### Scenario: PIT-граница фич
- **WHEN** фичи запрошены на `asOf` раньше раскрытия результата предыдущего матча
- **THEN** его результат не входит в окно команды и среднее лиги
- **AND** текущий/будущие матчи не входят в фичи

#### Scenario: Формула и выбор стороны
- **WHEN** доступны PIT-фичи и полуцелая линия `Totals` с `P(OVER)` в `(0,1)`
- **THEN** `edgeOver = P(OVER) × overOdds − 1`, `edgeUnder = P(UNDER) × underOdds − 1`; выбирается сторона с максимальным `edge ≥ min_edge`
- **AND** при `edge < min_edge`, отсутствии истории или целой линии возвращается `null`

### Requirement: REQ-BASKETBALL-STRATEGY-004 Консенсусная входная цена тотала
Нормативность: MUST.
Статус: deprecated → `REQ-STRATEGY-016` (`ADR-0050`).
Для события выбирается полуцелая линия `Totals` с максимумом различных
букмекеров с полной 2-way котировкой (тай-брейк — ближе к медиане линий, затем
каноническая строка), требуется ≥ `min_consensus_bookmakers`. Входная цена
стороны — равновесное среднее сырых decimal-кэфов на линии (scale 6 HALF_UP),
источник `MARKET_AVG`. Нет подходящей линии — ставка пропускается, ранний
прематч не синтезируется.
Источник: `ADR-0047`, `Q-0056`, `Q-0052`, `REQ-BASKETBALL-STRATEGY-001`.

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

### Requirement: REQ-BASKETBALL-STRATEGY-005 Явная конфигурация и интеграция стратегии тотала
Нормативность: MUST.
Статус: deprecated → `REQ-STRATEGY-017` (`ADR-0050`).
Параметры задаются явно в `basketball-totals-strategy-config-v1` по схеме
`openspec/schemas/basketball-totals-strategy-config.schema.json`: `descriptor{name,version}` и
шесть параметров модели/консенсуса; без дефолтов и `produces_evidence`.
Невалидная конфигурация отклоняется до загрузки архива/создания вывода;
раннер/CLI выбирают стратегию по `descriptor.name` и цену у стратегии; в
отчёте `quote_bookmaker=MARKET_AVG`.
Источник: `ADR-0047`, `Q-0056`.

#### Scenario: Явные параметры и отказ от дефолтов
- **WHEN** декодируется валидная конфигурация тотала
- **THEN** round-trip детерминирован, значения совпадают со схемой
- **AND** отсутствие/лишний параметр, `produces_evidence` или значение вне диапазона отклоняются до загрузки архива

#### Scenario: Цена входа у стратегии
- **WHEN** paper-прогон выполнен с конфигурацией `basketball-totals-pace-ou`
- **THEN** ставка использует `entryPrice` консенсуса `MARKET_AVG`, `LegIntent.market` — `basketball:totals:ft:<line>`
- **AND** отчёт содержит `quote_bookmaker=MARKET_AVG`, остаётся `research_only=true`, `gate_m1_evidence=false`, `certificate=null`

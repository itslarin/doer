# add-basketball-totals-strategy

## Why
`Q-0056` оставлял содержательную баскетбольную стратегию `MVP-0b` открытой:
есть только контракт и заглушка `stub-basketball-home-ml`. Нужен первый реальный
PIT-расчёт вероятности тотала и проверка на импортированном архиве
Odds-API.io 2025-26; пользователь выбрал модель A (PIT-средние очков команд +
нормальное распределение) и консенсусную входную цену для максимального
покрытия матчей.

## What Changes
- Новая стратегия `basketball-totals-pace-ou`: PIT-фичи средних очков за/против
  команд (окно + сглаживание к среднему лиги), нормальное распределение тотала
  (`sigma`, `home_factor`), оценка только полуцелых линий `Totals`;
  выбор стороны по `edge = p × odds − 1 ≥ min_edge`.
- Консенсусная входная цена тотала: полуцелая линия с максимумом букмекеров
  (полная 2-way котировка), `min_consensus_bookmakers` явно; равновесное среднее
  сырых decimal-кэфов, источник `MARKET_AVG`; отсутствие линии — пропуск
  события (более раннего прематча в архиве нет).
- Явный `basketball-totals-strategy-config-v1`
  (`design/basketball-totals-strategy-config.schema.json`), без дефолтов и
  `produces_evidence`; `BasketballStrategyPort` расширяется `priceSource` и
  `entryPrice`; раннер/CLI выбирают стратегию по `descriptor.name` и берут
  цену входа у стратегии.
- Прогон на реальном архиве: исследовательский отчёт `MVP-0b` с
  `quote_bookmaker=MARKET_AVG`, `gate_m1_evidence=false`, `certificate=null`;
  `Q-0056` закрывается, `Q-0054`/`Q-0055` остаются deferred.

## Capabilities
### Modified Capabilities
- `basketball-strategy`: `MODIFIED REQ-BASKETBALL-STRATEGY-001` (`priceSource`/
  `entryPrice`, список реализаций) и новые требования о PIT-модели тотала,
  консенсусной цене и явной конфигурации/интеграции.

## Impact
- Код: `basketball/strategy` (модель, features, consensus selector, конфиг),
  `basketball/validate` (runner/CLI/отчёт), тесты; существующий `MVP-0b`-срез
  и футбольные прогоны не меняются; Gate M1/`PolicyCertificate`/live не
  ослабляются; новые зависимости/БД-миграции не нужны.
- Спеки/документы: дельта `basketball-strategy`, `ADR-0048`, `Q-0056` closed,
  `STATE.md`, `04-capability-map.md`, сессия 66; новый прогон в
  `data/basketball/runs/`.

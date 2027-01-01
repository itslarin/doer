# basketball-validate Specification (DEPRECATED)

> **DEPRECATED (`ADR-0050`):** capability `CAP-BASKETBALL-VALIDATE` упразднена; требования
> перенесены в общие capability. См. статусы требований ниже; файл сохранён
> для истории ID.

## Purpose
Исследовательская валидация баскетбольного среза `MVP-0b`: консенсусный CLV
без Pinnacle, paper-прогон через единый денежный путь с `PUSH` и машинночитаемый
отчёт, который явно не является Gate M1 и не выдаёт `PolicyCertificate`.

## Requirements

### Requirement: REQ-BASKETBALL-VALIDATE-001 Исследовательский консенсусный CLV MVP-0b
Нормативность: MUST.
Статус: deprecated → `REQ-VALIDATE-015` (`ADR-0050`).
`MVP-0b` считает исследовательский CLV по консенсусу закрытия (`Q-0052`), не Gate M1. Группа — событие + `BasketballMarketKey` (одна линия) + полная 2-way котировка ≥3 букмекеров; fair-вероятность книги — Shin и proportional по `ADR-0012`, консенсус — равновесное среднее; `CLV = odds_taken × p_consensus − 1`. Знак методов совпадает; без группы ставка вне CLV, но в ROI.
Источник: `ADR-0047` (п. 4, 9), `Q-0052`, `ADR-0010`, `ADR-0012`,
`REQ-VALIDATE-001`, `REQ-VALIDATE-006`.

#### Scenario: Консенсус ≥3 букмекеров и оба метода
- **WHEN** для ставки на событии/рынке/линии есть полные 2-way котировки минимум трёх разных букмекеров
- **THEN** для каждого букмекера считаются Shin и proportional fair-вероятности, консенсус — равновесное арифметическое среднее по группе
- **AND** CLV ставки считается под обоими методами; агрегат по сезону×рынку — равновесное среднее; отчёт содержит Shin (основной) и proportional (контроль) с 95%-м кластерным bootstrap по событиям

#### Scenario: Нет полной группы эталона
- **WHEN** на той же линии менее 3 букмекеров или у букмекера неполная 2-way котировка
- **THEN** ставка исключается только из CLV и остаётся в ROI/обороте полной выборки
- **AND** покрытие и исключения указаны по сезону и рынку, ограниченное покрытие помечено `limited_coverage`

#### Scenario: Расхождение знака методов
- **WHEN** знак агрегированного CLV Shin и proportional различается
- **THEN** `clv_sign_consistent=false`, вывод о крае не формируется
- **AND** методы не усредняются и «лучший» не выбирается

#### Scenario: Разные линии букмекеров не смешиваются
- **WHEN** у одного события букмекеры дают `SPREAD` с линиями `-3.5` и `-2.5`
- **THEN** группы эталона строятся отдельно по каждой линии (`BasketballMarketKey`)
- **AND** неполная группа по одной линии не пополняется котировками с другой

### Requirement: REQ-BASKETBALL-VALIDATE-002 Paper-прогон, ROI с PUSH и отчёт
Нормативность: MUST.
Статус: deprecated → `REQ-VALIDATE-016` (`ADR-0050`).
Баскетбольный paper-прогон идёт единым денежным путём без второго гейта/Ledger. Ключ маппится в `LegIntent.market: MarketKey`; `PUSH` → `PositionSettled(payout=stake, profit=0)`. Отчёт `basketball-validation-report-v1` содержит provenance, config, replay с `push`, CLV/ROI, покрытие, не даёт Gate M1.
Источник: `ADR-0047` (п. 1, 3, 8, 10), `Q-0050`, `Q-0051`, `Q-0053`,
`REQ-RISK-004`, `REQ-LEDGER-008`, `REQ-EXEC-003`, `REQ-BASKETBALL-002`.

#### Scenario: Сквозной paper-прогон через единый путь
- **WHEN** запущен баскетбольный прогон на архиве с конфигурацией заглушки, конституцией и политикой счёта
- **THEN** ставки проходят `StakingPolicy` → `RiskPort` → `OrderReservationService` → paper-исполнение → `LedgerPort`
- **AND** `LegIntent.market` содержит канонический `MarketKey`, а отчёт соответствует `basketball-validation-report.schema.json`

#### Scenario: Push в метриках отчёта
- **WHEN** ставка рассчитана как `PUSH` на целой линии
- **THEN** в Ledger записан `PositionSettled(payout=stake, profit=0)`, в сводке `push >= 1`
- **AND** ставка входит в `turnover`, прибыль `0`, `ROI = pnl / turnover`; `PositionVoided` отсутствует

#### Scenario: Запрет рынка единым risk-гейтом
- **WHEN** конституция счёта не содержит ключ рынка ноги (`MARKET_NOT_ALLOWED`)
- **THEN** ставка отклоняется, ордер/резерв/события Ledger не создаются
- **AND** второй risk-гейт или обход не используются

#### Scenario: Покрытие и исключения в отчёте
- **WHEN** часть ставок не имеет полной группы ≥3 букмекеров на той же линии
- **THEN** они исключены только из CLV, но остаются в ROI полной выборки
- **AND** отчёт содержит покрытие и исключения по сезонам × рынкам и `limited_coverage`

#### Scenario: Воспроизводимость
- **WHEN** прогон повторён с тем же сырьём, конфигурацией и seed
- **THEN** `basketball-validation-report.json` (кроме `generated_at`) совпадает
- **AND** число ставок, `PUSH`, `turnover`, `pnl`, `ROI` и CLV совпадают

### Requirement: REQ-BASKETBALL-VALIDATE-003 Границы исследования: не Gate M1, без сертификата и live
Нормативность: MUST.
Статус: deprecated → `REQ-VALIDATE-017` (`ADR-0050`).
Баскетбольная валидация — только исследовательская и paper. `GateM1` не вызывается и не выдаёт допуск; `PolicyCertificate` для баскетбола не выдаётся никогда; отчёт содержит `research_only=true`, `gate_m1_evidence=false`, `certificate=null` даже при `producesEvidence=true`. `ADR-0010`/`ADR-0012`, `REQ-VALIDATE-001`/`006`, `GateM1`, Pinnacle-эталон не меняются; баскетбольный срез не добавляет live-адаптера/режима реальных средств (`ADR-0049`).
Источник: `ADR-0047` (п. 4, 9), `Q-0052`, `ADR-0049`, `REQ-VALIDATE-003`.

#### Scenario: Сертификат баскетбола не выдаётся
- **WHEN** сформирован любой баскетбольный отчёт валидации, в том числе со стратегией `producesEvidence=true`
- **THEN** `gate_m1_evidence=false`, `certificate=null`, `research_only=true`
- **AND** `PolicyCertificate` и допуск live не появляются

#### Scenario: Gate M1 и Pinnacle не ослаблены
- **WHEN** баскетбольный отчёт с положительным CLV/ROI сформирован
- **THEN** он не передаётся как основание Gate M1 и не заменяет Pinnacle-эталон
- **AND** футбольные проверки `REQ-VALIDATE-001`/`006` и `GateM1` остаются прежними

#### Scenario: Границы режима среза
- **WHEN** баскетбольный paper-прогон завершён
- **THEN** баскетбольный срез не добавляет live-адаптера/режима реальных средств
- **AND** единственный режим среза — paper/исследовательский (`ADR-0049`)

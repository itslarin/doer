# validate Specification

## ADDED Requirements

### Requirement: REQ-VALIDATE-012 Источник наблюдений из рыночных линий
Нормативность: MUST.
`ObservationSource` строится поверх `MarketLinePort` и событий
`data/archive-movement/`: `history` до `kickoff` → правило → `ObservationBatch`.
`eventId=fixtureId`; PnL и `marketOutcome` — по счёту 90 минут, без результата
`settled=false`/`won=null`/`pnl=0`. Поддерживаются `X1X2`/`OU_2_5`; `AH` и
иные линии отвергаются; `EvaluateHypothesis`/OOS/Gate M1 не меняются.
Источник: `ADR-0042`, `ADR-0040`, `REQ-VALIDATE-009`.

#### Scenario: Линия превращается в наблюдение
- **WHEN** для события есть история `X1X2` и правило выбрало ставку
- **THEN** в `ObservationBatch` есть наблюдение с `eventId=fixtureId`,
  выбранным исходом, коэффициентом, `stake` и закрывающими котировками
- **AND** компаратор передаётся в `ObservationBatch.comparator`

#### Scenario: Расчёт по счёту 90 минут
- **WHEN** матч завершён с известным счётом
- **THEN** `marketOutcome` определяется по счёту, победа даёт `stake*(odds−1)`,
  поражение — `−stake`
- **AND** без результата наблюдение остаётся `settled=false` с `pnl=0`

#### Scenario: OOS и PIT не обходятся
- **WHEN** протокол применяется к выборке
- **THEN** история линии запрашивается только до `kickoff`
- **AND** разбиение `in_sample`/`out_of_sample` выполняет существующий
  `EvaluateHypothesis`

#### Scenario: Неподдерживаемый рынок
- **WHEN** правило пытается отдать `AH` или `OU` с линией не `2.5`
- **THEN** адаптер явно отказывает и не создаёт наблюдение
- **AND** `Market` и `EvaluateHypothesis` не расширяются

### Requirement: REQ-VALIDATE-013 Правило `line-drop` по параметрам протокола
Нормативность: MUST.
`LineDropObservationRule` требует в `rule.parameters`: `market=X1X2`, `side`,
`h1_min/h1_max`, `drop_min`, `snapshot_h1_minutes_before_kickoff`,
`odds_min_exclusive`, `overround_*`, `epsilon`, `stake`. Валидны полные
котировки `X1X2` с overround в открытом интервале; `open`/`h1`/`close` —
первый/последний ≤ cutoff/последний валидный. Без параметра — отказ.
Источник: `ADR-0042`, `RES-02`, `REQ-VALIDATE-012`.

#### Scenario: Кандидат и компаратор
- **WHEN** в группе `(match_id, bookmaker)` `h1.side` в диапазоне и
  `open.side − h1.side ≥ drop_min − epsilon`
- **THEN** группа попадает в кандидаты и в компаратор
- **AND** группа в диапазоне без падения попадает только в компаратор

#### Scenario: Cutoff и невалидные тики
- **WHEN** тик позже `kickoff − snapshot_h1_minutes_before_kickoff` или
  котировка вне overround/odds-фильтра
- **THEN** тик не выбирается как `h1`
- **AND** для него не строится наблюдение

#### Scenario: Отсутствует параметр протокола
- **WHEN** в `rule.parameters` нет обязательного ключа
- **THEN** правило отказывает с указанием ключа
- **AND** оценка не подменяется значениями по умолчанию

# add-line-observation-source

## Why
`MarketLinePort`/`ParquetMarketLineAdapter` (`ADR-0041`) уже отдают линии
архива `data/archive-movement/`, но исследовательский слой гипотез
(`validate/hypothesis`) не умеет превращать их в `ObservationBatch`: единственный
`ObservationSource` — `ReplayObservationSource` из ставок `ReplayReport`. Нужен
адаптер, соединяющий порт линий с `EvaluateHypothesis` без изменения домена
оценки и Gate M1.

## What Changes
- `LineObservationSource` (`ObservationSource`): читает `MarketLinePort.history`
  до `kickoff`, применяет `LineObservationRule`, строит `Observation` для
  кандидата и компаратора, рассчитывает PnL по счёту 90 минут, `marketOutcome`,
  `closingOdds`; `settled=false` без результата.
- `ParquetLineMatchSource`: читает события/результаты `matches.parquet`
  (срез + `rest/`) через DuckDB JDBC, фильтрует по `dataset` протокола.
- `LineDropObservationRule`: первое правило (параметры `RES-02`) — валидные
  котировки, `open`/`h1`/`close`, диапазон `h1` и падение линии; компаратор без
  условия падения. Отсутствие обязательного параметра — явный отказ.
- Поддерживаются `X1X2` и `OU_2_5`; `AH` и прочие линии явно отвергаются в
  `Observation`; `EvaluateHypothesis`, OOS, Gate M1, `PolicyCertificate` и
  существующие контракты не меняются.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `validate`: `ADDED REQ-VALIDATE-012` (источник наблюдений из рыночных линий)
  и `ADDED REQ-VALIDATE-013` (правило `line-drop` по параметрам протокола).

## Impact
- Спека: `openspec/specs/validate/spec.md` (после синхронизации/архивации
  change; дельта в `specs/validate/spec.md`).
- Документы: `docs/adr/ADR-0042-line-observation-source.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/research/hypothesis-evaluation.md`,
  сессия 57.
- Код: `validate/hypothesis/application/LineObservationRule.kt`,
  `LineDropObservationRule.kt`,
  `validate/hypothesis/adapter/inbound/parquet/LineObservationSource.kt`,
  `ParquetLineMatchSource.kt`; тесты трёх классов. Новых зависимостей и
  изменений `pom.xml` нет.
- Не затрагиваются: `data/archive-movement/`, `data/hypotheses/`,
  `GateM1`, `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`,
  `ReplayRunner`, `Market`, денежные capability, live-адаптеры.

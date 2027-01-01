---
id: RES-HYPOTHESIS
status: draft
maturity: L2-specified
updated: 2026-12-26
sources: [ADR-0040, ADR-0042, ADR-0043, ADR-0044, REQ-VALIDATE-008, REQ-VALIDATE-009, REQ-VALIDATE-010, REQ-VALIDATE-011, REQ-VALIDATE-012, REQ-VALIDATE-013, RES-02, sessions/2026-12-26-52-hypothesis-evaluation-change, sessions/2026-12-26-53-hypothesis-evaluation-apply, sessions/2026-12-26-54-archive-hypothesis-evaluation, sessions/2026-12-26-55-backfill-res02, sessions/2026-12-26-57-line-observation-source, sessions/2026-12-26-58-reuse-archive-hypotheses, sessions/2026-12-26-59-line-http-api]
open_questions: [Q-0046]
---

# Исследовательский слой гипотез: протокол, реестр и оценка

Слой реализует `REQ-VALIDATE-008…011` (`ADR-0040`) в `CAP-VALIDATE`: протокол
гипотезы фиксируется до прогона, OOS-разбиение и семейная поправка считаются
машинно, результат (включая отрицательный и `INSUFFICIENT_DATA`) сохраняется
append-only. Это **не Gate M1** и **не `PolicyCertificate`**:
`gate_m1_evidence` в отчёте всегда `false`.

## Протокол `hypothesis-protocol-v1`

Схема: `openspec/changes/archive/2026-12-26-add-hypothesis-evaluation/design/hypothesis-protocol.schema.json`
(draft 2020-12, `additionalProperties: false`). Обязательные поля:

- `id`, `version ≥ 1`, `family_id`, `family_size ≥ 1`;
- `rule`: человекочитаемое правило и машиночитаемые `parameters` (строки);
- `dataset`: `source`, `seasons`, `tournaments`, `league`, `extra`;
- `split`: `dimension` (`season`/`tournament`), непустые непересекающиеся
  `in_sample`/`out_of_sample`;
- `comparator`: имя и описание базы сравнения;
- `primary_metric`: `CLV_SHIN` или `ROI_NET`;
- `decision_rule`: `alpha ∈ (0,1)`, `min_oos_events`, `min_oos_bets`,
  `min_clv_coverage ∈ [0,1]`;
- `metric_definition`: описание, для CLV обязательны `reference` и `direction`;
- `seed` (seed кластерного bootstrap), `sources`.

Изменение протокола после результата — новая `version` и новый `family_id`;
существующие `protocol-v<N>.json` не перезаписываются.

## Оценка и решение

- Разбиение — по `season` или `tournament`; событие не может попасть в оба
  сплита. `in_sample` приводится справочно; решение — только по `out_of_sample`.
- Метрики split: ROI net, оборот, P&L, покрытие CLV, CLV Shin и proportional,
  кластерный bootstrap по `event_id` с `seed` протокола; калибровка по OOS при
  наличии `strategy_probability`; компаратор — тем же расчётом на OOS.
- Holm-Bonferroni по `family_size` из протокола: отсутствующие/неоценённые
  гипотезы семейства учитываются как `p = 1`; в отчёте — `raw_p`, `adjusted_p`,
  `alpha`, список `entries` с `missing`/`target`.
- `INSUFFICIENT_DATA`: пустой OOS, `n_events < min_oos_events`,
  `n_bets < min_oos_bets`, покрытие CLV ниже `min_clv_coverage` для `CLV_SHIN`,
  нет bootstrap основной метрики или нет компаратора.
- `CONTINUE_RESEARCH`: скорректированное p основной метрики `≤ alpha`, эффект
  положителен, знак CLV Shin/proportional совпадает.
- Иначе `REJECT_CANDIDATE`.
- Причины с числами сохраняются в `reasons`; отчёт содержит
  `gate_m1_evidence = false` и `notice` «не доказательство Gate M1».

## Отчёт `hypothesis-evaluation-v1`

Схема: `openspec/changes/archive/2026-12-26-add-hypothesis-evaluation/design/hypothesis-evaluation.schema.json`.
Сериализация детерминирована: канонический порядок полей/массивов/словарей,
дробные значения — строки `BigDecimal` в plain-нотации, `generated_at` — UTC.
`source.input_hash` — sha256 канонического входа (наблюдения, компаратор,
версия источника); `protocol_hash` — sha256 канонического протокола.

## Реестр и CLI

Пути и правила — `data/hypotheses/README.md`. `HypothesisCli` принимает
`ObservationSource` и корень реестра по умолчанию `data/hypotheses`:

```kotlin
val cli = HypothesisCli(source = source) // source: ObservationSource
val code = cli.execute(
    arrayOf(
        "register", "--protocol", "protocol.json", "--registry", "data/hypotheses",
    ),
)
```

Подкоманды:

- `register --protocol <file> [--registry <dir>]` — декодирует и валидирует
  протокол, пишет `protocol-v<N>.json`;
- `evaluate --hypothesis-id <id> [--version <N>] [--registry <dir>]
  [--generated-at <ISO-8601 UTC>] [--replicates <N>] [--out-dir <dir>]` —
  требует зарегистрированный протокол; без него возвращает код 1 и не создаёт
  файл отчёта; `--out-dir` дополнительно копирует отчёт (append-only);
  `--generated-at` фиксирует время для воспроизводимого JSON;
- `list [--registry <dir>]` — семейства, протоколы, последние решения
  (`НЕ ОЦЕНЁН`, если отчёта нет).

Первый адаптер `ReplayObservationSource` строит наблюдения из существующего
`ReplayRunSource`/`ReplayReport` по сезонам протокола; компаратор этим адаптером
не строится (без компаратора решение — `INSUFFICIENT_DATA`).

## Источник наблюдений из линий (`ADR-0042`)

`LineObservationSource` (`validate/hypothesis/adapter/inbound/parquet`) реализует
`ObservationSource` поверх `MarketLinePort` (`ADR-0041`) и
`ParquetLineMatchSource` (`data/archive-movement/matches.parquet`, срез +
`rest/`): на событие запрашивается `history` до `kickoff`, группируется по
букмекеру, применяется `LineObservationRule` и строится `ObservationBatch`
(кандидат + компаратор). `eventId=fixtureId`; `marketOutcome` и PnL считаются
по счёту 90 минут (`stake*(odds−1)` / `−stake`), без результата
`settled=false`, `won=null`, `pnl=0`; `closingOdds` — закрывающий снимок
выбранного букмекера. `Observation` поддерживает `X1X2` и `OU_2_5` (`line=2.5`);
`AH` и другие линии явно отвергаются.

Первое правило `LineDropObservationRule` повторяет параметры протокола
`RES-02` (`market=X1X2`, `side`, `h1_min/h1_max`, `drop_min`,
`snapshot_h1_minutes_before_kickoff`, `odds_min_exclusive`,
`overround_min_exclusive`, `overround_max_exclusive`, `epsilon`, `stake`):
валидные котировки, `open`/`h1`/`close`, кандидат по падению и компаратор по
диапазону без падения; отсутствие обязательного параметра — явный отказ.
`LineObservationSource` использует опциональный `MarketLineBatchSource`:
`ParquetMarketLineAdapter.historyBatch` читает пачки по 500 `match_id`, а при
отсутствии батч-порта источник откатывается на `history` по одному событию
(`ADR-0044`). `Gate M1`, `PolicyCertificate` и `EvaluateHypothesis` не меняются.

## Связь с `RES-02`

Ad-hoc OOS-проверка `RES-02` (сессия 51) остаётся в `docs/research/line-movement-oos.md`
и `spikes/line_movement_oos.py`. По `Q-0047` (закрыт сессией 55) она
перенесена в машинный реестр как **исторический backfill, не машинный
пересчёт**:
`data/hypotheses/res-02-line-movement/away-open-to-h1-drop-0.03/protocol-v1.json`
и `eval-20261226T145814Z-13f2d2cf1725.json` (`REJECT_CANDIDATE`).
Происхождение и ограничения помечены в `dataset.extra` (`backfill=true`,
`backfill_of=RES-02`, исторические коммиты), `source_version`, `notice` и
`reasons`: `roi_bootstrap` — исходный cluster-robust CI, `raw_p`
реконструировано из сохранённых чисел, CLV Shin/proportional не
пересчитывались (`null`), `in_sample` — заглушка, `input_hash` — digest
manifest-строк использованных Parquet. Новые гипотезы движения линии
проверяются через `hypothesis-protocol-v1`; по `ADR-0043` для exploratory-слоя
допускается повторное использование `data/archive-movement/` с обязательной
пре-регистрацией до прогона (результаты не являются Gate M1; `RES-02` в
стратегию/бэктест не переносится, Gate M1 не меняется).

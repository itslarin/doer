---
id: SESSION-2026-12-26-57
status: reviewed
maturity: L3-implementable
updated: 2026-12-26
sources: [STATE, ADR-0042, ADR-0041, ADR-0040, Q-0045, openspec/changes/archive/2026-12-26-add-line-observation-source]
open_questions: [Q-0046]
---

# 2026-12-26 · 57 — источник наблюдений из рыночных линий

**Цель сессии:** подключить `ParquetMarketLineAdapter` (`MarketLinePort`) к
исследовательскому слою гипотез: адаптер `ObservationSource` + источник
событий/результатов + первое правило линии, без изменения `EvaluateHypothesis`
и Gate M1.
**Exit:** `LineObservationSource`, `ParquetLineMatchSource`,
`LineDropObservationRule`, тесты; `REQ-VALIDATE-012…013`; `ADR-0042`;
change `add-line-observation-source` архивирован; `mvn verify` и
`openspec validate --specs --strict` зелёные; документы/сессия/коммит.

## Решили

- **Источник `LineObservationSource`.** Реализует `ObservationSource`:
  для каждого события из `LineMatchSource` вызывает
  `MarketLinePort.history(market, from=EPOCH, to=kickoff)`, группирует тики
  по букмекеру, передаёт правило `LineObservationRule` и превращает
  `PlannedLineBet` в `Observation`. `eventId=fixtureId`, `season`/`tournament`/
  `league` из события, `stake`/`odds` из ставки, `closingOdds` — из правила,
  `strategyProbability=null`; PnL по счёту 90 минут: `stake*(odds−1)` при
  победе, `−stake` при поражении; без результата `settled=false`, `won=null`,
  `pnl=0`. Компаратор — `ObservationBatch.comparator`; `sourceVersion`
  детерминирован (`line-observation-v1:rule=...:market=...:protocol=...:matches=...`).
- **Источник событий/результатов.** `ParquetLineMatchSource` читает
  `matches.parquet` из корня `data/archive-movement/` и `rest/` через DuckDB
  JDBC, фильтрует по `dataset.seasons`/`dataset.tournaments`/`dataset.league`
  (`comp_key`), сортирует по `(kickoff, fixtureId)`; `FixtureId` — числовой
  `match_id` архива. Нового хранилища и зависимостей нет (DuckDB уже из
  `ADR-0041`).
- **Правило `LineDropObservationRule`.** Параметры протокола `RES-02`:
  `market=X1X2`, `side`, `h1_min`, `h1_max`, `drop_min`,
  `snapshot_h1_minutes_before_kickoff`, `odds_min_exclusive`,
  `overround_min_exclusive`, `overround_max_exclusive`, `epsilon`, `stake`;
  без обязательного параметра — явный отказ. Группа `(match_id, bookmaker)`:
  валидность полной котировки `X1X2` (коэффициенты > порога, overround в
  открытом интервале), `open` — первый валидный тик, `h1` — последний валидный
  ≤ cutoff, `close` — последний валидный. Кандидат: `h1.side ∈ [h1_min,h1_max]`
  и `open.side − h1.side ≥ drop_min − epsilon`; компаратор — те же группы в
  диапазоне без drop.
- **Границы.** `Observation`/`EvaluateHypothesis` поддерживают только `X1X2` и
  `OU_2_5` (`line=2.5`); `AH` и другие линии явно отвергаются. `Market`,
  `GateM1`, `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`,
  `ReplayRunner`, `data/archive-movement/`, `data/hypotheses/` не менялись.
  Новая гипотеза не регистрировалась: адаптер лишь даёт инфраструктуру; проверка
  новой гипотезы — после пре-регистрации на неиспользованных данных.
- **Процесс.** `ADR-0042`; change `add-line-observation-source` с
  `REQ-VALIDATE-012` (источник) и `REQ-VALIDATE-013` (правило), спека
  `validate` синхронизирована (13 требований), change перенесён в
  `openspec/changes/archive/2026-12-26-add-line-observation-source/`.

## Проверки

- `mvn -q test -Dtest="com.example.doer.validate.hypothesis.application.LineDropObservationRuleTest,com.example.doer.validate.hypothesis.adapter.inbound.parquet.LineObservationSourceTest,com.example.doer.validate.hypothesis.adapter.inbound.parquet.ParquetLineMatchSourceTest"`
  — зелёный (7 новых тестов: правило, отображение/PnL/OOS/unsettled,
  чтение 63 597 матчей и фильтр протокола).
- `mvn verify` — **359 unit + 15 IT, 0 failures/errors** (Docker Testcontainers).
- `openspec validate add-line-observation-source --strict` — valid до архивации;
  `openspec validate --specs --strict` — 10 passed, 0 failed; активных change
  нет.
- Сверка «документ ↔ репозиторий»: пути классов/тестов/архива существуют;
  `data/archive-movement/` и `data/hypotheses/` не менялись; Gate M1,
  `PolicyCertificate` и денежные capability не затрагивались.

## Ограничения

- Один `history`-запрос порта на матч: для полного `rest/` (40 001 матч)
  потребуется батч/кэш за портом; контракт наблюдений от этого не зависит.
- Параметры `LineDropObservationRule` — соглашение первого правила, не
  JSON-схема `rule.parameters`; новые правила должны явно объявлять параметры.
- `closingOdds` — последний тик того же букмекера, не Pinnacle-эталон для CLV
  Gate M1; для гипотез с `ROI_NET` это допустимо, но CLV-метрика остаётся
  ограниченной.
- `FixtureId=match_id` — временная архивная идентичность до маппинга
  `CAP-CATALOG`; `Q-0046` (права/условия источников) остаётся deferred.

## Отложили

- `Q-0046`, маппинг архива в `CAP-CATALOG`, live-адаптер, новая
  пре-регистрированная гипотеза на неиспользованных данных, оптимизация
  батч-запросов, `Q-0043`, `CAP-INTAKE`, `CAP-DETECT`.

## Следующий шаг

Сессия 58: пре-регистрировать новую гипотезу `line-drop` на неиспользованных
данных и прогнать через `LineObservationSource` + `HypothesisCli`
(`register` → `evaluate` → append-only отчёт) либо закрыть `Q-0046`/live-
предпосылки. `RES-02` остаётся отклонённым кандидатом и в стратегию/бэктест
не переносится.

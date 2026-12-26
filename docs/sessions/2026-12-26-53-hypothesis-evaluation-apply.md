---
id: SESSION-2026-12-26-53
status: reviewed
maturity: L3-implementable
updated: 2026-12-26
sources: [STATE, ADR-0040, RES-02, sessions/2026-12-26-52-hypothesis-evaluation-change]
open_questions: [Q-0045, Q-0047]
---

# 2026-12-26 · 53 — apply `add-hypothesis-evaluation`

**Цель сессии:** реализовать change `add-hypothesis-evaluation` в
`CAP-VALIDATE`: протокол `hypothesis-protocol-v1`, append-only реестр,
OOS-разбиение, семейная поправка Holm, отчёт `hypothesis-evaluation-v1`,
порт источника и CLI — без изменения Gate M1, `PolicyCertificate`, денежных
capability, `RunValidation`, `ArchiveRunCli`, `ReplayRunner` и `pom.xml`.
**Exit:** код и тесты change зелёные; `ADR-0040` accepted; документы/сессия
обновлены; `openspec validate --strict` зелёный; сверка «документ ↔ репозиторий»;
коммит apply.

## Решили

- **Слой `validate/hypothesis`** рядом с существующим `validate`:
  - домен: `HypothesisModels` (протокол/отчёт/наблюдения/инварианты),
    `HypothesisRegistryValidator`, `EvaluateHypothesis`, `FamilyCorrection`,
    `HypothesisDecision`;
  - приложение: `HypothesisRegistry`, `ObservationSource`,
    `EvaluateHypothesisUseCase`;
  - адаптеры: `HypothesisJson`, `FileHypothesisRegistry`,
    `ReplayObservationSource`;
  - CLI: `HypothesisCli` (`register`/`evaluate`/`list`).
- **Протокол `hypothesis-protocol-v1`** и отчёт `hypothesis-evaluation-v1`
  описаны JSON-схемами draft 2020-12 в
  `openspec/changes/add-hypothesis-evaluation/design/` (без новых зависимостей:
  схемы проверяются мини-валидатором в тестах).
- **Реестр `data/hypotheses/<family>/<hypothesis>/`** append-only: протокол —
  `protocol-v<N>.json`, отчёт — `eval-<UTC timestamp>-<12 символов
  protocol_hash>.json`; запись только `CREATE_NEW`; `protocol_hash` отчёта
  сверяется с зарегистрированным протоколом.
- **OOS и метрики.** Разбиение по `season`/`tournament`; пересечение события
  между сплитами — ошибка; решение только по OOS. Метрики: ROI net, оборот,
  P&L, покрытие CLV, CLV Shin/proportional (`ClvCalculator`), кластерный
  bootstrap по `event_id` (`ClusterBootstrap`), калибровка по OOS при наличии
  `strategy_probability` (`Calibration`), компаратор тем же расчётом (пустой
  компаратор считается отсутствующим → `INSUFFICIENT_DATA`). `Observation`
  дополнен nullable `marketOutcome` (для калибровки), `ReplayObservationSource`
  переносит его из `ReplayBet.marketOutcome`; `inputHash` включает
  `marketOutcome`.
- **Семейная поправка** — Holm-Bonferroni по `family_size` из протокола:
  отсутствующие/неоценённые гипотезы семейства участвуют как `p = 1`
  (`raw_p = null`, `missing = true`); скорректированное p отсутствующих равно
  `1`. Формула согласована с `Strata.holmBonferroni` тестом.
- **Решение:** `INSUFFICIENT_DATA` (пустой OOS, не хватает событий/ставок,
  покрытия CLV, bootstrap или компаратора) / `CONTINUE_RESEARCH`
  (скорректированное p ≤ alpha, положительный эффект, знак CLV не расходится)
  / `REJECT_CANDIDATE`; `gate_m1_evidence = false`, `PolicyCertificate` не
  выдаётся.
- **Первый адаптер** `ReplayObservationSource` строит наблюдения из
  `ReplayRunSource`/`ReplayReport` по сезонам протокола; компаратор не строит.
  Тиковый/Parquet-адаптер из `data/archive-movement/` — отдельный change по
  `Q-0045`.
- **CLI.** Реестр по умолчанию `data/hypotheses`; `evaluate` отказывает без
  зарегистрированного протокола (код 1, файл не создаётся); `--generated-at`
  фиксирует время отчёта; `--out-dir` копирует отчёт append-only; `list`
  показывает протоколы и последнее решение (`НЕ ОЦЕНЁН`).

## Проверки

- `mvn verify` — BUILD SUCCESS: 344 unit (274 старых + 70 новых; 11 классов
  `validate/hypothesis`: модели, валидатор реестра, JSON round-trip/детерминизм/
  схемы, append-only реестр, OOS/метрики/bootstrap/калькуляция p, семейная
  поправка, ветви решения, use case, replay-адаптер, CLI) + 15 IT, 0
  failures/errors, 0 skipped. Новых зависимостей в `pom.xml` нет.
- `openspec validate add-hypothesis-evaluation --strict` — valid; `openspec
  validate --specs --strict` — 10 passed.
- `ADR-0040` accepted, `L3-implementable`; `STATE.md`, `04-capability-map.md`,
  `05-nfr.md`, `questions.md`, `data/hypotheses/README.md`,
  `docs/research/hypothesis-evaluation.md`, сессия обновлены.
- `GateM1`, `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`,
  `ReplayRunner`, денежные capability и `pom.xml` не менялись; live-адаптеров
  нет.

## Отложили

- Ревью и архивация change (`openspec archive add-hypothesis-evaluation`) —
  следующий шаг.
- `Q-0045` (PIT/тиковый источник `data/archive-movement/`), `Q-0046` (права
  первоисточника), `Q-0047` (backfill старых ad-hoc проверок `RES-02`).

## Следующий шаг

Ревью `add-hypothesis-evaluation` и архивация change
(`openspec/changes/archive/2026-12-26-add-hypothesis-evaluation/`). Затем —
новая пре-регистрированная гипотеза через `HypothesisCli`/`data/hypotheses/`
либо задачи по `Q-0045`/`Q-0046`/`Q-0047`/`Q-0043` по приоритету.

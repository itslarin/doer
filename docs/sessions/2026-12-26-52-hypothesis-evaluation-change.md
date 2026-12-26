---
id: SESSION-2026-12-26-52
status: reviewed
maturity: L2-specified
updated: 2026-12-26
sources: [STATE, RES-02, ADR-0010, ADR-0015, ADR-0024, sessions/2026-12-26-51-line-movement-oos]
open_questions: [Q-0047]
---

# 2026-12-26 · 52 — change `add-hypothesis-evaluation` (планирование)

**Цель сессии:** выбран срез A — исследовательский слой проверки гипотез в
`CAP-VALIDATE`; зафиксировать цель и exit criteria и подготовить change
`add-hypothesis-evaluation` (proposal, дельта `validate`, design, tasks) без
изменения кода денежных capability и Gate M1.
**Exit:** артефакты change проходят `openspec validate --strict`; решения и
границы зафиксированы в `STATE.md`/`04-capability-map.md`/`questions.md`; код не
меняется; коммит планирования.

## Решили

- **Проблема.** Проверка гипотез живёт в ad-hoc скриптах (`RES-02`, сессия 51):
  нет машинного пре-регистрированного протокола, явного OOS-разбиения, поправки
  на семейство гипотез и append-only реестра отрицательных результатов; в
  `CAP-VALIDATE` `ValidationSample` — ручной флаг, Holm считается только по
  стратам рынок × лига.
- **Change `add-hypothesis-evaluation`** (активный, `openspec/changes/add-hypothesis-evaluation/`):
  - дельта `validate`: `REQ-VALIDATE-008` (пре-регистрация и append-only реестр),
    `REQ-VALIDATE-009` (OOS-разбиение и решение только по OOS),
    `REQ-VALIDATE-010` (семейная поправка Holm-Bonferroni по `family_size`),
    `REQ-VALIDATE-011` (отчёт `hypothesis-evaluation-v1` и учёт отрицательных
    результатов);
  - `design.md`: пакет `validate/hypothesis`, протокол `hypothesis-protocol-v1`
    в `data/hypotheses/<family>/<hypothesis>/protocol-vN.json`, отчёты
    `eval-<run-id>.json` append-only; порт `ObservationSource` (первый адаптер —
    из `ReplayReport`, будущий тиковый — по `Q-0045`); решения
    `CONTINUE_RESEARCH` / `REJECT_CANDIDATE` / `INSUFFICIENT_DATA`;
    `gate_m1_evidence=false`, `PolicyCertificate` не выдаётся;
  - `tasks.md`: 4 группы (контракты и реестр, домен оценки, источник/CLI,
    интеграционные проверки).
- **Границы.** `GateM1`, `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`,
  `ReplayRunner`, `pom.xml`, денежные capability и live не меняются; `Q-0045`
  (интеграция Parquet-архива движения линий) — отдельный change; `Q-0046` без
  изменений.
- **Открытый вопрос.** `Q-0047` (deferred): backfill ранее проведённых ad-hoc
  проверок (`RES-02`) в машинный реестр — отдельная задача данных, не блокирует
  change и не меняет схему/подход.

## Отложили

- Реализацию change (apply): схемы JSON, модели/валидатор/реестр, домен оценки,
  `ReplayObservationSource`, CLI и тесты — следующий шаг после выбора/подтверждения
  apply.
- `ADR-0040-hypothesis-evaluation` — оформить при apply вместе с кодом (в tasks
  1.5), чтобы строки «где реализовано/обеспечено» указывали на существующие
  артефакты.
- `Q-0045` (PIT-адаптер `data/archive-movement/`), `Q-0046` (права
  первоисточника), `Q-0043` (итерация baseline), `CAP-INTAKE` (`Q-0007`/`Q-0019`/
  `Q-0004`).

## Следующий шаг

Apply `add-hypothesis-evaluation`: начать с группы 1 tasks.md (JSON-схемы,
`HypothesisModels`, `HypothesisRegistryValidator`, файловый append-only реестр),
затем домен оценки и CLI; после реализации — `mvn verify`,
`openspec validate add-hypothesis-evaluation --strict`, архивирование change.

## Проверки

- `openspec validate add-hypothesis-evaluation --strict` — valid; `openspec
  status --change add-hypothesis-evaluation` — все артефакты `done`.
- Код приложения/`pom.xml`/основные спеки не менялись; `mvn verify` (274 unit +
  15 IT) и `openspec validate --specs --strict` (10 passed) переиспользуются из
  сессии 51.
- `git status`/`git diff` проверены перед коммитом.

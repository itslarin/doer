---
id: SESSION-2026-12-26-54
status: reviewed
maturity: L3-implementable
updated: 2026-12-26
sources: [STATE, ADR-0040, sessions/2026-12-25-31-archive-add-report, sessions/2026-12-26-53-hypothesis-evaluation-apply]
open_questions: [Q-0045, Q-0047]
---

# 2026-12-26 · 54 — ревью и архивация `add-hypothesis-evaluation`

**Цель сессии:** проверить завершённость change `add-hypothesis-evaluation`
(артефакты, задачи, синхронизация дельты `validate` с основной спекой) и
архивировать его без изменения кода денежных capability и Gate M1.
**Exit:** `REQ-VALIDATE-008…011` в `openspec/specs/validate/spec.md`;
change перенесён в `openspec/changes/archive/2026-12-26-add-hypothesis-evaluation/`;
`openspec validate --specs --strict` зелёный; документы и сессия обновлены;
коммит архивации.

## Решили

- **Ревью.** Все 4 артефакта change (`proposal`, `specs`, `design`, `tasks`)
  имеют статус `done`; `openspec list --json` — 15/15 задач выполнено;
  реализация сессии 53 (`efe35b9`) принята, блокирующих `Q` нет (`Q-0045`,
  `Q-0047` не блокируют).
- **Синхронизация спеки.** Дельта `validate` содержит только `ADDED`
  требования `REQ-VALIDATE-008` (пре-регистрация и append-only реестр),
  `REQ-VALIDATE-009` (OOS-разбиение), `REQ-VALIDATE-010` (семейная поправка
  Holm по `family_size`), `REQ-VALIDATE-011` (отчёт `hypothesis-evaluation-v1`
  и отрицательные результаты). Они добавлены в
  `openspec/specs/validate/spec.md` после `REQ-VALIDATE-007` с сохранением
  title/Purpose и существующих требований; главная спека `validate` теперь
  содержит 11 требований, delta-заголовков в ней нет.
- **Архивация.** Change перенесён в
  `openspec/changes/archive/2026-12-26-add-hypothesis-evaluation/` (сохранены
  `.openspec.yaml`, `proposal.md`, `design.md`, `design/*.schema.json`,
  `specs/validate/spec.md`, `tasks.md`); активных change нет.
- **Документы.** Ссылки на change в `ADR-0040` и
  `docs/research/hypothesis-evaluation.md` обновлены на архивный путь;
  `STATE.md` и `04-capability-map.md` отражают архивацию и синхронизацию;
  `data/hypotheses/README.md` и `docs/questions.md` (`Q-0047` deferred) без
  изменений по смыслу.

## Проверки

- `openspec validate --specs --strict` — 10 passed; `REQ-VALIDATE-008…011`
  присутствуют в `openspec/specs/validate/spec.md`, delta-заголовков нет.
- `openspec list --json` — активных change нет.
- Тест схем `HypothesisSchemaTest` перепроверен на архивном пути (fallback
  поиска `*-add-hypothesis-evaluation`); `mvn verify` переиспользуется из
  сессии 53 (344 unit + 15 IT, 0 failures/errors).
- Сверка «документ ↔ репозиторий»: пути из `ADR-0040`/`STATE.md` разрешаются,
  `data/hypotheses/` содержит только `README.md` (сырых данных нет),
  `GateM1`/`PolicyCertificate`/`RunValidation`/`ArchiveRunCli`/`ReplayRunner`/
  `pom.xml` не менялись.

## Отложили

- `Q-0045` (PIT/тиковый адаптер `data/archive-movement/`), `Q-0046` (права
  первоисточника), `Q-0047` (backfill `RES-02` в реестр), `Q-0043` (итерация
  baseline/калибровки), `CAP-INTAKE` (`Q-0007`/`Q-0019`/`Q-0004`).

## Следующий шаг

Выбрать следующий срез/шаг сессии 55: `Q-0045`/`Q-0046`/`Q-0047` по
приоритету, новая пре-регистрированная гипотеза через `HypothesisCli` и
`data/hypotheses/`, либо `Q-0043`/`CAP-DETECT` (MVP-2).

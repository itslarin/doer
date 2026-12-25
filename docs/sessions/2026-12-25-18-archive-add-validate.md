---
id: SESSION-2026-12-25-18
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-validate, REQ-VALIDATE-001..007, ADR-0024, ADR-0022, ADR-0023, add-accounts]
---

# 2026-12-25 · 18 — архивация `add-validate` и выбор среза `CAP-CONTROL`

**Цель сессии:** архивировать `add-validate` (`openspec validate --specs --strict`
зелёный) и зафиксировать следующий срез в `STATE.md`.
**Exit:** `openspec/specs/validate/spec.md` синхронизирована, change в `archive/`,
`STATE.md`/сессия/коммит обновлены.

## Решили

- **Архивация `add-validate`.** Артефакты `done` (4/4), задачи 21/21. Дельта
  `changes/add-validate/specs/validate/spec.md` (новая capability, только ADDED +
  `## Purpose`) синхронизирована в `openspec/specs/validate/spec.md`: заголовок
  `# validate Specification`, `## Purpose` дословно, 7 требований
  `REQ-VALIDATE-001…007` под единым `## Requirements`, без delta-заголовков и потерь
  (ссылка на контракт `design/validate-report.schema.json` остаётся относительной к
  change; сам контракт сохранён в архиве).
  Change перенесён в `openspec/changes/archive/2026-12-25-add-validate/` (`.openspec.yaml`,
  `design.md`, `design/validate-report.schema.json`, delta и `tasks.md` сохранены).
  `openspec validate --specs --strict` — 2 passed (`feed`, `validate`), 0 failed;
  `openspec list` — активен только `add-accounts` (28/35).
- **Следующий срез — хвост `add-accounts` / `CAP-CONTROL`** (выбор пользователя из двух
  вариантов: хвост `CAP-CONTROL` против снятия `Q-0039`/`Q-0022` для Gate 1
  `CAP-LEDGER`/`CAP-EXEC`). 6 задач раздела «Ролевая модель и барьеры открытия»:
  `User`/`AccountMembership` (`OWNER`/`WORK`/`VIEW`, ровно один `OWNER`), `ACCOUNT_OPEN`
  вне доменной модели; проверка ролей на границе до операции без побочных эффектов;
  холодная версионируемая конфигурация барьеров (`max_openings`, `opening_window`,
  `min_interval`, `post_stop_delay`, `min_genesis_amount`; значения — `Q-0038`, в live
  незаданный параметр = отказ); append-only журнал открытий; строка отчёта отдельно от
  касаний (`REQ-REPORT-004`); тесты. 7-я незакрытая задача `add-accounts` — семантика
  свёртки Ledger (`Q-0039`) и check-and-reserve (`Q-0022`) — остаётся отдельным блокером
  Gate 1 `CAP-LEDGER`/`CAP-EXEC`.
- **Сверка документ ↔ репозиторий.** `ADR-0024`: пути требований, контракта и задач
  переведены на `openspec/specs/validate/spec.md` и архивный каталог; добавлена сессия 18.
  `STATE.md`: фаза, таблица зрелости (спека `validate` и архив `add-validate` — приняты),
  раздел Gate и exit criteria переписан на `CAP-CONTROL`, «Следующая сессия» — срез
  `CAP-CONTROL`.

## Отложили

- Gate 1 `CAP-LEDGER`/`CAP-EXEC` — блокируют `Q-0039` (семантика свёртки исполнения) и
  `Q-0022` (граница транзакции check-and-reserve).
- Gate M1 / live — блокируют `Q-0038` (числа барьеров), `Q-0024` (haircut), `Q-0005`
  (числа в `05-nfr.md`); live-адаптеры физически отсутствуют (`ADR-0013`).
- Новых `Q` и `ADR` нет.

## Следующий шаг

Сессия 19: реализовать `CAP-CONTROL`/`CAP-REPORT` по 6 задачам `add-accounts/tasks.md`
(`REQ-CONTROL-003…006`, `REQ-REPORT-004`, `ADR-0022`, `ADR-0023`).

## Проверки

`openspec validate --specs --strict` — 2 passed, 0 failed; `openspec status --change
add-validate --json` до архивации — все артефакты `done`, `isComplete=true`; `openspec
list --json` — `add-validate` 21/21, `add-accounts` 28/35. Код не менялся, `mvn verify`
не перезапускался. Ветка `main`.

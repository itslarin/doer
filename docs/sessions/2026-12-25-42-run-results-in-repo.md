---
id: SESSION-2026-12-25-42
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADR-0033, ADR-0032, ADR-0031, REQ-STRATEGY-008, REQ-STRATEGY-009, NFR-01, Q-0044, sessions/2026-12-25-40-full-archive-run, sessions/2026-12-25-41-archive-in-repo]
---

# 2026-12-25 · 42 — версионируемые результаты прогонов в репозитории

**Цель сессии:** хранить результаты прогонов в репозитории во множественных
версиях с датой и временем в имени каталога, не перезаписывая прошлые и не
дублируя raw-архив.
**Exit:** CLI режим `--runs-dir`; `ADR-0033`/change `add-run-history` архивирован;
`data/runs/` с README и двумя версиями; `mvn verify` и `openspec validate
--specs --strict` зелёные; `STATE.md`/`04-capability-map`/сессия/коммит обновлены.

## Решили

- **CLI `--runs-dir <dir>`.** `ArchiveRunCli` создаёт версию
  `<UTC timestamp>` из `generatedAt` (`uuuu-MM-dd'T'HH-mm-ss'Z'`); при
  совпадении — суффикс `-2`, `-3`, …; существующие версии не перезаписываются.
  `--runs-dir` и прежний `--output-dir` взаимоисключающи. В версии пишутся
  `replay-summary.json`, `validation-report.json`, `coverage-report.json`,
  `strategy-config.json` (без BOM) и `run-manifest.json`
  (`archive-run-manifest-v1`: параметры, сезоны, sha256 входов, outputs).
  Временный `SourceFileStore` в режиме `--runs-dir` удаляется после прогона —
  raw-сырьё (~13 МБ) в версию не дублируется; архив и `sha256sums.txt` — в
  `data/archive/`.
- **`ADR-0033` и change `add-run-history`.** Новое требование
  `REQ-STRATEGY-009` (версионируемое хранение результатов), схема
  `design/run-manifest.schema.json`; `Q-0044` (deferred) — лимит/политика
  хранения и очистки версий, пока храним все.
- **Версии в репозитории.**
  - `data/runs/2026-12-25T20-00-00Z/` — артефакты прогона сессии 40, перенесены
    из temp; манифест собран по новой схеме (входы sha256 совпадают с
    `data/archive/`, `archive_dir` — фактический temp-путь того прогона).
  - `data/runs/2026-12-25T21-00-00Z/` — повторный полный прогон из
    `data/archive/` новым CLI (`--runs-dir data/runs`, 1000 реплик, ~158 с):
    те же метрики (27 972 матча, 25 в карантине, 21 876 ставок, turnover
    17 778 715.86, P&L −1 960 647.51, `REFUSED`); манифест с
    `archive_dir=data/archive`.
  - `data/runs/README.md` — конвенция, состав версии, команда запуска;
    `data/archive/README.md` обновлён на `--runs-dir data/runs`.
- **Тесты.** `ArchiveRunCliTest` + сценарий `--runs-dir`: две версии при
  одинаковом `--generated-at` (`…T12-00-00Z` и `…-2`), состав файлов,
  отсутствие `source/`, совпадение `validation-report.json`, поля манифеста.
  `mvn verify` — 263 unit + 15 IT, 0 failures/errors.

## Отложили

- Политику лимита/очистки версий (`Q-0044`, deferred): автоочистки нет.
- Gate M1 не пройден (прогон `REFUSED`, отрицательные CLV/ROI, калибровка);
  live/реальные деньги — `ADR-0013`.
- Выбор следующего среза/шага — сессия 43 (`Q-0043`/baseline-итерация,
  `CAP-INTAKE` после снятия блокирующих `Q`, `CAP-DETECT`).

## Следующий шаг

Сессия 43: выбрать следующий срез/шаг и зафиксировать Gate 1/exit criteria в
`STATE.md`; новые прогоны сохранять через `--runs-dir data/runs`.

## Проверки

- `openspec validate add-run-history --strict` — valid (до архивации);
  `design/run-manifest.schema.json` разобран как JSON.
- `mvn verify` — 263 unit + 15 IT, 0 failures/errors.
- `openspec validate --specs --strict` — 10 passed, 0 failed; активных change нет.
- `data/runs/`: две версии с датой/временем в именах, по 5 файлов без `source/`;
  сырьё и sha256 — в `data/archive/`.

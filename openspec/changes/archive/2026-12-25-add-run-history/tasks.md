# Tasks

## 1. Документы и контракты (Gate 1)
- [x] 1.1 `ADR-0033`; change `add-run-history`: proposal, дельта `strategy`
  (`REQ-STRATEGY-009`), `design.md`, `design/run-manifest.schema.json`,
  `tasks.md`; `openspec validate add-run-history --strict` зелёный, JSON-схема
  разбирается как JSON

## 2. Версионируемые результаты в CLI
- [x] 2.1 `ArchiveRunCli`: `--runs-dir <dir>` + взаимоисключение с
  `--output-dir`; каталог `<UTC timestamp>` (суффикс `-2`, `-3`, …); запись
  трёх отчётов, `strategy-config.json` без BOM, `run-manifest.json`
  (`archive-run-manifest-v1`); временный `SourceFileStore` удаляется, raw не
  дублируется
- [x] 2.2 Тест `ArchiveRunCliTest`: две версии при одинаковом `--generated-at`
  (`2026-12-25T12-00-00Z` и `-2`), состав файлов, отсутствие `source/`,
  детерминизм отчётов, поля манифеста

## 3. Хранение результатов в репозитории
- [x] 3.1 `data/runs/README.md` (конвенция, запуск, состав версии);
  сохранены версии `data/runs/2026-12-25T20-00-00Z/` (сессия 40) и
  `data/runs/2026-12-25T21-00-00Z/` (повторный прогон из `data/archive/`);
  `data/archive/README.md` обновлён на `--runs-dir data/runs`
- [x] 3.2 `mvn verify` зелёный, `openspec validate --specs --strict` зелёный;
  синхронизировать `openspec/specs/strategy/spec.md`; обновить `STATE.md`,
  `04-capability-map.md`, `questions.md` (`Q-0044`), сессию 42; коммит;
  архивировать change `add-run-history`

## Workflow follow-up
- Проверить архивную копию (дельта, design, schema, tasks) и зелёный
  `openspec validate --specs --strict`.

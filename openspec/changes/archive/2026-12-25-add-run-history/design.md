# Design: add-run-history

## Контекст

См. `proposal.md`, `docs/adr/ADR-0033-versioned-run-results.md`,
`docs/adr/ADR-0032-archive-data-in-repo.md`. `ArchiveRunCli` (`ADR-0031`)
требовал `--output-dir` и писал `replay-summary.json`,
`validation-report.json`, `coverage-report.json` + `source/`. После переноса
архива в `data/archive/` (`ADR-0032`) результаты прогонов нужно хранить в
репозитории в нескольких версиях с датой/временем в имени, не перезаписывая
старые и не дублируя 13 МБ raw-сырья в каждой версии.

## Goals / Non-Goals

**Goals:**
- режим `--runs-dir <dir>` с уникальным каталогом `<UTC timestamp>` (суффикс
  `-2`, `-3`, … при совпадении);
- полный состав версии: три JSON-отчёта, копия `strategy-config.json`,
  `run-manifest.json` (`archive-run-manifest-v1`);
- сохранение прежнего `--output-dir`; raw-сырьё в `--runs-dir` не пишется
  (временный `SourceFileStore` удаляется после прогона);
- сохранить в репо версии `data/runs/2026-12-25T20-00-00Z/` и
  `data/runs/2026-12-25T21-00-00Z/`.

**Non-Goals:**
- автоматическая ротация/удаление версий (политика — `Q-0044`, deferred);
- изменение контрактов `validate-report-v1`, `coverage-report-v1`,
  `strategy-config-v1`, Gate M1, AL-1 paper;
- хранение raw-копий в каждой версии.

## Decisions

### 1. Именование и уникальность

`ArchiveRunCli`:
- `--output-dir` и `--runs-dir` взаимоисключающи (ровно один обязателен);
- в режиме `--runs-dir` имя подкаталога —
  `DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH-mm-ss'Z'").withZone(ZoneOffset.UTC)`
  от `--generated-at`; при существовании — `-2`, `-3`, … (`Files.createDirectory`
  атомарно, без гонки);
- для `--runs-dir` `sourceFilesDir` — временный каталог, удаляется после
  прогона; `--output-dir` сохраняет прежнее `source/` с `SourceFileStore`.

### 2. Состав версии (`data/runs/<timestamp>/`)

- `replay-summary.json` — как в `REQ-STRATEGY-008` (с `seasons`);
- `validation-report.json` — `ValidationReportJson.encode` + `\n`;
- `coverage-report.json` — `CoverageReportJson.encode`;
- `strategy-config.json` — входной `strategy-config-v1` без UTF-8 BOM;
- `run-manifest.json` — детерминированный `archive-run-manifest-v1`
  (`design/run-manifest.schema.json`): `generated_at`, `report_id`,
  `archive_dir` (значение `--archive-dir` как передано), `seasons`, `league`,
  `strategy{name,version,config_schema_version,config_file}`,
  `parameters{account_id,genesis_at,bankroll,staking_fraction,lookback_hours,
  settlement_offset_hours,policy_version,constitution_version,bootstrap_seed,
  bootstrap_replicates}`, `inputs[{season,file,sha256}]`, `outputs` (отсортированы).

### 3. Хранение в репо

`data/runs/README.md` описывает конвенцию и запуск. В сессии 42:
- `data/runs/2026-12-25T20-00-00Z/` — артефакты прогона сессии 40 (перенесены
  из temp; манифест собран по тем же правилам, `archive_dir` — фактический
  temp-путь того прогона);
- `data/runs/2026-12-25T21-00-00Z/` — повторный прогон из `data/archive/` новым
  CLI (манифест с `archive_dir=data/archive`).
Метрики обеих версий совпадают (тот же конфиг/seed/replicates); отличаются
только `generated_at`/`report_id` и происхождение `archive_dir`.

## Risks / Trade-offs

- Каталог версии растёт ~130–140 КБ JSON; raw не дублируется.
- Нет автоочистки: старые версии копятся до решения `Q-0044`.
- Имя каталога зависит от `generated_at`: одинаковый timestamp даёт суффикс
  версии, что явно видно в имени.

## Migration Plan

1. `ADR-0033`; change `add-run-history` (proposal, дельта `REQ-STRATEGY-009`,
   design, `run-manifest.schema.json`, tasks); `openspec validate
   add-run-history --strict`.
2. Код `ArchiveRunCli` (`--runs-dir`, `createRunDir`, `manifestJson`,
   временный source store), тесты `ArchiveRunCliTest`.
3. Сохранить `data/runs/` (README + две версии), обновить `data/archive/README.md`.
4. `mvn verify`, `openspec validate --specs --strict`, синхронизировать
   основную `strategy`, обновить `STATE.md`/`04-capability-map`/`questions.md`
   (`Q-0044`)/сессию 42/коммит, архивировать change.

Откат: убрать `--runs-dir`-ветку и `data/runs/`; `--output-dir` и контракты
отчётов не меняются.

## Open Questions

- `Q-0044` — лимит/политика хранения и очистки версий прогонов (deferred; пока
  храним все версии). `Q-0043` — параметры baseline остаются явными.

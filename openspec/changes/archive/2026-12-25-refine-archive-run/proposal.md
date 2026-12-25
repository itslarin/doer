# refine-archive-run

## Why
`ArchiveRunCli` в срезе `add-strategy` умеет запускать только один сезон/лигу из
плоского каталога и пишет лишь `replay-summary.json`. Для прогона на полном
архиве (70 CSV, 10 лиг × 7 сезонов, 27 997 матчей) нужны пакетный запуск с
корректной атрибуцией сезонов, полный `ValidationReport` и отчёт покрытия, а
также устранение квадратичных пересчётов истории/поиска, которые делают полный
прогон невыполнимым по времени.

## What Changes
- Пакетный режим CLI `--seasons a,b,...`: подкаталог на сезон, детерминированный
  порядок файлов, URL `archive://<season>/<file>`; прежний `--season` сохраняется.
- CLI пишет `replay-summary.json` (с `seasons`), `validation-report.json`
  (`validate-report-v1`) и `coverage-report.json` (`coverage-report-v1`);
  `ArchiveRunResult.replay` агрегирует все запрошенные сезоны.
- Снятие UTF-8 BOM у `strategy-config-v1` при чтении CLI.
- Индексация/кэширование без изменения семантики: хронологический индекс и
  скользящее состояние `ArchiveFeatureSource`; индексы `InMemoryFeedStore` и
  точный поиск события в `CatalogRegistry`; кэш свёртки `InMemoryLedger`.
- Вне среза: новые стратегии/рынки, `CAP-INTAKE`/`CAP-DETECT`, live, Gate M1,
  числовые значения `Q-0043`, хранение полных CSV в репозитории.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `strategy`: добавляется `REQ-STRATEGY-008` — операционный прогон архива
  (пакетный запуск, артефакты `validate-report-v1`/`coverage-report-v1`,
  детерминизм, сохранение PIT-семантики при индексации).

## Impact
- Спецификации: `openspec/specs/strategy/spec.md` (дельта в этом change).
- Документы: `docs/adr/ADR-0031-archive-batch-run.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/02-glossary.md` (при необходимости),
  сессия 40.
- Код: `validate` (`ArchiveRunCli`, `ArchiveRunner`), `feed`
  (`ArchiveFeatureSource`, `InMemoryFeedStore`, `CoverageReportJson`),
  `catalog` (`CatalogRegistry`/`CatalogService`), `ledger` (`InMemoryLedger`);
  тесты unit.
- Данные: полные архивные CSV — внешние, вне репозитория; прогон в сессии 40.

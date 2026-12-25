# Tasks

## 1. Документы и контракты (Gate 1)
- [x] 1.1 `ADR-0031`; change `refine-archive-run`: proposal, дельта `strategy`
  (`REQ-STRATEGY-008`), `design.md`, `design/coverage-report.schema.json`,
  `tasks.md`; `openspec validate refine-archive-run --strict` зелёный, JSON-схема
  разбирается как JSON

## 2. Производительность без изменения семантики
- [x] 2.1 `InMemoryFeedStore`: кэш активного набора + индексы по `FixtureId`/
  сезону, инвалидация при `save`; тесты store зелёные
- [x] 2.2 `CatalogRegistry.findEvent` + `CatalogService.exactMatches` по ключу
  (без полного списка событий); тесты `CatalogService`/`CatalogRegistry` зелёные
- [x] 2.3 `InMemoryLedger`: кэш `LedgerState` на счёт со сбросом при `append`;
  тесты ledger/exec зелёные
- [x] 2.4 `ArchiveFeatureSource`: хронологический индекс + скользящее состояние
  по горизонту `asOf`, сброс при обратном ходе; тесты PIT/детерминизм/порядок,
  сравнение с эталонным пересчётом

## 3. Пакетный CLI и артефакты
- [x] 3.1 `CoverageReportJson` (`coverage-report-v1`, детерминированный JSON,
  сверка с `design/coverage-report.schema.json`); тест
- [x] 3.2 `ArchiveRunCli`: `--seasons` (подкаталоги сезонов) + прежний `--season`,
  URL `archive://<season>/<file>`, снятие BOM у конфига; запись
  `replay-summary.json` (+`seasons`), `validation-report.json`,
  `coverage-report.json`, `source/`
- [x] 3.3 `ArchiveRunner`: базовый replay агрегирует все сезоны запроса; тест
  многолетнего прогона и воспроизводимости
- [x] 3.4 Тест `ArchiveRunCliTest`: пакетный запуск на sample-фикстурах
  (два сезона), проверка артефактов/декодирования `ValidationReport`/coverage

## 4. Проверки и закрытие
- [x] 4.1 `mvn verify` зелёный (unit + Testcontainers IT), `openspec validate
  refine-archive-run --strict` и `--specs --strict` зелёные; сценарии
  `REQ-STRATEGY-008` сверены с тестами
- [x] 4.2 Синхронизировать `openspec/specs/strategy/spec.md` с дельтой; обновить
  `STATE.md`, `04-capability-map.md`, `02-glossary.md` при необходимости, сессию
  40; коммит `spec:`
- [x] 4.3 Операционный прогон на полном архиве (70 CSV, внешний temp-каталог,
  явный `strategy-config-v1`): записать результаты/выводы в сессию 40, полные CSV
  в репозиторий не добавлять
- [x] 4.4 Архивировать change `refine-archive-run`

## Workflow follow-up
- Проверить архивную копию (дельта, design, schema, tasks) и зелёный
  `openspec validate --specs --strict`.

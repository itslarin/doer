---
id: ADR-0033
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [ADR-0032, ADR-0031, ADR-0030, REQ-STRATEGY-008, NFR-01, Q-0044, sessions/2026-12-25-40-full-archive-run, sessions/2026-12-25-41-archive-in-repo, sessions/2026-12-25-42-run-results-in-repo]
open_questions: [Q-0044]
---
# ADR-0033: Версионируемое хранение результатов прогонов в репозитории

## Контекст
Полный архив теперь хранится в репозитории (`ADR-0032`), а `ArchiveRunCli`
(`ADR-0031`) пишет результаты в произвольный `--output-dir`; прогон сессии 40
лежал в temp-каталоге и не версионировался. Для сравнения прогонов и аудита
результаты нужно хранить в репозитории в нескольких версиях, не перезаписывая
предыдущие, причём имя файла/папки должно содержать дату и время. Сырьевые CSV
уже в `data/archive/`; дублировать ~13 МБ raw-копий в каждой версии прогона
нецелесообразно.

## Решение
1. **Режим вывода `--runs-dir <dir>`.** `ArchiveRunCli` создаёт новый подкаталог
   `<dir>/<UTC timestamp>`, где timestamp — системное время запуска в формате
   `uuuu-MM-dd'T'HH-mm-ss'Z'` (дата и время в имени; `ADR-0034` заменил
   `--generated-at` на системное время). Если каталог уже
   существует, берётся первый свободный суффикс `-2`, `-3`, …; существующие
   версии не перезаписываются. Прежний `--output-dir` (плоский режим с
   `source/`) сохраняется для ad-hoc запусков; флаги взаимоисключающи.
2. **Содержимое версии.** В каталоге прогона:
   `replay-summary.json`, `validation-report.json` (`validate-report-v1`),
   `coverage-report.json` (`coverage-report-v1`), `strategy-config.json`
   (точная входная конфигурация без BOM) и `run-manifest.json`
   (`archive-run-manifest-v1`). Raw-сырьё в версию не дублируется: входы
   перечислены в манифесте с sha256 и ссылаются на `data/archive/`
   (`sha256sums.txt`).
3. **`run-manifest.json` (`archive-run-manifest-v1`).** Стабильный по структуре JSON:
   `generated_at`, `report_id`, `archive_dir`, `seasons`, `league`, `strategy`
   (имя/версия/версия схемы конфига/файл), `parameters` (счёт, genesis, банкролл,
   доля ставки, lookback, offset, версии политики/конституции, seed, replicates),
   `inputs` (`season`, `file`, `sha256`), `outputs`. Схема —
   `openspec/changes/add-run-history/design/run-manifest.schema.json`
   (после архивации — `.../archive/2026-12-25-add-run-history/design/...`).
4. **Раскладка в репозитории.** `data/runs/<timestamp>/` — версии результатов;
   `data/runs/README.md` описывает конвенцию и команду запуска. В сессии 42
   сохранены две версии: `data/runs/2026-12-25T20-00-00Z/` (артефакты прогона
   сессии 40; `archive_dir` в манифесте — фактический temp-путь того запуска) и
   `data/runs/2026-12-25T21-00-00Z/` (повторный прогон из `data/archive/` новым
   CLI). Обе версии дают одинаковые метрики (отчёт детерминирован при тех же
   конфиге/seed/replicates).
5. **Хранение и чистка.** Пока храним все версии; автоматическая ротация/удаление
   не выполняется, политика лимита — `Q-0044` (deferred). Gate M1, AL-1 paper,
   `ADR-0013`, контракты `validate-report-v1`/`coverage-report-v1` не меняются.

## Компромиссы
- Каждая версия добавляет ~130–140 КБ JSON (без raw-дублей); Git хранит историю.
- Имя каталога берётся из системного времени (`ADR-0034`; ранее — из
  `--generated-at`, удалённого из-за риска человеческой ошибки); при совпадении
  секунды добавляется суффикс версии.
- Автоочистки нет: репозиторий растёт, пока не принято решение `Q-0044`.

## Где реализовано/обеспечено
- Требование: `openspec/specs/strategy/spec.md` (`REQ-STRATEGY-009`).
- Контракт: `openspec/changes/archive/2026-12-25-add-run-history/design.md`,
  `design/run-manifest.schema.json`.
- Код: `src/main/kotlin/com/example/doer/validate/ArchiveRunCli.kt` (`--runs-dir`,
  `createRunDir`, `manifestJson`, `RUN_MANIFEST_SCHEMA`).
- Данные/результаты: `data/runs/README.md`,
  `data/runs/2026-12-25T20-00-00Z/`, `data/runs/2026-12-25T21-00-00Z/`.
- Тесты: `src/test/kotlin/com/example/doer/archive/ArchiveRunCliTest.kt`.
- Сессия: `docs/sessions/2026-12-25-42-run-results-in-repo.md`.

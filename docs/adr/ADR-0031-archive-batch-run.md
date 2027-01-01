---
id: ADR-0031
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [ADR-0030, ADR-0024, REQ-STRATEGY-006, REQ-STRATEGY-008, REQ-VALIDATE-001, J-07, sessions/2026-12-25-40-full-archive-run]
open_questions: [Q-0043]
---
# ADR-0031: Пакетный архивный прогон и артефакты полного прогона

## Контекст
Операционный слой `add-strategy` (`ArchiveRunner`/`ArchiveRunCli`) запускал один
сезон/лигу из плоского каталога CSV и писал только `replay-summary.json`.
Полный архив — 70 CSV (10 лиг × 7 сезонов, 27 997 матчей) — требует пакетного
прогона с корректной атрибуцией сезона каждому файлу, записи полного
`ValidationReport` (`validate-report-v1`) и отчёта покрытия. Кроме того,
`ArchiveFeatureSource` пересчитывал историю на каждый запрос, а
`InMemoryFeedStore`/`CatalogService`/`InMemoryLedger` делали линейный поиск/полную
свёртку на каждый матч — на полном архиве это неприемлемо по времени.

## Решение

1. **Раскладка входа — явная, без угадывания.** `ArchiveRunCli`:
   - `--season <id>` — прежний режим: плоский `--archive-dir/*.csv`, всем файлам
     назначается сезон `<id>`;
   - `--seasons <a,b,...>` — пакетный режим: каждый сезон `<id>` читается из
     подкаталога `<archive-dir>/<id>/*.csv`; файлы сортируются по сезону и имени.
     Режимы взаимоисключающи; при отсутствии обоих — явная ошибка.
   - `league` (опционально) остаётся фильтром/метаданными; лига строки берётся из
     `Div` CSV, как и раньше (`REQ-FEED-006`).
   - URL сырья — `archive://<season>/<file>`; `season` строки = сезон файла.
   - Альтернативы: автоопределение сезона из имени файла (отвергнуто —
     неявная эвристика, ломается на произвольных именах) и один сезон на запуск
     (отвергнуто — не даёт pooled-валидацию и отчёт по всему архиву).

2. **Артефакты прогона.** В `--output-dir` пишутся детерминированно:
   - `replay-summary.json` — сводка (существующие поля + `seasons`);
   - `validation-report.json` — `ValidationReportJson.encode` контракта
     `validate-report-v1` (при `runValidation=true`, в CLI всегда);
   - `coverage-report.json` — `coverage-report-v1` (`rows`, `season_clv`,
     `season_market_clv`; доли — decimal-строки, порядок канонический,
     `design/coverage-report.schema.json`);
   - `source/` — `SourceFileStore` (сырьё sha256 + provenance).
   `ArchiveRunResult.replay` агрегирует базовые replay-прогоны всех запрошенных
   сезонов тем же объединением, что `RunValidation` (turnover/P&L/ROI/CLV
   skeleton; атрибуция сезона в ставках сохраняется).

3. **Конфигурация стратегии.** `strategy-config-v1` читается как UTF-8; ведущий
   BOM снимается CLI до `BaselineStrategyConfigJson.decode` (JSON-парсер остаётся
   строгим к содержимому). Параметры по-прежнему без дефолтов (`Q-0043`).

4. **Производительность без изменения семантики PIT.**
   - `ArchiveFeatureSource` один раз строит хронологический индекс завершённых
     матчей (с `availableAt = kickoff + settlementOffsetHours`) и ведёт
     скользящее состояние Elo/формы/отдыха по ключу горизонта `asOf`; при
     обратном ходе времени состояние пересоздаётся. Результат совпадает с
     прежним пересчётом «с нуля» для каждого `asOf` (`REQ-STRATEGY-002`).
   - `InMemoryFeedStore` кэширует активный набор и индексирует по `FixtureId`/
     сезону (инвалидация при `save`); `CatalogRegistry` получает точный поиск
     события по ключу `(league,date,home,away)` для `CatalogService`;
     `InMemoryLedger` кэширует свёртку и сбрасывает её при `append`.
   Все оптимизации — внутренние; контракты и результаты прежние.

5. **Границы.** Всё остаётся in-memory paper-прогоном: БД не требуется, live
   адаптеров нет (`ADR-0013`), Gate M1 и пороги не меняются. Полные CSV на
   момент сессии 40 были внешними; с сессии 41 `ADR-0032` переносит их в
   репозиторий (`data/archive/`).

## Компромиссы
- Пакетный режим требует раскладки файлов по подкаталогам сезонов; зато нет
  эвристики и легко проверить покрытие по сезону.
- Скользящее состояние фич хранит кэш по горизонту `asOf`; при хаотичном
  порядке запросов возможен пересчёт, но при хронологическом replay он
  линейный.
- `InMemoryLedger` остаётся in-memory кэшем полной свёртки; для 27 997 матчей
  достаточно, персистентный JDBC-путь не подменяется.

## Где реализовано/обеспечено
- Требование: `openspec/specs/strategy/spec.md` (`REQ-STRATEGY-008`, синхронизировано
  из change `refine-archive-run`, архивирован `2026-12-25-refine-archive-run`).
- Контракты: `openspec/changes/archive/2026-12-25-refine-archive-run/design.md`,
  `design/coverage-report.schema.json`, `validate-report.schema.json` (архив
  `add-validate`), `strategy-config.schema.json` (архив `add-strategy`).
- Реализация: `src/main/kotlin/com/example/doer/validate/ArchiveRunCli.kt`,
  `ArchiveRunner.kt`, `src/main/kotlin/com/example/doer/feed/CoverageReportJson.kt`,
  `feed/ArchiveFeatureSource.kt`, `feed/ArchiveFeedSession.kt`,
  `feed/adapter/outbound/csv/InMemoryFeedStore.kt`, `catalog/CatalogRegistry.kt`,
  `catalog/CatalogService.kt`, `ledger/InMemoryLedger.kt`.
- Тесты: `src/test/kotlin/com/example/doer/archive/ArchiveRunCliTest.kt`,
  `archive/ArchiveRunnerTest.kt`, `feed/ArchiveFeatureSourceTest.kt`,
  `feed/CoverageReportJsonTest.kt`, существующие тесты store/catalog/ledger.
- Сессия: `docs/sessions/2026-12-25-40-full-archive-run.md`.

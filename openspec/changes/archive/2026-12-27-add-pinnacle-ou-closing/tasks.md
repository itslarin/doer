# Tasks

## 1. Маппинг CSV
- [x] 1.1 `feed/adapter/outbound/csv/ColumnMapping.kt`: опциональная группа
  `PINNACLE / OU_2_5 / CLOSING` из `PC>2.5`/`PC<2.5`.
- [x] 1.2 `feed/adapter/outbound/csv/SchemaVariants.kt`: отказ при частичном наборе
  `PC`-колонок; `feed/FeedProperties.kt`: `parserVersion = feed-csv-v2`.

## 2. Тесты
- [x] 2.1 `CsvFeedAdapterTest`: маппинг, `clvEligible`, пустая пара,
  карантин неполной/невалидной пары.
- [x] 2.2 `SchemaUnknownTest`: частичные `PC`-колонки; `FeedModuleTest`:
  `feed-csv-v2`.
- [x] 2.3 `CoverageReportTest`: `OU_2_5` `clvEligibleShare`/`seasonMarketClv`;
  `ArchiveRunnerTest`: `closingMarketOdds`/CLV для totals-ставки.

## 3. Прогон и документы
- [x] 3.1 `mvn clean verify`; полный totals-прогон на `data/archive/` в новую
  версию `data/runs/`.
- [x] 3.2 `ADR-0046`, закрыть `Q-0049`; обновить `STATE.md`,
  `04-capability-map.md`, `research/venue-economics.md`, README архивов,
  сессия 61.
- [x] 3.3 Синхронизировать `REQ-FEED-012` в `openspec/specs/feed/spec.md`;
  архивировать change; сверка «документ ↔ репозиторий»; коммит.

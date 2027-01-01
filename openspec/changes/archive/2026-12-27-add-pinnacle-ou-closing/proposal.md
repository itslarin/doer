# add-pinnacle-ou-closing

## Why
`Q-0049` возник из-за отсутствия эталона Pinnacle closing для `OU_2_5`: totals-
прогон получил `CLV_NOT_SIGNIFICANT`/`COVERAGE_INSUFFICIENT`. Проверка архива
показала, что во всех 70 CSV `data/archive/` уже есть колонки `PC>2.5`/`PC<2.5`
(closing Pinnacle over/under 2.5), но `ColumnMapping` их не маппит. Нужно
подключить этот источник и проверить totals-прогон заново.

## What Changes
- `ColumnMapping` для `AVG_2019_PLUS`: опциональная группа
  `PINNACLE / OU_2_5 / CLOSING`, `OVER → PC>2.5`, `UNDER → PC<2.5`.
- `SchemaVariants`: частичный набор `PC>2.5`/`PC<2.5` (только одна колонка) —
  явный отказ схемы, как для частичного Pinnacle 1X2 closing.
- `FeedProperties.parserVersion`: `feed-csv-v1` → `feed-csv-v2` (изменились
  производные записи, `REQ-FEED-001`).
- Пустые `PC`-значения в строке пропускаются (опциональная группа); неполная
  пара, коэффициент ≤ 1 или overround вне 1.0–1.25 — карантин по
  `REQ-FEED-006`.
- Тесты CSV-адаптера, схемы и покрытия; перепрогон totals на полном архиве;
  закрытие `Q-0049` с оговоркой покрытия (91,8% в целом, 25/26 — 44,5%).
- Вне среза: маппинг `data/archive-movement/` в `CAP-CATALOG`, live-поток,
  изменение Gate M1/`ReplayRunner`/`RunValidation`.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `feed`: `ADDED REQ-FEED-012` (Pinnacle closing OU 2.5 из CSV архива).

## Impact
- Спека: `openspec/specs/feed/spec.md` (после синхронизации/архивации change).
- Документы: `docs/adr/ADR-0046-pinnacle-ou-closing-csv.md`, `docs/STATE.md`,
  `docs/questions.md` (`Q-0049`), `docs/research/venue-economics.md`,
  `docs/04-capability-map.md`, `data/archive/README.md`,
  `data/runs/README.md`, сессия 61.
- Код: `feed/adapter/outbound/csv/ColumnMapping.kt`, `SchemaVariants.kt`,
  `feed/FeedProperties.kt`; тесты `CsvFeedAdapterTest`, `SchemaUnknownTest`,
  `CoverageReportTest`, `FeedModuleTest`, `ArchiveRunnerTest`.
- `ReplayRunner`/`RunValidation`/`GateM1`/`PolicyCertificate`/`pom.xml`/
  `data/archive-movement/` не меняются; новый totals-прогон добавляется в
  `data/runs/`.

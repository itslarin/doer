# Tasks

База путей: `src/main/kotlin/com/example/doer/`

## Предусловия
- [x] `shared/` — словарь и `ClockPort` (выдаётся отдельным файлом, см. ports)
- [x] `catalog/CatalogApi.kt` — минимальный резолв `(league, date, home, away) -> FixtureId`
  (без него REQ-FEED-006 «неразрешённая идентичность» нечем проверить)

## Загрузка и сырьё — REQ-FEED-001
- [x] `feed/adapter/outbound/csv/SourceFileStore.kt` — сохранение байтов, sha256, retrieved_at
- [x] `feed/domain/SourceFile.kt` + версия парсера в производных записях
- [x] Повторный разбор из сохранённого сырья без обращения к сети

## Схема — REQ-FEED-002
- [x] `feed/adapter/outbound/csv/SchemaVariants.kt` — реестр `BB_2015_2019`, `AVG_2019_PLUS`
- [x] `feed/adapter/outbound/csv/ColumnMapping.kt` — маппинг колонок в контракт
- [x] Явный отказ на неизвестном варианте, ни одна запись не проходит

## Снимки цен — REQ-FEED-003
- [x] `feed/adapter/outbound/csv/CsvFeedAdapter.kt` — `PriceQuote` для 1X2 и OU_2_5
- [x] `feed/FeedProperties.kt` — `prematch-lookback-hours`, по умолчанию 72
- [x] Консервативный `as_of = kickoff − lookback`, `as_of_known = false` для PREMATCH
- [x] Запись `lookback_hours_applied` в каждую котировку
- [x] Отказ интерполировать внутриигровую историю

## Результаты — REQ-FEED-004
- [x] `feed/domain/MatchResult.kt` + производные исходы 1X2 и тотала 2.5
  (канонический тип — `shared/Model.kt`; `ResultsTest` покрывает производные исходы)
- [x] Статусы `PENDING` / `VOID`, исходы не вычисляются при отсутствии результата
- [x] Сохранение результатов для матчей без ставок

## Идентичность и целостность — REQ-FEED-006
- [x] `feed/application/LoadArchive.kt` — вызов CATALOG, карантин при отказе
- [x] `feed/adapter/outbound/csv/QuarantineSink.kt` — причины из enum контракта
- [x] Валидация: odds > 1.0, полнота исходов, overround в 1.0–1.25, парсинг даты
- [x] Идемпотентность по sha256 + ключу записи

## Доступ — REQ-FEED-005
- [x] `feed/PricePort.kt`, `feed/HistoryPort.kt`
- [x] PIT-запрос: `CLOSING` не отдаётся раньше закрытия
- [x] Признак `as_of_known` пробрасывается вызывающей стороне

## Отчёт — REQ-FEED-007
- [x] `feed/application/BuildCoverageReport.kt` — `CoverageRow` по лиге × сезону × рынку × букмекеру × снимку
- [x] Флаг `clv_eligible` (наличие Pinnacle closing)
- [x] Доля исключённых из CLV **по каждому сезону**

## Replay
- [x] `feed/adapter/inbound/replay/ReplayRunner.kt` — прогон завершённого сезона через `ClockPort`

## Тесты
- [x] `feed/adapter/outbound/csv/CsvFeedAdapterTest.kt` — оба варианта схемы, BOM, битые строки
- [x] `feed/SchemaUnknownTest.kt` — отказ на неизвестной схеме
- [x] `feed/ConservativeAsOfTest.kt` — as_of и lookback_hours_applied
- [x] `feed/PointInTimeTest.kt` — CLOSING не выдаётся раньше закрытия
- [x] `feed/QuarantineTest.kt` — все причины, тихих исправлений нет
- [x] `feed/IdempotencyTest.kt` — повторная загрузка того же sha256
- [x] `feed/CoverageReportTest.kt` — покрытие по сезонам, clv_eligible
- [x] `feed/FeedModuleTest.kt` — `@ApplicationModuleTest`
- [x] `ReplaySmokeIT.kt` — сквозной прогон одного сезона
- [x] `src/test/resources/fixtures/E0-2425-sample.csv`, `E0-1819-sample.csv`

# Tasks

База путей: `src/main/kotlin/com/example/doer/`

## Предусловия
- [ ] `shared/` — словарь и `ClockPort` (выдаётся отдельным файлом, см. ports)
- [ ] `catalog/CatalogApi.kt` — минимальный резолв `(league, date, home, away) -> FixtureId`
  (без него REQ-FEED-006 «неразрешённая идентичность» нечем проверить)

## Загрузка и сырьё — REQ-FEED-001
- [ ] `feed/adapter/out/csv/SourceFileStore.kt` — сохранение байтов, sha256, retrieved_at
- [ ] `feed/domain/SourceFile.kt` + версия парсера в производных записях
- [ ] Повторный разбор из сохранённого сырья без обращения к сети

## Схема — REQ-FEED-002
- [ ] `feed/adapter/out/csv/SchemaVariants.kt` — реестр `BB_2015_2019`, `AVG_2019_PLUS`
- [ ] `feed/adapter/out/csv/ColumnMapping.kt` — маппинг колонок в контракт
- [ ] Явный отказ на неизвестном варианте, ни одна запись не проходит

## Снимки цен — REQ-FEED-003
- [ ] `feed/adapter/out/csv/CsvFeedAdapter.kt` — `PriceQuote` для 1X2 и OU_2_5
- [ ] `feed/FeedProperties.kt` — `prematch-lookback-hours`, по умолчанию 72
- [ ] Консервативный `as_of = kickoff − lookback`, `as_of_known = false` для PREMATCH
- [ ] Запись `lookback_hours_applied` в каждую котировку
- [ ] Отказ интерполировать внутриигровую историю

## Результаты — REQ-FEED-004
- [ ] `feed/domain/MatchResult.kt` + производные исходы 1X2 и тотала 2.5
- [ ] Статусы `PENDING` / `VOID`, исходы не вычисляются при отсутствии результата
- [ ] Сохранение результатов для матчей без ставок

## Идентичность и целостность — REQ-FEED-006
- [ ] `feed/application/LoadArchive.kt` — вызов CATALOG, карантин при отказе
- [ ] `feed/adapter/out/csv/QuarantineSink.kt` — причины из enum контракта
- [ ] Валидация: odds > 1.0, полнота исходов, overround в 1.0–1.25, парсинг даты
- [ ] Идемпотентность по sha256 + ключу записи

## Доступ — REQ-FEED-005
- [ ] `feed/PricePort.kt`, `feed/HistoryPort.kt`
- [ ] PIT-запрос: `CLOSING` не отдаётся раньше закрытия
- [ ] Признак `as_of_known` пробрасывается вызывающей стороне

## Отчёт — REQ-FEED-007
- [ ] `feed/application/BuildCoverageReport.kt` — `CoverageRow` по лиге × сезону × рынку × букмекеру × снимку
- [ ] Флаг `clv_eligible` (наличие Pinnacle closing)
- [ ] Доля исключённых из CLV **по каждому сезону**

## Replay
- [ ] `feed/adapter/in/replay/ReplayRunner.kt` — прогон завершённого сезона через `ClockPort`

## Тесты
- [ ] `feed/adapter/out/csv/CsvFeedAdapterTest.kt` — оба варианта схемы, BOM, битые строки
- [ ] `feed/SchemaUnknownTest.kt` — отказ на неизвестной схеме
- [ ] `feed/ConservativeAsOfTest.kt` — as_of и lookback_hours_applied
- [ ] `feed/PointInTimeTest.kt` — CLOSING не выдаётся раньше закрытия
- [ ] `feed/QuarantineTest.kt` — все причины, тихих исправлений нет
- [ ] `feed/IdempotencyTest.kt` — повторная загрузка того же sha256
- [ ] `feed/CoverageReportTest.kt` — покрытие по сезонам, clv_eligible
- [ ] `feed/FeedModuleTest.kt` — `@ApplicationModuleTest`
- [ ] `ReplaySmokeIT.kt` — сквозной прогон одного сезона
- [ ] `src/test/resources/fixtures/E0-2425-sample.csv`, `E0-1819-sample.csv`
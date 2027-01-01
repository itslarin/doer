---
id: SESSION-2026-12-25-10
status: reviewed
maturity: L2-specified
updated: 2026-12-25
sources: [STATE, add-feed, Q-0040]
---

# 2026-12-25 · 10 — feed-CSV адаптер и минимальный catalog (срез данных)

**Цель сессии (вариант A):** минимальный `catalog`-резолв и `feed-csv` адаптер с PIT-доступом
и тестами на двух вариантах схемы. **Exit:** оба семпла читаются, неизвестная схема
отвергается, `CLOSING` не отдаётся раньше закрытия, повторная загрузка идемпотентна,
`mvn test` зелёный.

## Решили

- **`catalog/CatalogApi.kt`:** порт `resolve(leagueCode, date, home, away) -> FixtureId?`
  и минимальная реализация `ExactMatchCatalog` (точное совпадение по явно
  зарегистрированным событиям; алиасы/fuzzy — позже в `CAP-CATALOG`).
- **Сырьё (`feed/domain/SourceFile.kt`, `feed/adapter/outbound/csv/SourceFileStore.kt`):**
  байты хранятся по sha256 (`raw/<sha>.csv`), метаданные — `meta/<fileId>.properties`
  (`retrieved_at`, `schema_variant`, `parser_version`, лига/сезон). Один URL может иметь
  несколько версий с разными sha256 — обе сохраняются, прежняя не перезаписывается;
  повторное `(url, sha256)` идемпотентно. `SourceFileStore` переживает перезапуск
  (читает метаданные с диска).
- **Схемы (`SchemaVariants.kt`, `ColumnMapping.kt`):** `BB_2015_2019` (`BbAv*`, только
  PREMATCH) и `AVG_2019_PLUS` (`Avg*` + closing `AvgC*`, опционально Pinnacle closing
  `PSCH/PSCD/PSCA`). Неизвестный набор колонок — `UnknownSchemaException` с перечнем
  нераспознанных/недостающих колонок; загрузка отклоняется целиком, сырьё и записи
  не сохраняются. Частичный набор Pinnacle closing — отказ схемы.
- **Котировки (`CsvFeedAdapter.kt`):** 1X2 и OU_2_5, `MARKET_AVG` (PREMATCH/CLOSING)
  и `PINNACLE` (CLOSING 1X2, если полный и валидный). `as_of = kickoff − lookback` для
  PREMATCH (`as_of_known=false`, `lookback_hours_applied`), `as_of = kickoff` для
  CLOSING (`as_of_known=true`). `clv_eligible` — наличие валидного Pinnacle closing
  у матча. Валидация: odds > 1.0, полнота исходов, overround ∈ [1.0, 1.25], дата/время
  разбираются; при любой ошибке строка целиком в карантин с причиной из контракта.
  `FeedProperties`: `prematchLookbackHours=72`, `settlementOffsetHours=48`,
  `parserVersion=feed-csv-v1`.
- **Результаты (`shared/Model.kt`, `CsvFeedAdapter`):** `MatchResult` для всех строк;
  FINISHED при наличии голов, VOID по `FTR=V`, иначе PENDING; производные исходы 1X2
  и OU_2_5 не вычисляются при PENDING/VOID.
- **Загрузка (`feed/application/LoadArchive.kt`):** сохранение сырья → идемпотентность
  по `(fileId, parserVersion)` → разбор → резолв через `CatalogApi` → карантин
  `IDENTITY_UNRESOLVED` / `DUPLICATE_FIXTURE` → запись в `FeedStore`. `reparse(fileId,
  parserVersion)` читает сохранённые байты (без сети), сохраняет прежние производные
  с прежней версией парсера и делает активной новую.
- **PIT-доступ (`InMemoryFeedStore.kt`):** реализует `FeedStore`, `PricePort.latest` и
  `HistoryPort`: отдаёт только снимки с `as_of <= T`; `CLOSING` (as_of=kickoff) не
  виден до закрытия; `PricePort.latest` выбирает последний снимок по каждому исходу
  (`CLOSING` после закрытия, `PREMATCH` до), учитывает `maxAge`; `result` виден только
  с `kickoff + settlementOffset`. Внутриигровая история — `InPlayHistory.Unavailable`
  («гранулярность недоступна»), без интерполяции.
- **Допущение скелета (вынесено в `Q-0040`):** время архива трактуется как
  `Europe/London`; при пустом `Time` используется консервативный конец дня 23:59.
  Требует проверки чувствительностью до Gate 1/live.
- **Тесты:** `CatalogApiTest`, `CsvFeedAdapterTest` (оба варианта схемы, BOM, битая
  строка), `SchemaUnknownTest`, `ConservativeAsOfTest`, `PointInTimeTest`,
  `QuarantineTest` (все 7 причин), `IdempotencyTest` (повтор, смена файла URL,
  переразбор), `ResultsTest`; фикстуры `E0-2425-sample.csv`, `E0-1819-sample.csv`.

## Отложили

- `BuildCoverageReport` и `CoverageReportTest`, `clv_eligible_share` по сезонам (`REQ-FEED-007`).
- `FeedModuleTest` (`@ApplicationModuleTest`), `PaperVenueAdapter`, `ReplayRunner`,
  `ReplaySmokeIT` — следующий срез.
- Хранилище производных FEED в БД (сейчас in-memory; сырьё — на диске).

## Следующий шаг

Закрыть `CAP-FEED` отчётом покрытия и довести до первого прогона: `PaperVenueAdapter`,
`ReplayRunner`, replay завершённого сезона с отчётом и пометкой «стратегия-заглушка,
не доказательство» (`STATE.md`).

## Проверки

`mvn test` зелёный: 55 тестов (26 новых, включая существующий Testcontainers Postgres);
`openspec validate add-feed --strict` зелёный. Ветка `spec/s10-feed-adapter`.

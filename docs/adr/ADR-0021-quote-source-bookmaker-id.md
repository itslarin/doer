---
id: ADR-0021
status: accepted
maturity: L2-specified
updated: 2027-01-01
sources: [Q-0037, Q-0049, REQ-FEED-003, REQ-FEED-012, ADR-0010, ADR-0012, ADR-0014, RES-01, feed-records.schema.json]
supersedes: []
---
# ADR-0021: источник котировки — `BookmakerId`, а не `VenueId`

## Контекст
`REQ-FEED-003` требует, чтобы снимок цены нёс источник котировки, а
`feed-records.schema.json` требует у `PriceQuote` поле `bookmaker` — сырую метку
источника (`PINNACLE`, `MARKET_AVG`, `MARKET_MAX`, `B365`, ...). В `Model.kt Quote`
был только `venueId: VenueId`, а `ADR-0014` перечислял `VenueId` среди записей
котировок.

При этом `Venue` по глоссарию — площадка исполнения (адаптер, кастодиальность,
ликвидность, балансы в ledger). Агрегаты архива `MARKET_AVG`/`MARKET_MAX` — не
площадки исполнения; `available(accountId, venueId)` и `reportedBalance` относятся
только к площадкам. Смешение в одном типе искажает семантику и мешает явно
выбирать эталон CLV (`ADR-0010`, `ADR-0012`: Pinnacle closing) среди источников.

Варианты `Q-0037`: (A) `VenueId` в `Quote` трактовать как метку источника;
(B) ввести отдельный `BookmakerId`; (C) оставить `bookmaker` только в feed-слое,
не передавая источник в доменный `Quote`. Выбран **B**.

## Решение
1. **`BookmakerId`** — идентификатор источника котировки: букмекер, биржа или
   агрегат архива (`PINNACLE`, `MARKET_AVG`, `MARKET_MAX`, `B365`). Это отдельный
   тип, не `VenueId`: источник данных и площадка исполнения — разные сущности.
2. **`Quote`** несёт `bookmakerId: BookmakerId` вместо `venueId`; каждый снимок
   однозначно указывает источник котировки.
3. **`PricePort.latest`** принимает `bookmakerId: BookmakerId` — фильтр по
   источнику котировки. `HistoryPort.quotes` возвращает снимки с `bookmakerId`.
4. **`VenueId`** остаётся у исполнения, заявок, позиций, ledger-событий и
   балансов (`OrderRequest`, `VenuePort`, `LedgerPort`); `available(accountId, venueId)`
   и `reportedBalance` относятся только к площадкам исполнения.
5. **Feed-контракт:** `bookmaker` в `feed-records.schema.json` — сырая метка
   источника; при нормализации она канонизируется в `BookmakerId` (исходная метка
   сохраняется в `CoverageRow`). В глоссарии `Bookmaker` отделён от `Source`
   (автор рекомендаций) и `Venue` (площадка исполнения).
6. **`ADR-0014`** уточнён: шов `VenueId` относится к исполнению, заявкам, ledger и
   балансам; котировки идентифицируют источник через `BookmakerId`. Для live-площадки
   соответствие `VenueId ↔ BookmakerId` задаёт адаптер площадки; агрегаты архива
   остаются только источниками котировок.
7. **CLV и эталон:** выборка Pinnacle closing по `ADR-0010`/`ADR-0012` читает
   котировку по `BookmakerId`; `clvEligible` остаётся производным признаком снимка.
8. **Pinnacle closing OU 2.5 из CSV-архива (`Q-0049` закрыт).** В схеме
   `AVG_2019_PLUS` добавляется опциональная группа
   `PINNACLE / Market.OU_2_5 / Snapshot.CLOSING`: `Selection.OVER → PC>2.5`,
   `Selection.UNDER → PC<2.5`, `required = false`. `CsvFeedAdapter` назначает
   `asOf = kickoff`, `asOfKnown = true`, `lookbackHoursApplied = null`;
   `clvEligibleMarkets` помечает `OU_2_5` как `clvEligible` только при принятом
   полном наборе Pinnacle closing (обе стороны). Существующие `MARKET_AVG`
   OU-котировки остаются доступны для стратегии/ROI; `State`/`Market`/`Selection`
   не меняются. Обе ячейки `PC` пусты — группа пропускается, строка остаётся
   принятой; одна ячейка пуста — `MISSING_SELECTION`; коэффициент ≤ 1 —
   `ODDS_OUT_OF_RANGE`; overround вне 1.0–1.25 — `OVERROUND_IMPLAUSIBLE`
   (карантин `REQ-FEED-006`, без тихого исправления). `SchemaVariants.detect`
   отклоняет частичный набор `PC>2.5`/`PC<2.5` (только одна колонка) как
   неполный Pinnacle closing OU 2.5. `FeedProperties.parserVersion` повышен
   `feed-csv-v1` → `feed-csv-v2`: производные записи изменились, идемпотентность
   по `(file_id, parser_version)` не смешивает старые и новые (`REQ-FEED-001`);
   сырьё и sha256 не меняются. Покрытие: 25 689 из 27 997 строк (91,8%) с обеими
   непустыми колонками; 25 683 пригодны после фильтра `0/0` (3 строки) и
   overround < 1 (3 строки); сезон 25/26 — 1 789 из 4 020 (44,5%). В полном
   архиве это переводит 6 строк в карантин (было 25, стало 31; загружено
   27 966). Ограничение покрытия 25/26 сохраняется (`REQ-FEED-007`,
   `REQ-VALIDATE-006`, `Q-0025`); Gate M1 не ослабляется. Перепрогон totals
   `data/runs/2026-12-27T00-06-49Z/` с тем же явным конфигом получил доступные
   CLV/калибровку, но модель их провалила (`CALIBRATION_FAILED`, CLV
   отрицательный, ROI −7.69%) — `REFUSED`; внешние платные источники и маппинг
   `data/archive-movement/match_closing.parquet` в `Q-0049` не нужны.

## Компромиссы
- Больше типов и правок контрактов (`Model.kt`, `PricePort`, тесты, глоссарий,
  `ADR-0014`), чем при варианте A.
- Для live-адаптера нужно явное соответствие `BookmakerId` и `VenueId`; в скелете
  paper-площадка не обязана совпадать с архивным источником котировки.
- `bookmaker` в JSON-контракте остаётся строкой (сырая метка); канонизация в
  `BookmakerId` выполняется на границе feed-адаптера.

## Где реализовано/обеспечено
- Словарь: `src/main/kotlin/com/example/doer/shared/Model.kt` (`BookmakerId`),
  `src/main/kotlin/com/example/doer/shared/soccer/SoccerModels.kt`
  (`Quote.bookmakerId`; `Quote` не содержит `VenueId`).
- Порт: `src/main/kotlin/com/example/doer/feed/PricePort.kt`
  (`latest(bookmakerId: BookmakerId, ...)`).
- Тесты: `src/test/kotlin/com/example/doer/shared/AccountModelTest.kt`
  (`BookmakerId` в ID-типах; тест «источник котировки — BookmakerId, не VenueId»).
- Документы: `docs/glossary/_index.md` (`Bookmaker`, коллизия `Venue` ≠ `Bookmaker`),
  `docs/adr/ADR-0014-multi-venue-seams.md` (уточнение), `docs/questions.md`
  (`Q-0037` closed).
- Канонизация `bookmaker` → `BookmakerId`: `feed/soccer/internal/adapter/outbound/csv/ColumnMapping.kt`,
  `CsvFeedAdapter.kt` (`MARKET_AVG`, `PINNACLE`), `LoadArchive.kt`; сырьё и provenance —
  `feed/soccer/internal/domain/SourceFile.kt` + `SourceFileStore.kt`; тесты
  `CsvFeedAdapterTest`, `PointInTimeTest`, `ConservativeAsOfTest`.
- Pinnacle closing OU 2.5 (`Q-0049` закрыт): `feed/soccer/internal/adapter/outbound/csv/ColumnMapping.kt`
  (группа `PINNACLE/OU_2_5/CLOSING`), `SchemaVariants.kt` (частичные
  `PC`-колонки), `feed/soccer/internal/configuration/FeedProperties.kt` (`feed-csv-v2`); тесты
  `CsvFeedAdapterTest`, `SchemaUnknownTest`, `CoverageReportTest`,
  `FeedModuleTest`, `archive/ArchiveRunnerTest`; требование `REQ-FEED-012`;
  прогон `data/runs/2026-12-27T00-06-49Z/`.
- Осталось вне среза: подключение живых адаптеров площадок (разрешены
  `ADR-0049`); отчёт покрытия — `BuildCoverageReport`.

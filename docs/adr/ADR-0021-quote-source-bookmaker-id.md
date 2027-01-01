---
id: ADR-0021
status: accepted
maturity: L2-specified
updated: 2026-12-25
sources: [Q-0037, REQ-FEED-003, ADR-0010, ADR-0012, ADR-0014, feed-records.schema.json]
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

## Компромиссы
- Больше типов и правок контрактов (`Model.kt`, `PricePort`, тесты, глоссарий,
  `ADR-0014`), чем при варианте A.
- Для live-адаптера нужно явное соответствие `BookmakerId` и `VenueId`; в скелете
  paper-площадка не обязана совпадать с архивным источником котировки.
- `bookmaker` в JSON-контракте остаётся строкой (сырая метка); канонизация в
  `BookmakerId` выполняется на границе feed-адаптера.

## Где реализовано/обеспечено
- Словарь: `src/main/kotlin/com/example/doer/shared/Model.kt` (`BookmakerId`,
  `Quote.bookmakerId`; `Quote` не содержит `VenueId`).
- Порт: `src/main/kotlin/com/example/doer/feed/PricePort.kt`
  (`latest(bookmakerId: BookmakerId, ...)`).
- Тесты: `src/test/kotlin/com/example/doer/shared/AccountModelTest.kt`
  (`BookmakerId` в ID-типах; тест «источник котировки — BookmakerId, не VenueId»).
- Документы: `docs/02-glossary.md` (`Bookmaker`, коллизия `Venue` ≠ `Bookmaker`),
  `docs/adr/ADR-0014-multi-venue-seams.md` (уточнение), `docs/questions.md`
  (`Q-0037` closed).
- Канонизация `bookmaker` → `BookmakerId`: `feed/adapter/outbound/csv/ColumnMapping.kt`,
  `CsvFeedAdapter.kt` (`MARKET_AVG`, `PINNACLE`), `LoadArchive.kt`; сырьё и provenance —
  `feed/domain/SourceFile.kt` + `SourceFileStore.kt`; тесты
  `CsvFeedAdapterTest`, `PointInTimeTest`, `ConservativeAsOfTest`.
- Осталось вне среза: подключение живых адаптеров площадок (отдельный артефакт,
  `ADR-0013`); отчёт покрытия — `BuildCoverageReport`.

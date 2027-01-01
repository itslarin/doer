# add-market-line-port

## Why
В `CAP-FEED` есть только `PricePort`/`HistoryPort` над снимками `Quote`
(`PREMATCH`/`CLOSING`, рынки MVP `X1X2`/`OU_2_5`), а исследовательский архив
`data/archive-movement/` (timestamped-тики 1X2, AH и тотала) не имеет контракта
PIT-доступа (`Q-0045`). Будущему live-API-адаптеру также нужен единый порт
получения линии на дату/время. Пользователь выбрал срез: только порт и
адаптеры, без нового хранилища; `latest` и `history`; `asOf` — время, на
которое линия исполнима (отдельного `observedAt` нет).

## What Changes
- Новый порт `CAP-FEED` `MarketLinePort` с `latest(LineQuery)` и
  `history(LineHistoryQuery)` и моделью `MarketLine` для `X1X2`/`AH`/`OU`.
- Исторический адаптер `ParquetMarketLineAdapter` для
  `data/archive-movement/` (корень среза + `rest/`, три Parquet-таблицы) через
  DuckDB JDBC; без нового хранилища и без копий сырья.
- `asOf`/`at` — только время исполнимой линии; тики позже `asOf`/`to` не
  возвращаются, значения не интерполируются; `maxAge` — граница устаревания
  для будущего live-адаптера.
- Live-адаптер в сборке не появляется (`ADR-0013`); существующие
  `PricePort`/`HistoryPort`, CSV-адаптер, `ArchiveRunCli`, `Market` и денежные
  capability не меняются.
- `Q-0045` закрывается в части контракта и исторического адаптера; `Q-0046`
  остаётся deferred.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `feed`: `ADDED REQ-FEED-008` (порт рыночных линий `latest`/`history`) и
  `ADDED REQ-FEED-009` (исторический Parquet-адаптер архива движения линий).

## Impact
- Основная спека: `openspec/specs/feed/spec.md` (после синхронизации/архивации
  change; в change — дельта `specs/feed/spec.md`).
- Документы: `docs/adr/ADR-0041-market-line-port.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/02-glossary.md`, `docs/questions.md`,
  сессия 56.
- Код: `feed/MarketLinePort.kt`, `feed/adapter/outbound/parquet/ParquetMarketLineAdapter.kt`,
  тесты `MarketLinePortTest`, `ParquetMarketLineAdapterTest`; `pom.xml` —
  зависимость `duckdb_jdbc`.
- Данные: `data/archive-movement/` без изменений. Gate M1, `PolicyCertificate`,
  `RunValidation`, `ArchiveRunCli`, `ReplayRunner`, live-адаптеры, денежные
  capability не затрагиваются.

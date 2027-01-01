# Tasks

## 1. API и Spring wiring
- [x] 1.1 `feed/adapter/inbound/web/MarketLineController.kt`:
  `GET /api/lines/latest` и `/history`, JSON `{"lines":[...]}` / `{"error":...}`,
  парсинг `market`/`asOf`/`from`/`to`/`maxAge`/`line`/`bookmakerId`.
- [x] 1.2 `feed/MarketLineConfiguration.kt`: bean `MarketLinePort` из
  `FeedProperties.archiveMovementRoot`;
  `validate/hypothesis/adapter/inbound/parquet/LineObservationConfiguration.kt`:
  beans `LineMatchSource`/`ObservationSource`.

## 2. Батч-история
- [x] 2.1 `MarketLineBatchSource.historyBatch` в `feed/MarketLinePort.kt`.
- [x] 2.2 `ParquetMarketLineAdapter.historyBatch`: чтение пачками по 500
  `match_id` через DuckDB `IN`, PIT-фильтры, сортировка.
- [x] 2.3 `LineObservationSource`: чанки по 500 матчей, использование батча или
  fallback на `history`.

## 3. Тесты
- [x] 3.1 `MarketLineControllerTest`: latest/history JSON, snake_case,
  decimal-строки, пустой результат, 400 на неверные параметры.
- [x] 3.2 `ParquetMarketLineAdapterTest`: `historyBatch` == `history` по набору
  событий и фильтру линии.
- [x] 3.3 `LineObservationSourceTest`: батч-путь и fallback; `FeedModuleTest`:
  Spring-бин порта.

## 4. Документы и проверки
- [x] 4.1 `ADR-0044`; обновить `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/research/hypothesis-evaluation.md`, сессия 59.
- [x] 4.2 Синхронизировать `REQ-FEED-010…011` в `openspec/specs/feed/spec.md`;
  архивировать change.
- [x] 4.3 `mvn verify`; `openspec validate --specs --strict`; сверка
  «документ ↔ репозиторий»; коммит сессии 59.

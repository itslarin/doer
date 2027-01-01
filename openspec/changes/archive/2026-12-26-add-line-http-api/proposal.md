# add-line-http-api

## Why
`MarketLinePort`/`ParquetMarketLineAdapter` уже есть (`ADR-0041`), но сервис не
отдаёт линии наружу, Spring wiring порта отсутствует, а `LineObservationSource`
делает один `history`-запрос на матч. Нужен read-only HTTP-слой над портом и
батч-чтение для исследовательских прогонов.

## What Changes
- Read-only HTTP API `MarketLineController`: `GET /api/lines/latest` и
  `GET /api/lines/history` с JSON `{"lines":[...]}`, ISO-8601 временем,
  decimal-строками, `400 {"error":"..."}` и `200 {"lines":[]}` для пустого
  результата; без записи/мутаций.
- Spring wiring: `MarketLinePort` из `FeedProperties.archiveMovementRoot`;
  `ObservationSource`/`LineMatchSource` для `LineObservationSource`.
- Опциональный `MarketLineBatchSource.historyBatch`; `ParquetMarketLineAdapter`
  читает пачками по 500 `match_id`; `LineObservationSource` использует батч или
  fallback на `history`, результаты эквивалентны.
- Вне среза: live-адаптер, аутентификация/rate limit, новое хранилище, маппинг
  `match_id` в `CAP-CATALOG` (отдельный шаг).

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `feed`: `ADDED REQ-FEED-010` (read-only HTTP API линий) и
  `ADDED REQ-FEED-011` (батч-история линий).

## Impact
- Спека: `openspec/specs/feed/spec.md` (после синхронизации/архивации change).
- Документы: `docs/adr/ADR-0044-line-http-api-and-batch.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, сессия 59.
- Код: `feed/adapter/inbound/web/MarketLineController.kt`,
  `feed/MarketLineConfiguration.kt`, `MarketLineBatchSource`/Parquet/LineObservationSource;
  тесты контроллера, батча и Spring wiring.
- `pom.xml`, `data/archive-movement/`, `data/hypotheses/`, Gate M1,
  `PolicyCertificate`, live и денежные capability не затрагиваются.

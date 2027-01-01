# Design: add-line-http-api

## Context
См. `proposal.md` и `ADR-0044`. `MarketLinePort` есть, но HTTP/Spring-слоя и
батч-чтения нет. Сервис уже Spring Boot/Modulith; MVC-зависимость присутствует.
`FeedProperties` уже конфигурирует feed; `MarketLineConfiguration` добавляет бин
порта.

## Goals / Non-Goals
**Goals:**
- Read-only HTTP API `latest`/`history` с детерминированным JSON и 400 на
  неверные параметры.
- Spring-бин `MarketLinePort` и `ObservationSource`; конфиг корня архива.
- Батч-история для `LineObservationSource` и Parquet-адаптера с fallback.

**Non-Goals:**
- Аутентификация/API-ключи/rate limit, live-адаптер, новое хранилище/кэш,
  запись линий, маппинг `match_id` в `CAP-CATALOG`, изменение Gate M1/схем.

## Decisions
1. **HTTP-контракт.** `GET /api/lines/latest` и `/history` в
   `feed/adapter/inbound/web/MarketLineController`. Все параметры строковые с ручным
   парсингом, чтобы ошибки были единым JSON `{"error": ...}`; `market` —
   `X1X2|AH|OU`; время — `Instant`; `maxAge` — `Duration`; `line`/`odds` —
   decimal-строки. Ответ `{"lines": [...]}`; пустой список — 200.
   - Альтернатива: path-параметры/отдельные DTO с Jackson-аннотациями —
     отклонено: проще и стабильнее maps/строковые поля без привязки к версии
     Jackson 3.
2. **Spring.** `MarketLineConfiguration` (`@Bean MarketLinePort`) читает
   `FeedProperties.archiveMovementRoot`; `LineObservationConfiguration` задаёт
   `LineMatchSource`/`ObservationSource` с `LineDropObservationRule`.
3. **Батч.** `MarketLineBatchSource` — опциональный контракт в `feed`, не
   ломающий `MarketLinePort`. `ParquetMarketLineAdapter.historyBatch` формирует
   `WHERE match_id IN (?, ...)` чанками 500, затем применяет те же фильтры
   `line`/времени и сортировку, что `history`. `LineObservationSource` идёт
   чанками 500 матчей; `maxKickoff` чанка — верхняя граница запроса, затем
   фильтр `at <= kickoff` по каждому событию; fallback — `history`.
4. **Вне среза.** Аутентификация/rate limit не вводятся без отдельной политики;
   маппинг `match_id` → `CAP-CATALOG` требует решения о канонической
   идентичности архива и остаётся следующим шагом.

## Risks / Trade-offs
- Публичный доступ к API без auth недопустим; сейчас локальный/paper-контур.
- `IN`-чанки всё ещё сканируют Parquet несколько раз; кэш/проекции можно
  добавить позже, контракт батча уже уменьшает число запросов с 40k до ~80.
- Батч возвращает все тики до `maxKickoff` чанка; лишние тики отсекаются в
  источнике по `kickoff`; на больших чанках это компромисс память/скорость.
- `FixtureId=match_id` сохраняется; канонический `CAP-CATALOG`-маппинг не
  реализован в этом срезе.

## Migration Plan
Совместимое добавление; существующие порты/адаптеры не ломаются. Синхронизировать
`REQ-FEED-010…011` в `openspec/specs/feed/spec.md`; архивировать change;
обновить документы/сессию.

## Open Questions
- `Q-0046` (права/условия источников) — deferred.
- Канонический маппинг `match_id` в `CAP-CATALOG` — отдельный следующий шаг.

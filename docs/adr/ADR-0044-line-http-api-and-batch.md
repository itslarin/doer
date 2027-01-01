---
id: ADR-0044
status: accepted
maturity: L3-implementable
updated: 2026-12-26
sources: [ADR-0041, ADR-0042]
open_questions: [Q-0046]
---
# ADR-0044: Read-only HTTP API линий, Spring wiring и батч-история

## Контекст
`MarketLinePort` и `ParquetMarketLineAdapter` (`ADR-0041`) закрывают доступ к
линиям на уровне порта, но сервис не отдаёт их наружу: контроллеров/HTTP-API нет,
а `LineObservationSource` (`ADR-0042`) делает один `history`-запрос на матч,
что слишком медленно для полного архива. Нужен первый сервисный срез без
live-адаптера и без нового хранилища.

## Решение
1. **Read-only HTTP API.** В `feed/adapter/inbound/web` добавлен
   `MarketLineController`:
   - `GET /api/lines/latest?fixtureId=&market=&asOf=[&bookmakerId=&line=&maxAge=]`
   - `GET /api/lines/history?fixtureId=&market=&from=&to=[&bookmakerId=&line=]`
   - `market`: `X1X2|AH|OU`; время — ISO-8601 Instant; `maxAge` — ISO-8601
     Duration; `line` — decimal-строка.
   - Ответ `{"lines":[...]}` с полями `fixture_id`, `bookmaker_id`, `market`,
     `line` (строка/null), `at` (ISO-8601), `odds` (строки BigDecimal);
     пустой результат — `200 {"lines":[]}`; ошибка параметров — `400
     {"error":"..."}`. Только чтение; записи и мутаций нет.
   - Аутентификация/ключи и rate limit в срез не входят: API рассчитан на
     локальный/paper-контур; перед внешним развёртыванием нужен отдельный
     security-срез.
2. **Spring wiring.** `MarketLineConfiguration` создаёт бин `MarketLinePort` из
   `FeedProperties.archiveMovementRoot` (по умолчанию `data/archive-movement`);
   `LineObservationConfiguration` создаёт бины `LineMatchSource` и
   `ObservationSource` (`LineObservationSource` + `LineDropObservationRule`).
   Новых зависимостей и изменений `pom.xml` нет.
3. **Батч-история.** Добавлен опциональный `MarketLineBatchSource.historyBatch`
   с той же PIT-семантикой, что `history` (замкнутый диапазон, без будущих
   тиков/интерполяции, опциональный `line`). `ParquetMarketLineAdapter`
   реализует его пачками по 500 `match_id` через DuckDB `IN`; `LineObservationSource`
   обрабатывает матчи чанками по 500: использует `historyBatch`, если порт его
   реализует, иначе откатывается на `history` по одному событию. Результаты
   наблюдений эквивалентны; `EvaluateHypothesis` не меняется.
4. **Границы.** Live-адаптер на момент решения отсутствует (позднее разрешён
   `ADR-0049`), Gate M1 и `PolicyCertificate` не меняются, `pom.xml` не меняется. Маппинг архивного
   `match_id` в канонический `FixtureId` `CAP-CATALOG` в этот срез **не входит**:
   нужен отдельный выбор канонической идентичности/алиасов архива; сейчас
   `FixtureId=match_id` сохраняется как архивная идентичность.

## Рассмотренные альтернативы
- **Отдавать порт только как bean без HTTP.** Отклонено: пользователь выбрал
  сервисный слой с read-only API.
- **Сначала добавить БД/кэш линий.** Отклонено: в срезе только порт+адаптеры и
  батч; кэш/хранилище можно добавить позже за портом.
- **Сразу включить API-key/rate limit.** Отклонено: нет решения по модели
  доступа/ключам; не вводить произвольную политику; вынесено в security-срез.
- **Один запрос `history` на матч.** Отклонено: для полного `rest/` неприемлемо;
  батч-контракт опционален, fallback сохранён.

## Риски и компромиссы
- HTTP API без аутентификации нельзя выставлять в публичную сеть; сейчас это
  локальный read-only слой.
- Батч читает строки по `match_id` пачками; для очень больших выборок всё ещё
  возможна оптимизация проекций/фильтра по времени в SQL, но контракт уже
  позволяет избежать 40 000 соединений.
- Маппинг `match_id` в `CAP-CATALOG` остаётся открытым следующим шагом;
  архивная идентичность не смешивается с канонической без отдельного решения.
- `line`/`odds` передаются строками — совместимо с `BigDecimal`-контрактами,
  но клиенту нужно парсить decimal.

## Где реализовано/обеспечено
- API: `src/main/kotlin/com/example/doer/feed/internal/adapter/inbound/web/MarketLineController.kt`.
- Spring: `src/main/kotlin/com/example/doer/feed/soccer/internal/configuration/MarketLineConfiguration.kt`,
  `src/main/kotlin/com/example/doer/validate/soccer/internal/configuration/LineObservationConfiguration.kt`;
  `FeedProperties.archiveMovementRoot`.
- Батч: `src/main/kotlin/com/example/doer/feed/MarketLinePort.kt`
  (`MarketLineBatchSource`),
  `src/main/kotlin/com/example/doer/feed/soccer/internal/adapter/outbound/parquet/ParquetMarketLineAdapter.kt`,
  `src/main/kotlin/com/example/doer/validate/soccer/internal/application/LineObservationSource.kt`.
- Тесты: `MarketLineControllerTest`, `ParquetMarketLineAdapterTest`
  (`historyBatch`), `LineObservationSourceTest` (batch/fallback), `FeedModuleTest`
  (Spring wiring).
- Спека: `openspec/specs/feed/spec.md` (`REQ-FEED-010…011`).
- Документы: `docs/STATE.md`, `docs/04-capability-map.md`.

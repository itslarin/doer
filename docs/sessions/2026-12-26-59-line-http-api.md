---
id: SESSION-2026-12-26-59
status: reviewed
maturity: L3-implementable
updated: 2026-12-26
sources: [STATE, ADR-0044, ADR-0041, ADR-0042, openspec/changes/archive/2026-12-26-add-line-http-api]
open_questions: [Q-0046]
---

# 2026-12-26 · 59 — read-only HTTP API линий, Spring wiring и батч-история

**Цель сессии:** сделать сервисный слой над `MarketLinePort`: read-only HTTP
API `latest`/`history`, Spring-бины порта/источника наблюдений и батч-чтение
линий для исследовательских прогонов; без live-адаптера и нового хранилища.
**Exit:** `MarketLineController`, `MarketLineConfiguration`,
`LineObservationConfiguration`, `MarketLineBatchSource`/батч в
`ParquetMarketLineAdapter` и `LineObservationSource`, тесты, `ADR-0044`,
`REQ-FEED-010…011`, change архивирован; `mvn clean verify` и
`openspec validate --specs --strict` зелёные; документы/сессия/коммит.

## Решили

- **HTTP API.** `GET /api/lines/latest` (`fixtureId`, `market`, `asOf`,
  опционально `bookmakerId`/`line`/`maxAge`) и `GET /api/lines/history`
  (`fixtureId`, `market`, `from`, `to`, опционально `bookmakerId`/`line`).
  Ответ `{"lines":[...]}` с `fixture_id`, `bookmaker_id`, `market`, `line`
  (decimal-строка/null), `at` (ISO-8601), `odds` (decimal-строки); пусто —
  `200 {"lines":[]}`; ошибка параметров — `400 {"error":"..."}`. Только чтение;
  аутентификация/rate limit вынесены в отдельный security-срез.
- **Spring wiring.** `MarketLineConfiguration` создаёт `MarketLinePort` из
  `FeedProperties.archiveMovementRoot` (`data/archive-movement` по умолчанию);
  `LineObservationConfiguration` — `LineMatchSource` и `ObservationSource`
  (`LineObservationSource` + `LineDropObservationRule`). `pom.xml` не менялся.
- **Батч.** Добавлен опциональный `MarketLineBatchSource.historyBatch` с той же
  PIT-семантикой, что `history`. `ParquetMarketLineAdapter` читает пачками по
  500 `match_id` через DuckDB `IN`; `LineObservationSource` идёт чанками по 500
  матчей, использует батч или fallback на `history`; `EvaluateHypothesis` не
  менялся.
- **Границы.** Маппинг `match_id` в канонический `FixtureId` `CAP-CATALOG` в
  срез не вошёл: нужен отдельный выбор канонической идентичности архива;
  `FixtureId=match_id` сохраняется. Live-адаптер отсутствует (`ADR-0013`),
  Gate M1/`PolicyCertificate`/денежные capability не менялись.
- **Процесс.** `ADR-0044`; `REQ-FEED-010…011` синхронизированы в
  `openspec/specs/feed/spec.md` (11 требований), change перенесён в
  `openspec/changes/archive/2026-12-26-add-line-http-api/`.

## Проверки

- `MarketLineControllerTest` — 3 теста: JSON latest/history, snake_case,
  decimal-строки, пустой результат, 400 на неверные параметры.
- `ParquetMarketLineAdapterTest` — 6 тестов: добавлен `historyBatch` ==
  `history` (X1X2 и OU 2.5).
- `LineObservationSourceTest` — 3 теста: батч-путь и fallback; `FeedModuleTest`
  проверяет Spring-бин `MarketLinePort`.
- `mvn clean verify` — **364 unit + 15 IT, 0 failures/errors** (чистая сборка
  обязательна после изменения сигнатуры `FeedProperties`; инкрементальная
  сборка оставляла старые test-классы).
- `openspec validate add-line-http-api --strict` — valid до архивации;
  `openspec validate --specs --strict` — 10 passed, 0 failed; активных change
  нет.
- Сверка «документ ↔ репозиторий»: пути классов/тестов/архива существуют;
  `data/archive-movement/`, `data/hypotheses/`, `pom.xml` не менялись.

## Отложили

- Аутентификация/ключи/rate limit для HTTP API; маппинг `match_id` в
  `CAP-CATALOG`; live-адаптер/`Q-0046`; новая гипотеза/прогон (сессия 60+);
  оптимизация SQL-проекций/кэша батча; `Q-0043`, `CAP-INTAKE`, `CAP-DETECT`.

## Следующий шаг

Сессия 60: либо маппинг `data/archive-movement` → `CAP-CATALOG`
(канонические `FixtureId`/алиасы), либо пре-регистрация/прогон новой
`line-drop` гипотезы через `LineObservationSource` + `HypothesisCli` с учётом
`ADR-0043` (exploratory, не Gate M1).

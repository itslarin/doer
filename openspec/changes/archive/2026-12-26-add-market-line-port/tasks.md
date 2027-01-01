# Tasks

## 1. Контракт и исторический адаптер
- [x] 1.1 `src/main/kotlin/com/example/doer/feed/MarketLinePort.kt`: `LineMarket`,
  `MarketLine`, `LineQuery`, `LineHistoryQuery`, `MarketLinePort` (`latest` и
  `history`), валидация исходов/линии/диапазона/`maxAge`, PIT-контракт
  `at` — время исполнения, без `observedAt`.
- [x] 1.2 `src/main/kotlin/com/example/doer/feed/adapter/outbound/parquet/ParquetMarketLineAdapter.kt`:
  чтение `data/archive-movement/` (корень + `rest/`) для `X1X2`/`AH`/`OU` через
  DuckDB JDBC, нормализация `BookmakerId`, фильтр `suspended`/невалидных строк,
  сортировка/выбор latest без будущих тиков.
- [x] 1.3 `pom.xml`: зависимость `org.duckdb:duckdb_jdbc` (изолирована в
  Parquet-адаптере).

## 2. Тесты
- [x] 2.1 `MarketLinePortTest`: инварианты `MarketLine`, `LineQuery`,
  `LineHistoryQuery`.
- [x] 2.2 `ParquetMarketLineAdapterTest`: `latest`/`history` на реальном архиве
  (срез и `rest/`), `X1X2`/`AH`/`OU`, замкнутый диапазон, `maxAge`, фильтр
  букмекера/линии, пустой ответ для неизвестного/нечислового события.

## 3. Документы и процесс
- [x] 3.1 `docs/adr/ADR-0041-market-line-port.md` (`accepted`,
  `L3-implementable`); обновить `docs/STATE.md`, `docs/04-capability-map.md`,
  `docs/02-glossary.md`, `docs/questions.md` (`Q-0045` closed, `Q-0046`
  deferred), `docs/sessions/2026-12-26-56-market-line-port.md`.
- [x] 3.2 Синхронизировать `REQ-FEED-008…009` в
  `openspec/specs/feed/spec.md`; `openspec validate --specs --strict` зелёный.

## 4. Проверки
- [x] 4.1 `mvn -q test -Dtest="com.example.doer.feed.MarketLinePortTest,com.example.doer.feed.adapter.outbound.parquet.ParquetMarketLineAdapterTest"` — зелёный.
- [x] 4.2 `mvn verify` — зелёный (unit + IT, Docker Testcontainers).
- [x] 4.3 Сверка «документ ↔ репозиторий»; `git status`/`git diff` без лишних
  файлов; коммит сессии 56.

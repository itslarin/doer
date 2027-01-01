# Design: add-market-line-port

## Context
См. `proposal.md` и `ADR-0041`. `CAP-FEED` уже имеет `PricePort.latest` и
`HistoryPort.quotes` для снимков `Quote` (`PREMATCH`/`CLOSING`) CSV-архива.
Тиковые данные `data/archive-movement/` (3 рынка, 4 букмекера, timestamped
`ts_utc`/`seq`) в PIT-слой не подключены (`Q-0045`), а будущему API-адаптеру
нужен единый порт линии на дату/время. Решение пользователя (сессия 56):
только порт и адаптеры; `latest` и `history`; `asOf` — время, на которое линия
исполнима; отдельного `observedAt` нет.

## Goals / Non-Goals
**Goals:**
- Единый контракт `MarketLinePort` для исторического и будущего live-источника.
- Исторический адаптер `data/archive-movement/` (срез + `rest/`) без нового
  хранилища и без изменения существующих `Quote`-контрактов.
- Явная PIT-семантика: `asOf`/`range`, время исполнения `at`, без будущих
  тиков и интерполяции.

**Non-Goals:**
- Новое хранилище/БД/кэш линий, копии Parquet, live-адаптер, изменение
  `GateM1`/`PolicyCertificate`/`RunValidation`/`ArchiveRunCli`/`ReplayRunner`.
- Расширение `Market`/правил расчёта `AH` и произвольных тоталов в
  `CAP-STRATEGY`/`CAP-VALIDATE`; миграция `archive-movement` в `CAP-CATALOG`.
- Права/условия будущего API-провайдера (`Q-0046` и отдельные условия).

## Decisions
1. **Порт и типы.** В `feed/MarketLinePort.kt`: `LineMarket = X1X2 | AH | OU`;
   `MarketLine(fixtureId, bookmakerId, market, line, at, odds)` с проверкой
   полноты исходов и коэффициентов `> 1`; `LineQuery(fixtureId, market, asOf,
   bookmakerId?, line?, maxAge?)`; `LineHistoryQuery(fixtureId, market, from,
   to, bookmakerId?, line?)`; интерфейс `MarketLinePort { latest; history }`.
   - **Почему не `Quote`:** `Quote` — исход-коэффициент с `Snapshot =
     PREMATCH|CLOSING`; не выражает тики, `AH`/линии и историю изменений.
   - **Альтернатива:** добавить поля в `Quote`/`PricePort` — ломает
     существующие контракты и тесты; отклонено.
2. **`asOf` и `at`.** `asOf` — момент, на который нужна линия; `at` — время,
   на которое линия исполнима (архивный `ts_utc`). Поля `observedAt`/
   `availableAt` не вводятся: архив считается источником исполнимой линии на
   указанное время (решение пользователя). `latest` выбирает последний тик
   `<= asOf` (по `(at, seq)`), `history` — замкнутый `[from, to]` в порядке
   `(at, seq, bookmaker)`. `maxAge` фильтрует устаревание в `latest`; `history`
   его не применяет.
3. **Исторический адаптер.** `feed/adapter/outbound/parquet/ParquetMarketLineAdapter`
   читает `odds_1x2.parquet`, `odds_ah.parquet`, `odds_ou.parquet` из корня
   `data/archive-movement/` и `rest/` (если файл есть). Parquet читается через
   DuckDB JDBC (`org.duckdb:duckdb_jdbc`), без копирования/индексации данных.
   `bookmaker` → `BookmakerId` в верхнем регистре; `suspended != 0` и
   неполные/невалидные коэффициенты пропускаются; `at = Instant.parse(ts_utc)`.
   `FixtureId.value` — числовой `match_id` архива (временная архивная
   идентичность; API-адаптер позже резолвит событие каталогом).
   - **Альтернатива:** Python/pyarrow subprocess — внешний процесс в сервисе;
     отклонено. Свой Parquet-reader — объём/риск; отклонено.
4. **Будущий live-адаптер.** Реализует `MarketLinePort` с `asOf = now` и
   `maxAge`; внешние ID события маппятся через `CAP-CATALOG`; класса в сборке
   нет (`ADR-0013`, Gate M1). Условия API-провайдера — отдельно от `Q-0046`.
5. **Границы.** `FeedStore`/`PricePort`/`HistoryPort`/CSV/`ArchiveRunCli` не
   меняются; `AH` и произвольные линии остаются сырыми данными порта; MVP
   `Market` не расширяется.

## Risks / Trade-offs
- Новая runtime-зависимость DuckDB (нативный компонент) — изолирована в
  адаптере; требует проверить `mvn verify` и `mvn dependency:tree`.
- `FixtureId = match_id` — временная идентичность; при интеграции в каталог
  потребуется отдельный маппинг.
- `at = ts_utc` без `observedAt` — осознанное доверие провенансу архива;
  дата получения снимка в порт не входит.
- Без хранилища запросы читают Parquet на каждый вызов; для исследовательского
  объёма приемлемо, кэш можно добавить за портом позже.
- `latest` без `line` берёт последний тик по букмекеру; при появлении
  параллельных линий в одном тике потребуется уточнение контракта (отдельный
  вопрос/ADR).

## Migration Plan
Совместимое добавление: новые типы/порт/адаптер и зависимость; существующие
вызовы не меняются. Синхронизировать `REQ-FEED-008…009` в
`openspec/specs/feed/spec.md`; закрыть `Q-0045`; обновить документы и сессию.

## Open Questions
- `Q-0046` (deferred): права первоисточника Kaggle-архива и будущего API;
  не блокирует paper-порт/адаптер.

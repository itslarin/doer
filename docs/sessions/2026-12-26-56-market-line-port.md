---
id: SESSION-2026-12-26-56
status: reviewed
maturity: L3-implementable
updated: 2026-12-26
sources: [STATE, ADR-0041, ADR-0038, ADR-0039, ADR-0013, Q-0045, openspec/changes/archive/2026-12-26-add-market-line-port]
open_questions: [Q-0046]
---

# 2026-12-26 · 56 — порт рыночных линий и исторический Parquet-адаптер

**Цель сессии:** по решению пользователя сделать только порт рыночных линий и
адаптеры: `latest` и `history`, `asOf` для архива — всегда время исполнимой
линии, без `observedAt`; без нового хранилища и live-адаптера.
**Exit:** `MarketLinePort` и `ParquetMarketLineAdapter` для
`data/archive-movement/`; тесты на реальном архиве; `REQ-FEED-008…009`;
`ADR-0041`; `Q-0045` закрыт; change `add-market-line-port` архивирован;
`mvn verify` и `openspec validate --specs --strict` зелёные; документы/сессия/
коммит.

## Решили

- **Границы среза.** Только порт и адаптер(ы): новое хранилище/БД/кэш,
  копии Parquet, live-адаптер и изменение потребителей (`CAP-STRATEGY`/
  `CAP-VALIDATE`) не входят. `ADR-0013` и Gate M1 не меняются.
- **`MarketLinePort` в `CAP-FEED`.** `latest(LineQuery)` возвращает последнюю
  линию на `asOf` (по каждому букмекеру, либо по выбранному), `history(LineHistoryQuery)`
  — тики в замкнутом `[from, to]` в хронологическом порядке. Модель
  `MarketLine`: `FixtureId`, `BookmakerId`, `LineMarket` (`X1X2`/`AH`/`OU`),
  `line` (`null` для `X1X2`, значение для `AH`/`OU`), `at`, полный набор
  `odds`; проверка исходов и коэффициентов `> 1`. `maxAge` ограничивает
  устаревание `latest`; тики позже границы и интерполяция запрещены.
- **`asOf` и время.** `asOf` для архива — время, на которое линия исполнима;
  `at` тика = `ts_utc`; отдельного `observedAt`/`availableAt` нет — архиву
  верим как источнику исполнимой линии на указанное время.
- **Исторический адаптер.** `ParquetMarketLineAdapter` читает
  `data/archive-movement/` (корень среза + `rest/`) через DuckDB JDBC:
  `odds_1x2.parquet`, `odds_ah.parquet`, `odds_ou.parquet`; `bookmaker` →
  `BookmakerId` в верхнем регистре; `suspended != 0` и невалидные/неполные
  коэффициенты пропускаются. Новых файлов данных/таблиц нет. `FixtureId.value`
  — числовой `match_id` архива (временная архивная идентичность без
  `CAP-CATALOG`; API-адаптер позже резолвит событие каталогом).
- **Зависимость.** В `pom.xml` добавлен `org.duckdb:duckdb_jdbc:2.0.1.0`
  (изолирован в Parquet-адаптере; нативный компонент). Это единственное
  изменение сборки; live-профиль по-прежнему отсутствует.
- **Процесс.** Созданы `ADR-0041` и change `add-market-line-port`
  (`REQ-FEED-008`, `REQ-FEED-009`); спека `feed` синхронизирована
  (9 требований: 7 прежних + 2 новых), change перенесён в
  `openspec/changes/archive/2026-12-26-add-market-line-port/`.
  `Q-0045` закрыт в части контракта и исторического адаптера; `Q-0046`
  остаётся deferred (права первоисточника/будущего API).

## Проверки

- `mvn -q test -Dtest="com.example.doer.feed.MarketLinePortTest,com.example.doer.feed.adapter.outbound.parquet.ParquetMarketLineAdapterTest"`
  — зелёный: инварианты модели/запросов, `latest`/`history` на срезе и
  `rest/`, `X1X2`/`AH`/`OU`, `maxAge`, фильтры, отсутствие будущих тиков.
- `mvn verify` — **352 unit + 15 IT, 0 failures/errors** (включая
  `ModularityTest`/`FeedModuleTest`; Docker Testcontainers поднят).
- `openspec validate add-market-line-port --strict` — valid до архивации;
  `openspec validate --specs --strict` — 10 passed, 0 failed; активных change
  нет.
- Сверка «документ ↔ репозиторий»: пути классов/тестов/адаптера и архива
  существуют; `data/archive-movement/` не изменялся; Gate M1,
  `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`, `ReplayRunner`
  не менялись.

## Ограничения

- DuckDB JDBC — новая runtime-зависимость (нативный компонент); в домен не
  протекает.
- `FixtureId = match_id` — временная архивная идентичность; при подключении
  `archive-movement` в `CAP-CATALOG` потребуется маппинг.
- `AH` и произвольные линии `OU` отдаются как сырые линии; правила их расчёта/
  допуска в `CAP-STRATEGY`/`CAP-VALIDATE` не добавлялись; MVP `Market` не
  расширялся.
- Live-адаптер (API) не реализован; порт готов для него, но `ADR-0013` и
  Gate M1 не обходятся.

## Отложили

- `Q-0046` (права первоисточника и будущего API), live-адаптер и маппинг
  архива в `CAP-CATALOG`, интеграция порта в `ObservationSource`/гипотезы,
  `Q-0043`, `CAP-INTAKE`, `CAP-DETECT`.

## Следующий шаг

Сессия 57: подключить `ParquetMarketLineAdapter` к потребителю
(`ObservationSource`/исследовательскому слою) на отдельных данных **до**
выбора новой гипотезы, либо закрыть `Q-0046`/live-предпосылки; без изменения
Gate M1 и без live-адаптера.

# Tasks

База путей: `src/main/kotlin/com/example/doer/`

## Словарь и порты — REQ-LEDGER-001…006, REQ-RISK-001…003, REQ-STAKING-001…002, REQ-EXEC-001…002
- [x] `shared/Model.kt`: `AccountId`; `LedgerEvent.accountId`; `EnvelopeOpened` с `accountId`;
  `VenueLedgerEvent` с `accountId`; `BundleIntent.accountId`; `OrderRequest.accountId`;
  ID-поля с суффиксом `Id` (`venueId`, `fixtureId`, `orderId`, `bundleId`)
- [x] `ledger/LedgerPort.kt`: `events(accountId)`, `bankroll(accountId)`,
  `available(accountId, venueId)`, `reserved(accountId, venueId)`,
  `exposure(accountId, fixtureId)`, `portfolio(accountId)`;
  `append(event)` принимает событие с `accountId`
- [x] `risk/RiskPort.kt`: `constitutionVersion(accountId)`; `decide(intent, available)` в разрезе
  счёта из `intent.accountId`
- [x] `staking/StakingPort.kt`: `StakingContext.accountId`; контекст только своего счёта
- [x] `exec/VenuePort.kt`: `venueId`, `fees(accountId)`, `reportedBalance(accountId)`; заявка через
  `OrderRequest.accountId`
- [x] `feed/PricePort.kt`, `feed/HistoryPort.kt`, `strategy/StrategyPort.kt`: ID-параметры
  с суффиксом `Id` (`venueId`, `fixtureId`)

## Схема БД — REQ-LEDGER-002, REQ-LEDGER-004, REQ-LEDGER-005, REQ-LEDGER-006
- [x] `db/changelog/ledger/2026-12-18-accounts.sql`: таблица `account` (uuidv7 PK, без денежных полей);
  `ledger_event.account_id NOT NULL` + FK; `ledger_envelope_anchor` — строка на счёт;
  удалить глобальный `ux_ledger_event_envelope_opened`; создать уникальный индекс
  `(account_id) WHERE event_type = 'ENVELOPE_OPENED'`; индексы с ведущим `account_id`
- [x] `db/changelog/db.changelog-master.yaml`: подключить новую миграцию
- [x] Миграция применяется на чистом Postgres (`mvn test` / Liquibase; Testcontainers
  `postgres:14.5` в `JdbcLedgerAdapterTest`)

## Тесты
- [x] `shared/AccountModelTest.kt`: `accountId` обязателен для `BundleIntent`, `OrderRequest`,
  `EnvelopeOpened`, `VenueLedgerEvent`; Id-поля имеют суффикс `Id`
- [x] `ledger/AccountsSchemaTest.kt`: глобальный индекс genesis удалён; genesis уникален
  по `account_id`; нет singleton-якоря и глобального лимита числа счетов (`ADR-0018`,
  REQ-LEDGER-006)
- [x] `ModularityTest.kt`: правила ArchUnit остаются зелёными (`@GeneratedValue` запрещён)
- [x] Проверка изоляции/уникальности genesis и порядка на уровне схемы/репозитория:
  `JdbcLedgerAdapterTest` (изоляция событий/проекций счетов, второй genesis отклоняется,
  параллельный append сериализуется на якоре счёта, разные счета не делят лок)

## Ledger-адаптер тонкого скелета (`CAP-LEDGER`, Gate 0)
- [x] `ledger/adapter/outbound/jdbc/JdbcLedgerAdapter.kt` — `LedgerPort` поверх `ledger_event`:
  append под `FOR UPDATE` якоря счёта, чтение `events(accountId)` по `commit_seq`,
  проекции свёрткой без денормализации
- [x] `ledger/adapter/outbound/jdbc/LedgerEventCodec.kt` — маппинг всех типов `LedgerEvent`
  в колонки + JSONB payload и обратно
- [x] `ledger/domain/LedgerFold.kt` — fold банкролла/резерва/available/экспозиции/портфеля
  в разрезе `accountId` (семантика свёртки тонкого скелета — `Q-0039`)
- [x] `LedgerFoldTest`, `JdbcLedgerAdapterTest`; `mvn test` зелёный, Liquibase на чистом Postgres
- [x] Семантика свёртки исполнения до Gate 1 (`Q-0039`) и сервисная транзакция
  check-and-reserve (`Q-0022`) — отдельным решением/спекой

## Закрытие
- [x] `ADR-0017` → `accepted`, заполнить «Где реализовано/обеспечено»; `ADR-0006` → `superseded-by`
- [x] `ADR-0018` → `accepted` (открытие счёта после исчерпания, произвольное число счетов;
  `Q-0032` → closed, `Q-0035`/`Q-0036` зарегистрированы)
- [x] `ADR-0019` → `accepted` (открытие счёта — отдельная роль и граница `NFR-05`/M2;
  `Q-0034` → closed; `REQ-CONTROL-003`)
- [x] `ADR-0020` → `accepted` (gate M1, `PolicyCertificate` и M4 — на счёт; `Q-0033` →
  closed; `REQ-RISK-003`, `REQ-REPORT-003`)
- [x] `ADR-0016` уточнён ссылкой на `ADR-0017` (счёт, якорь, порядок `commit_seq`)
- [x] `openspec validate add-accounts --strict` зелёный
- [x] `STATE.md`, `docs/sessions/2026-12-18-05-multi-account.md`

## Ролевая модель и барьеры открытия — REQ-CONTROL-003…006, REQ-REPORT-004 (`CAP-CONTROL`/`CAP-REPORT`, MVP-1)
- [x] `User`, `AccountMembership` (`OWNER`/`WORK`/`VIEW`), ограничение «ровно один `OWNER` на счёт»; `ACCOUNT_OPEN` — вне доменной модели (bootstrap-конфигурация)
- [x] Проверка ролей на границе `CAP-CONTROL` до выполнения операции; отказ без побочных эффектов
- [x] Холодная версионируемая конфигурация барьеров открытия (`max_openings`, `opening_window`, `min_interval`, `post_stop_delay`, `min_genesis_amount`), проверка до genesis; fail closed в live; значения — `Q-0038`
- [x] Append-only журнал открытий (`accountId`, `actorId`, `ownerId`, время, сумма genesis, снимок параметров, ссылка на исчерпанный/остановленный счёт)
- [x] Отчёт: строка открытия счёта отдельно от счётчика касаний (`REQ-REPORT-004`)
- [x] Тесты: право открытия ≠ право работы; второй `OWNER` отклоняется; отказ по барьеру не создаёт счёт/genesis/запись; незаданный параметр в live — отказ
- [x] `ADR-0022` → `accepted` (`Q-0036` → closed; `REQ-CONTROL-003` обновлён, `REQ-CONTROL-004` добавлен)
- [x] `ADR-0023` → `accepted` (`Q-0035` → closed; `Q-0038` зарегистрирован; `REQ-CONTROL-005`, `REQ-CONTROL-006`, `REQ-REPORT-004`)
- [x] `openspec validate add-accounts --strict` зелёный
- [x] `STATE.md`, `docs/sessions/2026-12-25-08-roles-and-barriers.md`

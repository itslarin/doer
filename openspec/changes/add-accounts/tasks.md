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
- [ ] Миграция применяется на чистом Postgres (`mvn test` / Liquibase)

## Тесты
- [x] `shared/AccountModelTest.kt`: `accountId` обязателен для `BundleIntent`, `OrderRequest`,
  `EnvelopeOpened`, `VenueLedgerEvent`; Id-поля имеют суффикс `Id`
- [x] `ledger/AccountsSchemaTest.kt`: глобальный индекс genesis удалён; genesis уникален
  по `account_id`; нет singleton-якоря и глобального лимита числа счетов (`ADR-0018`,
  REQ-LEDGER-006)
- [x] `ModularityTest.kt`: правила ArchUnit остаются зелёными (`@GeneratedValue` запрещён)
- [ ] Проверка изоляции/уникальности genesis и порядка на уровне схемы/репозитория — по мере
  появления ledger-адаптера в следующем срезе
- [x] `mvn test` зелёный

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

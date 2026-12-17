# Tasks

База путей: `src/main/kotlin/com/example/doer/`

## Словарь и порты — REQ-LEDGER-001…005, REQ-RISK-001…003, REQ-STAKING-001…002, REQ-EXEC-001…002
- [ ] `shared/Model.kt`: `AccountId`; `LedgerEvent.account`; `EnvelopeOpened` с `account`;
  `VenueLedgerEvent` с `account`; `BundleIntent.account`; `OrderRequest.account`
- [ ] `ledger/LedgerPort.kt`: `events(account)`, `bankroll(account)`, `available(account, venue)`,
  `reserved(account, venue)`, `exposure(account, fixture)`, `portfolio(account)`;
  `append(event)` принимает событие с `account`
- [ ] `risk/RiskPort.kt`: `constitutionVersion(account)`; `decide(intent, available)` в разрезе
  счёта из `intent.account`
- [ ] `staking/StakingPort.kt`: `StakingContext.account`; контекст только своего счёта
- [ ] `exec/VenuePort.kt`: `fees(account)`, `reportedBalance(account)`; заявка через
  `OrderRequest.account`

## Схема БД — REQ-LEDGER-002, REQ-LEDGER-004, REQ-LEDGER-005
- [ ] `db/changelog/ledger/2026-12-18-accounts.sql`: таблица `account` (uuidv7 PK, без денежных полей);
  `ledger_event.account_id NOT NULL` + FK; `ledger_envelope_anchor` — строка на счёт;
  удалить глобальный `ux_ledger_event_envelope_opened`; создать уникальный индекс
  `(account_id) WHERE event_type = 'ENVELOPE_OPENED'`; индексы с ведущим `account_id`
- [ ] `db/changelog/db.changelog-master.yaml`: подключить новую миграцию
- [ ] Миграция применяется на чистом Postgres (`mvn test` / Liquibase)

## Тесты
- [ ] `shared/AccountModelTest.kt`: `AccountId` обязателен для `BundleIntent`, `OrderRequest`,
  `EnvelopeOpened`, `VenueLedgerEvent`
- [ ] `ModularityTest.kt`: правила ArchUnit остаются зелёными (`@GeneratedValue` запрещён)
- [ ] Проверка изоляции/уникальности genesis и порядка на уровне схемы/репозитория — по мере
  появления ledger-адаптера в следующем срезе
- [ ] `mvn test` зелёный

## Закрытие
- [ ] `ADR-0017` → `accepted`, заполнить «Где реализовано/обеспечено»; `ADR-0006` → `superseded-by`
- [ ] `ADR-0016` уточнён ссылкой на `ADR-0017` (счёт, якорь, порядок `commit_seq`)
- [ ] `openspec validate add-accounts --strict` зелёный
- [ ] `STATE.md`, `docs/sessions/2026-12-18-05-multi-account.md`

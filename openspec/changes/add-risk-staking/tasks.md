# Tasks

## Документы и контракты (Gate 1)
- [x] 1.1 `ADR-0027`, `Q-0041`; дельты `risk`/`staking`/`control`, `design.md`,
  `design/risk-constitution.schema.json`, `design/staking-policy-config.schema.json`;
  `openspec validate add-risk-staking --strict` зелёный

## Канонические типы и ledger-проекции
- [x] 2.1 Перенести `PolicyTriple`/`PolicyCertificate` в `risk` (импорт из `validate`),
  добавить `RiskReject.CONSTITUTION_INCOMPLETE`, `RiskReject.ACCOUNT_STOPPED`,
  типы `CertificateAdmission` (`Admitted`/`CertificateMissing`/`CertificateStale`),
  `POLICY_NOT_CONFIGURED`, `MIXED_CONFIG_CHANGE`, `CONTROL_DELAY_NOT_CONFIGURED`
- [x] 2.2 `ledger`: `OpenOrder`, `LedgerTransaction.openOrders()`, `LedgerState.openOrders()`
  (orderId, venueId, remainingReserved, matched) в `LedgerFold`; тесты `LedgerFoldTest`

## CAP-RISK: конституция и гейт
- [x] 3.1 `RiskConstitution` (Kotlin + JSON-кодек по `risk-constitution.schema.json`),
  `RiskConstitutionStore` (JDBC + in-memory), миграция `risk_constitution` (append-only,
  уникальная версия на счёт); тесты валидации/контракта
- [x] 3.2 `AccountRiskGate : RiskPort.decide(intent, RiskContext)` — все лимиты и коды,
  `CONSTITUTION_INCOMPLETE` без конституции, `Exposure.gross`, отказ без событий;
  юнит-тесты по каждому коду и изоляции счетов
- [ ] 3.3 `RiskContext` в `OrderReservationService` (из `LedgerTransaction` под локом
  якоря: `available`, `portfolio`, `exposure`, `openOrders`), проверка статуса счёта
  (`ACCOUNT_STOPPED`); перевод `ReplayRunner`, `SizingStress`, `RunValidation` и тестов
  на новый контракт; integration-тест check-and-reserve на Postgres

## CAP-STAKING: per-account политика
- [x] 4.1 `AccountStakingPolicyConfig` (Kotlin + JSON-кодек + JSON Schema), хранилище
  append-only `staking_policy_config`, `StakingPolicyRegistry`/`StakingPolicyFactory`;
  миграция; `FlatStakingPolicy` с обязательным `fractionOfAvailable` (без дефолта);
  тесты параметров/версий
- [x] 4.2 Разрешение политики по `accountId` в `ReplayRunner`/`RunValidation`/`SizingStress`;
  отсутствие политики — `POLICY_NOT_CONFIGURED` (ставка не предлагается); тесты

## CAP-CONTROL: версии, стоп/старт, сертификат
- [x] 5.1 `AccountConfigStore` + миграция `control/2026-12-26-config-stop.sql`
  (`account_config_version`: append-only по `(account_id, kind, version)`, `effective_at`,
  `cancelled_at`, JSON-контент); `ConfigKind` (`STRATEGY`, `STAKING_POLICY`,
  `RISK_CONSTITUTION`, `DETECTOR`); активная версия на `at`
- [x] 5.2 Холодная операция `configureAccount`: классификация ужесточение/ослабление
  (`RISK_CONSTITUTION` — по полям; иные виды — отложенно), `MIXED_CONFIG_CHANGE`,
  `control_change_delay` из cold-конфигурации (`CONTROL_DELAY_NOT_CONFIGURED` без
  значения), отмена ожидающих ослаблений ужесточением; тесты
- [ ] 5.3 `AccountStatus` (`ACTIVE`/`STOPPED`) и `statusAt(accountId, at)`;
  `ControlService.stopAccount` в `inAccountTransaction` (статус + `OrderCancelled` для
  `OpenOrder` + `account_stop`), `VenuePort.cancel` после коммита; `startAccount` с
  задержкой и ожидающим стартом; изоляция других счетов; тесты unit + IT Postgres
- [ ] 5.4 `CertificateAdmission` и текущая тройка `(policyVersion, constitutionVersion,
  bankroll)` из активных версий/ledger; paper не требует допуск, но stale/чужой
  отклоняется; тесты смены версии/банкролла; `PolicyCertificate` не переносится между счетами

## Проверки и закрытие
- [ ] 6.1 `mvn verify` зелёный (unit + Testcontainers IT), `openspec validate
  add-risk-staking --strict` и `--specs --strict` зелёные
- [ ] 6.2 Синхронизировать спеки (`risk`/`staking`/`control`), обновить глоссарий/
  домен/`04-capability-map`/`STATE.md`, архивировать change, сессия, коммит

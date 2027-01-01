---
id: SESSION-2026-12-25-24
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-risk-staking, ADR-0027, REQ-RISK-001..003, REQ-STAKING-001..002, REQ-CONTROL-001..002]
---

# 2026-12-25 · 24 — `add-risk-staking`: контракты риска и проекции ордеров

**Цель сессии:** реализация `add-risk-staking` — канонические типы сертификата и
ledger-проекции (`OpenOrder`/`openOrders`), затем `RiskConstitution` + `RiskContext`/
`AccountRiskGate` (задачи 2.1–3.2).
**Exit:** задачи 2.1–3.2 отмечены, `mvn verify` зелёный, `STATE.md`/сессия/коммит
обновлены.

## Решили

- **Канонические типы (`risk`) — задача 2.1.** `PolicyTriple`, `PolicyCertificate`,
  `Stratum` и `CertificateAdmission` (`Admitted`/`CertificateMissing`/
  `CertificateStale`) перенесены из `validate.domain` в `risk/PolicyContract.kt`;
  `validate` импортирует их (цикла модулей нет, `ModularityTest` зелёный). В
  `RiskReject` добавлены `CONSTITUTION_INCOMPLETE`, `ACCOUNT_STOPPED`; в `ControlReject`
  — `MIXED_CONFIG_CHANGE`, `CONTROL_DELAY_NOT_CONFIGURED`; добавлен `StakingReject.
  POLICY_NOT_CONFIGURED`.
- **Ledger-проекция ордеров — задача 2.2.** `OpenOrder(orderId, venueId,
  remainingReserved, matched)` в `ledger/LedgerPort.kt`; `LedgerTransaction.openOrders()`
  и `LedgerState.openOrders()` (через `LedgerFold`, детерминированный порядок по
  `orderId`): незавершённые ордера с остатком резерва или размещённые; снимаются
  `OrderFilled` (терминальный), `OrderCancelled`/`OrderExpired`, `PositionSettled`/
  `PositionVoided`. Тест в `LedgerFoldTest` (unmatched, частично исполненный, filled,
  cancelled, settled); `JdbcLedgerAdapter` и `InMemoryLedgerPort` реализуют метод.
- **`RiskConstitution` и хранилище — задача 3.1.** `risk/RiskModels.kt`:
  `RiskConstitution` с обязательной валидацией полей (`(0,1]` для доли ставки, `[0,1]`
  для экспозиции/просадки, `≥1` для числа ордеров, непустые площадки/рынки) и
  `RiskContext(accountId, available, portfolio, exposureByFixture, openOrders)`;
  `risk/RiskConstitutionStore.kt` (append-only: `append`, `activeAt(accountId, at)`,
  `history`); JSON-кодек `risk/adapter/outbound/json/RiskConstitutionJson.kt` по
  `design/risk-constitution.schema.json` (snake_case, decimal-строки, строгий набор
  полей, дубликаты/лишние поля/неверные типы отклоняются); JDBC-адаптер
  `JdbcRiskConstitutionStore`; миграция
  `src/main/resources/db/changelog/risk/2026-12-26-risk-constitution.sql`
  (`risk_constitution`: append-only, уникальность `(account_id, version)`,
  `effective_at`, `payload JSONB`), подключена в `db.changelog-master.yaml`.
  In-memory хранилище для unit-тестов и `RiskConstitutionStoreIT` на Postgres
  (уникальность версии, `activeAt` по `effective_at`, изоляция счетов).
- **`AccountRiskGate` — задача 3.2.** `RiskPort.decide(intent, RiskContext)`;
  `AccountRiskGate : RiskPort` резолвит активную конституцию счёта на `clock.now()`
  и проверяет: конституция (`CONSTITUTION_INCOMPLETE`) → положительность ставки
  (`STAKE_CAP`), `minOdds > 1.0` (`MIN_ODDS_UNMET`) → `allowedVenues`/`allowedMarkets`
  (`VENUE_NOT_ALLOWED`/`MARKET_NOT_ALLOWED`) → `openOrders >= maxConcurrentOrders`
  (`CONCURRENT_ORDERS`) → `drawdown >= maxDrawdownFraction` (`DRAWDOWN_CAP`) →
  достаточность `available` (`INSUFFICIENT_AVAILABLE`) → потолок ставки от Available
  (`STAKE_CAP`) → `Exposure.gross + ставка по событию <= bankroll *
  maxEventExposureFraction` (`EVENT_EXPOSURE`; `net = gross` до `Q-0015`). Отказ не
  пишет событий; конституции счетов изолированы. Юнит-тесты
  `AccountRiskGateTest` (8) и `RiskConstitutionContractTest` (4: валидация, JSON
  round-trip/отказы, `CertificateAdmission`).
- **Попутно для совместимости (часть задачи 3.3).** `RiskContext` собирается в
  `OrderReservationService` из `LedgerTransaction` под локом якоря; `MinimalRiskGate`
  (заглушка) переведён на новый контракт; `SizingStress` строит `RiskContext` на
  симуляции; `ReplayRunner`/`RunValidation` и их тесты работают через обновлённый
  порт. Проверка статуса счёта `ACCOUNT_STOPPED` в `OrderReservationService` остаётся
  в задаче 5.3 (статуса счёта ещё нет).
- **Контракты/документы.** `design.md` — уточнён порядок проверок гейта (достаточность
  Available до потолка ставки до экспозиции события), добавлен перенос `Stratum` в
  `risk`; `ADR-0027` — раздел «Где реализовано/обеспечено» дополнен частичной
  реализацией сессии 24.

## Отложили

- Задачи 3.3 (полностью: `ACCOUNT_STOPPED`), 4.1–4.2 (`CAP-STAKING` per-account
  политика/резолвер), 5.1–5.4 (версии конфигурации, задержка, стоп/старт, активный
  сертификат), 6.1–6.2 (синхронизация/архивация) — следующие сессии.
- `MinimalRiskGate`/`FlatStakingPolicy` пока остаются в коде (перевод вызовов на
  per-account политику — задача 4.2; `MinimalRiskGate` удаляется при закрытии среза).
- Числовые значения `Q-0014`/`Q-0041` — параметры; fail closed без значения.

## Следующий шаг

Сессия 25: `add-risk-staking` задачи 4.1–4.2 (per-account `StakingPolicy`:
контракт/кодек/хранилище/резолвер, `FlatStakingPolicy` с явным параметром, перевод
вызовов) и 5.1–5.2 (append-only версии конфигурации счёта, классификация и задержка);
`mvn verify` зелёный.

## Проверки

`mvn clean test` — 162 unit-теста, 0 failures/errors; `mvn verify` — 162 unit + 10 IT
(`ControlServiceIT` 5, `OrderReservationServiceIT` 2, `ReplaySmokeIT` 1,
`RiskConstitutionStoreIT` 2), 0 failures/errors, BUILD SUCCESS.
`openspec validate add-risk-staking --strict` — valid; `openspec validate --specs
--strict` — 8 passed, 0 failed. Ветка `main`.

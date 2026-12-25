---
id: SESSION-2026-12-25-25
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-risk-staking, ADR-0027, REQ-STAKING-001..002, REQ-CONTROL-001..002, Q-0041]
---

# 2026-12-25 · 25 — `add-risk-staking`: per-account StakingPolicy и версии конфигурации

**Цель сессии:** `add-risk-staking` задачи 4.1–4.2 (per-account `StakingPolicy`:
контракт/кодек/хранилище/резолвер, `FlatStakingPolicy` с явным параметром, перевод
вызовов) и 5.1–5.2 (append-only версии конфигурации счёта, классификация и задержка).
**Exit:** задачи 4.1–4.2 и 5.1–5.2 отмечены, `mvn verify` зелёный, `STATE.md`/сессия/
коммит обновлены.

## Решили

- **`StakingPolicy` per-account — задача 4.1.** `staking/StakingModels.kt`:
  `AccountStakingPolicyConfig(accountId, descriptor(name, version), params)`;
  для `flat-fraction` обязателен ровно `fraction_of_available` ∈ (0,1], значения —
  decimal-строки; `StakingPolicyBinding`, `StakingPolicyResolution`
  (`Configured`/`NotConfigured` с `POLICY_NOT_CONFIGURED`), порты
  `StakingPolicyRegistry`/`StakingPolicyFactory`, `DefaultStakingPolicyFactory`,
  `StoreBackedStakingPolicyRegistry` (активная версия на `clock.now()`).
  `StakingPolicyConfigJson` (строгий snake_case-кодек по
  `design/staking-policy-config.schema.json`), `StakingPolicyConfigStore`
  (`append`/`activeAt`/`history`), `JdbcStakingPolicyConfigStore`, миграция
  `src/main/resources/db/changelog/staking/2026-12-26-staking-policy.sql`
  (`staking_policy_config`: append-only, уникальность `(account_id, name, version)`,
  `effective_at`, `payload JSONB`), подключена в `db.changelog-master.yaml`.
  `FlatStakingPolicy` без значения по умолчанию: обязательный `fractionOfAvailable`
  + версия дескриптора; `v0`-дефолт удалён. Тесты: `StakingPolicyConfigTest` (3),
  `StakingPolicyRegistryTest` (3), `StakingPolicyConfigStoreIT` (2 на Postgres).
- **Разрешение политики по счёту — задача 4.2.** `ReplayRunner`, `RunValidation` и
  `SizingStress` получают `StakingPolicyRegistry` и разрешают политику по `accountId`;
  отсутствие политики — `NotConfigured`/`POLICY_NOT_CONFIGURED`: ставка не
  предлагается (replay — 0 ставок и никаких побочных событий; sizing — пустые
  метрики), тихих дефолтов нет. Тесты и вызовы переведены на реестр; добавлен тест
  replay без активной политики.
- **Версии конфигурации счёта — задача 5.1.** `control/AccountConfigModels.kt`:
  `ConfigKind` (`STRATEGY`, `STAKING_POLICY`, `RISK_CONSTITUTION`, `DETECTOR`),
  `AccountConfigVersion` (append-only, `createdAt`, `effectiveAt`, `cancelledAt`),
  `AccountConfigStore` (`append`, `activeAt(accountId, kind, at)`, `history`,
  `pending`, `cancelPending`); `JdbcAccountConfigStore`; миграция
  `src/main/resources/db/changelog/control/2026-12-26-config-stop.sql`
  (`account_config_version`: уникальность `(account_id, kind, version)`, `JSONB
  payload`, `cancelled_at`, индексы активных/ожидающих), подключена в
  changelog-master; `InMemoryAccountConfigStore` для unit-тестов и
  `AccountConfigStoreIT` на Postgres (активность по `effective_at`, отмена
  ожидающего, уникальность).
- **Холодная операция `configureAccount` и асимметрия — задача 5.2.**
  `ControlService.configureAccount(actorId, accountId, kind, version, payload)`:
  проверка роли `CONFIGURE` (`OWNER`/`WORK`) до записи; `RISK_CONSTITUTION`
  декодируется `RiskConstitutionJson` (счёт/версия обязаны совпадать) и
  классифицируется `ConfigChangeClassifier`: чистое ужесточение — мгновенно и
  отменяет все ожидающие ослабления счёта (`cancelPending`), чистое ослабление —
  отложено (`effectiveAt = now + control_change_delay`), смешанное/несравнимое —
  `MIXED_CONFIG_CHANGE`; первая конституция — ужесточение (мгновенно). Изменения
  `STRATEGY`/`STAKING_POLICY`/`DETECTOR` всегда отложены. `control_change_delay` —
  параметр `ControlProperties.controlChangeDelaySeconds` (Q-0041); без значения
  отложенная операция отклоняется `CONTROL_DELAY_NOT_CONFIGURED` (fail closed,
  значение по умолчанию не подставляется). Тесты: `ControlConfigServiceTest` (7).
- **Документы/контракты.** JSON-кодеки `RiskConstitutionJson` и
  `StakingPolicyConfigJson` перенесены в корень модулей `risk`/`staking` (публичные
  контракты); `ADR-0027` дополнен частичной реализацией; `design.md` — путь
  `RiskConstitutionJson`; `tasks.md` — отмечены 4.1–4.2, 5.1–5.2.

## Отложили

- Синхронизация общего журнала `account_config_version` с типовыми read-моделями
  `risk_constitution`/`staking_policy_config` и подключение активных версий к гейту/
  реестру из `configureAccount` — при задачах 5.3–5.4/6 (сейчас `configureAccount`
  пишет версии в `account_config_version`, а `AccountRiskGate`/реестр читают свои
  типовые хранилища, заполняемые своими store).
- Задача 3.3 (проверка `ACCOUNT_STOPPED` в `OrderReservationService`), 5.3 (статус
  счёта, стоп/старт), 5.4 (`CertificateAdmission` в потоке), 6.1–6.2
  (синхронизация/архивация) — следующая сессия 26.
- `MinimalRiskGate` пока остаётся для тестов/валидации; удаление — при закрытии среза.
- `Q-0014`/`Q-0041` остаются deferred-параметрами; fail closed без значения.

## Следующий шаг

Сессия 26: `add-risk-staking` задачи 5.3–5.4 и 3.3 — `AccountStatus`
(`ACTIVE`/`STOPPED`, `account_status`/`account_stop`), стоп в транзакции под локом
якоря (`OrderCancelled` по `OpenOrder` + `account_stop`, `VenuePort.cancel` после
коммита), старт с задержкой, отклонение резервирования `ACCOUNT_STOPPED`,
`CertificateAdmission` (активная тройка из конфигурации/ledger); синхронизация
типовых хранилищ с `configureAccount`; `mvn verify` зелёный.

## Проверки

`mvn verify` — 176 unit-тестов + 13 IT (`AccountConfigStoreIT` 1,
`ControlServiceIT` 5, `OrderReservationServiceIT` 2, `ReplaySmokeIT` 1,
`RiskConstitutionStoreIT` 2, `StakingPolicyConfigStoreIT` 2), 0 failures/errors,
BUILD SUCCESS. `openspec validate add-risk-staking --strict` — valid;
`openspec validate --specs --strict` — 8 passed, 0 failed. Ветка `main`.

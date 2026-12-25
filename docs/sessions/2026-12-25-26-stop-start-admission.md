---
id: SESSION-2026-12-25-26
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-risk-staking, ADR-0027, ADR-0004, REQ-CONTROL-001..002, REQ-RISK-003, REQ-STAKING-001..002]
---

# 2026-12-25 · 26 — `add-risk-staking`: стоп/старт счёта, `ACCOUNT_STOPPED` и активный сертификат

**Цель сессии:** `add-risk-staking` задачи 5.3–5.4 и 3.3 — статус счёта
(`ACTIVE`/`STOPPED`), стоп/старт с задержкой, отмена незавершённых ордеров и
освобождение резерва, `ACCOUNT_STOPPED` в резервировании, активная проверка
`CertificateAdmission`; синхронизация типовых хранилищ с `configureAccount`.
**Exit:** задачи 3.3, 5.3–5.4 (и 6.1) отмечены, `mvn verify` зелёный, `STATE.md`/
сессия/коммит обновлены.

## Решили

- **Статус счёта и контракт для exec.** `shared/AccountStatus.kt`:
  `AccountStatus` (`ACTIVE`/`STOPPED`), `AccountStatusReader.statusAt(accountId, at)`,
  `AlwaysActiveAccountStatus` (заглушка для replay без стопа). `ControlStore` расширен
  `statusAt`/`statusRecord`/`saveStatus`; `AccountStatusRecord(accountId, status,
  changedAt, reason, pendingStartAt)` в `control`. Миграция
  `control/2026-12-26-config-stop.sql` дополнена `account_status` (PK account_id,
  CHECK статуса/причины/ожидающего старта; отсутствие строки = `ACTIVE`) и сменой PK
  `account_stop` на `(account_id, stopped_at)` для повторного стопа после старта.
  `JdbcControlStore`/`InMemoryControlStore` реализуют статус (ожидающий старт:
  `pending_start_at <= at` → `ACTIVE`; времена до `changedAt` → `ACTIVE`).
- **Стоп/старт — задача 5.3.** `ControlService.stopAccount(actorId, accountId, reason)`:
  роль `STOP_START` (`OWNER`/`WORK`) до записи; в `LedgerPort.inAccountTransaction`
  под локом якоря: `OrderCancelled` по каждому `OpenOrder` (fold освобождает остаток
  резерва; matched-позиции остаются), запись `account_stop`, отмена всех ожидающих
  версий конфигурации (`configStore` + типовые хранилища), `AccountStatusRecord`
  `STOPPED` (мгновенно). Внешний `VenuePort.cancel` — после коммита (только для
  отменённых ордеров своей площадки; отказ не откатывает ledger). `startAccount`:
  холодная операция `STOP_START`, требует остановленного счёта и
  `control_change_delay` (иначе `CONTROL_DELAY_NOT_CONFIGURED`), ставит
  `pendingStartAt = now + delay`; до срока статус `STOPPED`, после — `ACTIVE`.
  Стоп отменяет ожидающий старт мгновенно. Другие счета не затрагиваются.
- **Проверка `ACCOUNT_STOPPED` — задача 3.3.** `OrderReservationService` принимает
  `AccountStatusReader` (по умолчанию `AlwaysActiveAccountStatus`) и под локом якоря
  до `RiskPort.decide` отклоняет резервирование остановленного счёта кодом
  `ACCOUNT_STOPPED` без событий; `ReplayRunner` пробрасывает reader в сервис
  (параметр по умолчанию — `AlwaysActiveAccountStatus`). Тесты
  `OrderReservationServiceTest` (остановленный счёт) и `ControlStopStartTest` (5:
  стоп с отменой unmatched и сохранением matched, резервирование отклоняется,
  старт с задержкой, стоп отменяет ожидающий старт, старт без задержки fail closed,
  отказ по роли).
- **Активная проверка сертификата — задача 5.4.** `risk/AccountAdmissionService`:
  `currentTriple(accountId)` = активные версии политики (`StakingPolicyConfigStore`) и
  конституции (`RiskConstitutionStore`) на `clock.now()` + `ledger.bankroll(accountId)`;
  `check(accountId, certificate)` через `CertificateAdmission` (`Admitted`/
  `CertificateMissing`/`CertificateStale`), нет конфигурации → `Missing`/`Stale`.
  Paper не требует допуск (`ADR-0007`), но чужой/устаревший сертификат не даёт
  `Admitted`; смена конституции/политики или банкролла — `Stale`. Тесты
  `AccountAdmissionServiceTest` (5).
- **Синхронизация `configureAccount` с типовыми хранилищами.** `ControlService`
  дополнительно принимает `RiskConstitutionStore`, `StakingPolicyConfigStore`, опционально
  `VenuePort`; `configureAccount` валидирует payload политики
  (`StakingPolicyConfigJson`, счёт/версия совпадают), пишет версию в общий
  `account_config_version` и в типовое хранилище; ужесточение/стоп отменяют
  ожидающие версии во всех хранилищах (`cancelPending` добавлен в типовые store,
  `cancelled_at` в миграциях `risk`/`staking`). `ControlConfiguration` передаёт оба
  bean-хранилища. Тесты: `ControlConfigServiceTest` (+ синхронизация/отмена),
  `ControlServiceIT` (+ стоп/старт на Postgres c `ACCOUNT_STOPPED`).
- **Проверки.** `mvn verify` — 188 unit + 14 IT (`AccountConfigStoreIT` 1,
  `ControlServiceIT` 6, `OrderReservationServiceIT` 2, `ReplaySmokeIT` 1,
  `RiskConstitutionStoreIT` 2, `StakingPolicyConfigStoreIT` 2), 0 failures/errors.
  `openspec validate add-risk-staking --strict` — valid; `--specs --strict` —
  8 passed, 0 failed. `tasks.md` — 13/14 (отмечены 3.3, 5.3, 5.4, 6.1).

## Отложили

- Задача 6.2 — синхронизация основных спек `risk`/`staking`/`control` с дельтой
  (сейчас активны только дельты change), обновление глоссария/домена/
  `04-capability-map`, архивация `add-risk-staking`, финальная сессия — следующая
  сессия 27.
- `MinimalRiskGate` остаётся тестовой заглушкой скелета; удаление/перевод
  production-путей на `AccountRiskGate` — при закрытии среза/следующем срезе.
- `Q-0014`/`Q-0041` — deferred-параметры (fail closed без значения); Gate M1/live
  без изменений (`Q-0024`, числа `05-nfr.md`).

## Следующий шаг

Сессия 27: закрыть `add-risk-staking` — синхронизировать дельты `risk`/`staking`/
`control` в основные спеки (с сохранением всех сценариев), обновить документы
(`02-glossary`, `03-domain-model`, `04-capability-map`, `STATE.md`), архивировать
change, `openspec validate --specs --strict` и `mvn verify` зелёные, сессия/коммит.

## Проверки

См. выше; код и миграции проверены на чистом Postgres (Testcontainers), границы
модулей (`ModularityTest`) зелёные. Ветка `main`.

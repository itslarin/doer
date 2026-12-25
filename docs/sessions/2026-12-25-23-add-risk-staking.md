---
id: SESSION-2026-12-25-23
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-risk-staking, ADR-0027, REQ-RISK-001..003, REQ-STAKING-001..002, REQ-CONTROL-001..002, Q-0014, Q-0041]
---

# 2026-12-25 · 23 — спецификация `add-risk-staking` и Gate 1 среза

**Цель сессии:** change `add-risk-staking` — ADR/дельты спек и машиночитаемые
контракты среза `CAP-RISK`/`CAP-STAKING` + `CAP-CONTROL`, довести
`openspec validate --strict` до зелёного.
**Exit:** change с proposal, delta-спеками `risk`/`staking`/`control`, design,
контрактами и tasks; Gate 1 среза пройден; `openspec validate --strict` зелёный;
`STATE.md`/сессия/коммит обновлены.

## Решили

- **`ADR-0027` — контракты среза.** Зафиксированы:
  - `PolicyTriple`/`PolicyCertificate` переносятся в `risk` (канонические типы,
    `validate` импортирует их); `CertificateAdmission` → `Admitted` /
    `CERTIFICATE_MISSING` / `CERTIFICATE_STALE`; в paper допуск не требуется
    (`ADR-0007`), но невалидный сертификат не принимается; смена версии/банкролла
    аннулирует.
  - `RiskConstitution` — контракт `design/risk-constitution.schema.json`: все поля
    обязательны (`max_stake_fraction_of_available`, `max_event_exposure_fraction`,
    `max_drawdown_fraction`, `max_concurrent_orders`, `allowed_venues`,
    `allowed_markets`), значения — параметры `Q-0014`, без констант/дефолтов;
    отсутствие валидной конституции → `CONSTITUTION_INCOMPLETE`.
  - `RiskPort.decide(intent, RiskContext)`: `RiskContext` из проекций своего счёта под
    локом якоря (`available`, `portfolio`, `exposureByFixture`, `openOrders`);
    `Exposure.net = gross` до `Q-0015`; `LedgerTransaction.openOrders(): List<OpenOrder>`
    (проекция для лимита ордеров и стопа).
  - `StakingPolicy` — per-account дескриптор + явные параметры
    (`design/staking-policy-config.schema.json`); `StakingPolicyRegistry`;
    `FlatStakingPolicy` без дефолтного `0.015`; нет политики →
    `POLICY_NOT_CONFIGURED`.
  - Версии конфигурации счёта: append-only по `(accountId, kind)` (`STRATEGY`,
    `STAKING_POLICY`, `RISK_CONSTITUTION`, `DETECTOR`), активная на `at` — последняя
    не отменённая с `effective_at ≤ at`; ужесточение мгновенно, ослабление с
    `control_change_delay`; смешанное изменение конституции → `MIXED_CONFIG_CHANGE`;
    изменения стратегии/политики/детектора всегда отложены; отмена ожидающего
    ослабления ужесточением/стопом мгновенна.
  - Стоп/старт: `AccountStatus = ACTIVE|STOPPED`; стоп под локом якоря ставит
    `STOPPED`, пишет `OrderCancelled` по `OpenOrder` (fold освобождает резерв),
    matched-позиции доживают до расчёта, `VenuePort.cancel` после коммита;
    резервирование отклоняется `ACCOUNT_STOPPED`; старт — холодная операция с
    задержкой; другие счета не затрагиваются.
  - Новый `Q-0041` (deferred): числовая длительность `control_change_delay`; параметр
    cold-конфигурации, без значения отложенные ослабление/старт отклоняются
    (fail closed), значения по умолчанию нет.
- **Change `add-risk-staking` создан.** `proposal.md`; дельты
  `specs/risk/spec.md` (`REQ-RISK-001…003`), `specs/staking/spec.md`
  (`REQ-STAKING-001…002`), `specs/control/spec.md` (`REQ-CONTROL-001…002`);
  `design.md`; машиночитаемые контракты
  `design/risk-constitution.schema.json`, `design/staking-policy-config.schema.json`
  (оба разобраны как JSON, `ConvertFrom-Json`); `tasks.md` — 14 задач (1/14
  выполнена — документы/контракты; код не менялся).
- **Gate 1 среза пройден:** спеки `L3-implementable`, блокирующих `Q` нет
  (`Q-0014`/`Q-0041` — deferred-параметры, `Q-0015` — `net = gross`, `Q-0011` —
  граница cold-операции, `Q-0020`/`Q-0021` вне среза), у каждого требования сценарий
  и источник, контракты машиночитаемы, `openspec validate add-risk-staking --strict`
  зелёный.
- **Документы.** `docs/questions.md` — добавлен `Q-0041` (deferred), источники;
  `docs/05-nfr.md` — строка `control_change_delay` в «Числа, которых здесь
  сознательно нет» (`Q-0041`), open_questions; `docs/STATE.md` — фаза, таблица
  зрелости (change active), решение `ADR-0027`, Gate 1 среза пройден + exit criteria
  реализации, открытые/ deferred вопросы, следующая сессия 24.

## Отложили

- Реализацию `add-risk-staking` (задачи 2.1–6.2) — следующие сессии; код, миграции и
  тесты не менялись.
- Числовые значения `Q-0014` (пороги конституции) и `Q-0041` (задержка) — параметры,
  не блокируют Gate 1; live без значений fail-closed.
- `Q-0015` (корреляция; `net = gross`), `Q-0011` (детектор холодного состояния),
  `Q-0020`/`Q-0021` — вне среза.
- Gate M1/live — без изменений: `Q-0024` (haircut) и числа `05-nfr.md`; live
  адаптеров нет (`ADR-0013`).

## Следующий шаг

Сессия 24: реализация `add-risk-staking` по `tasks.md` — канонические типы
`PolicyTriple`/`PolicyCertificate` в `risk`, `OpenOrder`/`openOrders` в
`LedgerTransaction`/`LedgerFold` (задачи 2.1–2.2), затем `RiskConstitution` +
`RiskContext`/`AccountRiskGate` (задачи 3.1–3.2); `mvn verify` зелёный.

## Проверки

`openspec validate add-risk-staking --strict` — `Change 'add-risk-staking' is valid`;
`openspec validate --specs --strict` — 8 passed, 0 failed (основные спеки ещё не
синхронизированы с дельтой — это задача 6.2); `design/*.schema.json` —
`ConvertFrom-Json` OK. Код не менялся, `mvn verify` не перезапускался. Ветка `main`.

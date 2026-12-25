---
id: SESSION-2026-12-25-27
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-risk-staking, ADR-0027, REQ-RISK-001..003, REQ-STAKING-001..002, REQ-CONTROL-001..002, REQ-REPORT-001..003, Q-0041]
---

# 2026-12-25 · 27 — архивация `add-risk-staking` и синхронизация спек

**Цель сессии:** закрыть `add-risk-staking` (задача 6.2) — синхронизировать дельты
`risk`/`staking`/`control` в основные спеки без потери сценариев, обновить
`02-glossary`, `03-domain-model`, `04-capability-map`, `STATE.md`, архивировать
change, `openspec validate --specs --strict` и `mvn verify` зелёные.
**Exit:** change в `openspec/changes/archive/2026-12-25-add-risk-staking/`, основные
спеки синхронизированы и валидны, `STATE.md`/сессия/коммит обновлены.

## Решили

- **Синхронизация основных спек.** `openspec/specs/risk/spec.md` — все 3 требования
  (`REQ-RISK-001…003`) заменены дельтой: контракт `RiskConstitution`, `RiskContext`,
  активный `CertificateAdmission`; `openspec/specs/staking/spec.md` — `REQ-STAKING-001…002`
  (per-account политика, `POLICY_NOT_CONFIGURED`, без дефолта); `openspec/specs/control/spec.md`
  — `REQ-CONTROL-001…002` заменены (append-only версии конфигурации, асимметрия,
  стоп/старт, `ACCOUNT_STOPPED`, `MIXED_CONFIG_CHANGE`, `CONTROL_DELAY_NOT_CONFIGURED`),
  требования 003–006 сохранены. Все сценарии дельты сохранены; длины описаний
  уложены в лимит `--strict` (`--specs --strict` — 8 passed, 0 failed).
- **Архивация change.** `openspec/changes/add-risk-staking/` (14/14 задач, delta,
  design + `risk-constitution.schema.json` + `staking-policy-config.schema.json`,
  tasks) перенесён в `openspec/changes/archive/2026-12-25-add-risk-staking/`;
  `openspec list` — активных change нет.
- **Документы.** `02-glossary.md`: обновлены `StakingPolicy`, `RiskConstitution`,
  `PolicyCertificate`, добавлен `AccountStatus`; `03-domain-model.md`: конфигурация
  (append-only версии, `effective_at`/`cancelled_at`, асимметрия), абзац о risk-гейте/
  сайзинге/сертификате/стопе; `04-capability-map.md`: срез тонкого исполнителя
  (per-account политика/конституция, стоп/старт), граница `Q-0041`; `ADR-0027`:
  пути change переведены на архив, статус — реализовано; `STATE.md`: фаза, таблица
  зрелости (`risk`/`staking`/`control` — `L3-implementable`, `report` — `L2`),
  решение `ADR-0027` (реализовано), Gate 1 среза (пройден и архивирован), «Закрыто
  `add-risk-staking`», следующие кандидаты (`CAP-REPORT` предпочтительно;
  `CAP-INTAKE`/`CAP-CATALOG` блокируются `Q-0007`/`Q-0019`/`Q-0004`; `CAP-EXEC` live
  недоступен).
- **Итог среза:** `CAP-RISK`/`CAP-STAKING` + `CAP-CONTROL` (001–002) реализованы и
  архивированы; 14/14 задач; `mvn verify` — 188 unit + 14 IT, 0 failures/errors;
  `openspec validate --specs --strict` — 8 passed, 0 failed.

## Отложили

- Выбор и фиксация следующего среза — сессия 28 (`CAP-REPORT` — предпочтительный
  кандидат: `REQ-REPORT-001…003` про метрики/track record/M4 сейчас `L2`, `REQ-REPORT-004`
  уже реализован).
- `Q-0014` (лимиты конституции) и `Q-0041` (`control_change_delay`) — deferred-параметры,
  fail closed без значения; Gate M1 / live — `Q-0024` (haircut) и числа `05-nfr.md`.
- `MinimalRiskGate` остаётся тестовой заглушкой; production-путь использует
  `AccountRiskGate`; удаление заглушки — при следующем срезе/закрытии.

## Следующий шаг

Сессия 28: выбрать и зафиксировать следующий срез (кандидат `CAP-REPORT`) с Gate 1 и
exit criteria; при выборе `CAP-REPORT` — проверить/оформить `REQ-REPORT-001…003`
(`L3-implementable`: метрики счёта, track record Source/Strategy, цель M4 на счёт) и
change `add-report`/`complete-report`.

## Проверки

`openspec validate --specs --strict` — 8 passed, 0 failed; `openspec list` — активных
change нет; `mvn verify` — 188 unit + 14 IT, 0 failures/errors (повторно не менялся
код с сессии 26). Ветка `main`.

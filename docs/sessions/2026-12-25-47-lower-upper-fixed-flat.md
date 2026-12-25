---
id: SESSION-2026-12-25-47
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADR-0037, ADR-0036, ADR-0035, ADR-0027, REQ-STAKING-001, REQ-STAKING-002, REQ-STAKING-003, REQ-STAKING-004, sessions/2026-12-25-45-fixed-flat-staking, sessions/2026-12-25-46-fixed-flat-1pct-run]
---

# 2026-12-25 · 47 — LowerFixedFlatStakingPolicy и UpperFixedFlatStakingPolicy

**Цель сессии:** добавить две гибридные политики между долей текущего
`available` и долей первоначального размера счёта: lower (при падении банка
ставка пропорциональна, при росте — фиксирована от старта) и upper (обратная).
**Exit:** обе политики, контракт и фабрика; CLI выбирает по имени; тесты/
ADR-0037/`REQ-STAKING-004`/STATE/сессия/коммит обновлены; `mvn verify` и
`openspec validate --specs --strict` зелёные.

## Решили

- **`LowerFixedFlatStakingPolicy`** (`staking/LowerFixedFlatStakingPolicy.kt`):
  дескриптор `lower-fixed-flat-fraction`, параметр `fraction_of_available`
  ∈ (0,1], версия из конфигурации. База — `min(available, initialBankroll)`;
  `stake = floor_2(fraction × min(...))`; при `available ≤ 0` — `Money.ZERO`.
  Рост банка выше стартового → константа от старта; падение ниже → доля
  текущего банка.
- **`UpperFixedFlatStakingPolicy`** (`staking/UpperFixedFlatStakingPolicy.kt`):
  дескриптор `upper-fixed-flat-fraction`, тот же параметр/версия. База —
  `max(available, initialBankroll)`; `stake = floor_2(fraction × max(...))`.
  Рост банка → доля текущего банка; падение ниже стартового → константа от
  старта; при недостатке `available` ставку отклоняет risk-гейт.
- **Контракт/фабрика.** `AccountStakingPolicyConfig` валидирует
  `fraction_of_available` для всех четырёх fraction-политик; добавлены
  `lowerFixedFlatFraction()`/`upperFixedFlatFraction()`;
  `DefaultStakingPolicyFactory` создаёт обе по имени. CLI-флаги и манифест v2
  не менялись: `--staking-policy lower-fixed-flat-fraction` /
  `upper-fixed-flat-fraction` + `--staking-param fraction_of_available=...`.
- **Тесты.** `LowerUpperFixedFlatStakingPolicyTest` (Lower: 500k→3000,
  100k→1000, 0→0, округление вниз; Upper: 500k→5000, 100k→3000, 0→доля
  старта; проверки доли/версии/диапазона), `StakingPolicyConfigTest`
  (контракт/JSON/фабрика для обоих имён, отказ невалидных параметров). Итого
  `mvn verify` — 274 unit + 15 IT, 0 failures/errors.
- **Документы.** `ADR-0037`; change `add-lower-upper-fixed-flat-staking`
  архивирован; `REQ-STAKING-004` в `staking`; `data/runs/README.md` (четыре
  fraction-политики), глоссарий, `STATE.md`/`04-capability-map.md`/сессия/коммит
  обновлены.

## Отложили

- Полные прогоны на архиве с lower/upper не запускались (запрос — добавление
  политик; версии `data/runs/` не менялись). Gate M1 не пройден, live — вне
  `ADR-0013`; `Q-0043`/`Q-0044` deferred. Выбор следующего шага — сессия 48.

## Следующий шаг

Сессия 48: выбрать следующий срез/шаг и Gate 1/exit criteria в `STATE.md`;
при желании — прогон `lower-fixed-flat-fraction`/`upper-fixed-flat-fraction`
через `--runs-dir data/runs`.

## Проверки

- `openspec validate add-lower-upper-fixed-flat-staking --strict` — valid (до
  архивации); `openspec validate --specs --strict` — 10 passed, 0 failed;
  активных change нет.
- `design/staking-policy-config.schema.json` разобран как JSON.
- `mvn verify` — 274 unit + 15 IT, 0 failures/errors.

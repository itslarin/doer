---
id: ADR-0037
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [ADR-0036, ADR-0035, ADR-0027, ADR-0017, REQ-STAKING-001, REQ-STAKING-002, REQ-STAKING-003, REQ-STAKING-004, sessions/2026-12-25-45-fixed-flat-staking, sessions/2026-12-25-46-fixed-flat-1pct-run, sessions/2026-12-25-47-lower-upper-fixed-flat]
open_questions: [Q-0043, Q-0044]
---
# ADR-0037: LowerFixedFlatStakingPolicy и UpperFixedFlatStakingPolicy

## Контекст
`FixedFlatStakingPolicy` (`ADR-0036`) всегда считает долю от первоначального
размера счёта X, `FlatStakingPolicy` — всегда от текущего `available`.
Нужны две гибридные политики: `LowerFixedFlatStakingPolicy` (ставка растёт
пропорционально только при падении банка ниже X, при росте — фиксирована от X)
и `UpperFixedFlatStakingPolicy` (обратная: растёт пропорционально при росте
выше X, при падении — фиксирована от X).

## Решение
1. **`LowerFixedFlatStakingPolicy`** (`staking/LowerFixedFlatStakingPolicy.kt`):
   дескриптор `lower-fixed-flat-fraction`, параметр `fraction_of_available`
   ∈ (0,1], версия из конфигурации. База — `min(available, initialBankroll)`:
   `stake = floor_2(fraction × min(...))`. Если банк вырос выше стартового —
   `fraction × initialBankroll` (константа); если упал ниже — `fraction ×
   available` (пропорционально текущему банку); при неположительном
   `available` — `Money.ZERO`.
2. **`UpperFixedFlatStakingPolicy`** (`staking/UpperFixedFlatStakingPolicy.kt`):
   дескриптор `upper-fixed-flat-fraction`, тот же параметр/версия. База —
   `max(available, initialBankroll)`: `stake = floor_2(fraction × max(...))`.
   Если банк вырос выше стартового — ставка растёт пропорционально текущему
   `available`; если упал ниже — фиксирована на `fraction × initialBankroll`.
3. **Контракт и фабрика.** `AccountStakingPolicyConfig` валидирует
   `fraction_of_available` для всех четырёх fraction-политик (`flat-fraction`,
   `fixed-flat-fraction`, `lower-fixed-flat-fraction`,
   `upper-fixed-flat-fraction`); добавлены `lowerFixedFlatFraction()` и
   `upperFixedFlatFraction()`; `DefaultStakingPolicyFactory` создаёт политики
   по имени. CLI (`--staking-policy <name> --staking-param
   fraction_of_available=<доля>`) и манифест v2 не меняются — имя/версия/
   параметры уже фиксируются в `staking_policy`.
4. **Risk-гейт и границы.** Политики только предлагают размер; потолок и
   достаточность `available` проверяет `MinimalRiskGate`. `initialBankroll` —
   проекция своего счёта (`ADR-0036`); чужие счета не видны. Gate M1, AL-1
   paper, `ADR-0013`, существующие политики не меняются; новые политики не
   запускают live.

## Компромиссы
- Семантика «банк» в политике — это `StakingContext.available` (свободные
  средства счёта), как и у `flat-fraction`; при резервах `available` меньше
  bankroll, и граница X применяется к `available`.
- Округление вниз до 2 знаков (как у остальных политик).
- `upper-fixed-flat-fraction` при `available=0` всё ещё предлагает ставку от X
  (риск-гейт её отклонит по недостатку available); `lower-fixed-flat-fraction`
  возвращает ноль.

## Где реализовано/обеспечено
- Требование: `openspec/specs/staking/spec.md` (`REQ-STAKING-004`).
- Контракт: `openspec/changes/archive/2026-12-25-add-lower-upper-fixed-flat-staking/design.md`,
  `design/staking-policy-config.schema.json`.
- Код: `src/main/kotlin/com/example/doer/staking/LowerFixedFlatStakingPolicy.kt`,
  `UpperFixedFlatStakingPolicy.kt`, `StakingModels.kt`.
- Тесты: `src/test/kotlin/com/example/doer/staking/LowerUpperFixedFlatStakingPolicyTest.kt`,
  `StakingPolicyConfigTest.kt`.
- Сессия: `docs/sessions/2026-12-25-47-lower-upper-fixed-flat.md`.

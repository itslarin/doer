---
id: ADR-0036
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [ADR-0007, ADR-0017, ADR-0027, ADR-0035, REQ-STAKING-001, REQ-STAKING-002, REQ-STAKING-003, sessions/2026-12-25-25-staking-policy-config-versions, sessions/2026-12-25-44-staking-policy-cli, sessions/2026-12-25-45-fixed-flat-staking]
open_questions: [Q-0043, Q-0044]
---
# ADR-0036: FixedFlatStakingPolicy — фиксированная доля первоначального размера счёта

## Контекст
`FlatStakingPolicy` (`flat-fraction`) считает ставку как долю текущего
`available`: после убытков ставка уменьшается, после выигрышей растёт. Нужна
политика `FixedFlatStakingPolicy`, где для счёта с первоначальным размером X
ставка всегда равна `fraction_of_available × X` (доля от исходного банкролла
счёта, а не от текущего `available`). В `StakingContext` не было первоначального
размера счёта — только `available`, `losingStreak`, `drawdown`.

## Решение
1. **`StakingContext.initialBankroll: Money`.** Добавлено поле — первоначальный
   размер **своего** счёта (genesis/opening bankroll, проекция только этого
   счёта; положительный). `ReplayRunner` передаёт `openingBankroll`
   (`ledger.bankroll(accountId)` на старте replay, до ставок), `SizingStress` —
   стартовый `bankroll` симуляции. Чужие счета и общий банкролл не видны.
2. **`FixedFlatStakingPolicy`** (`staking/FixedFlatStakingPolicy.kt`): дескриптор
   `fixed-flat-fraction`, обязательный параметр `fraction_of_available` ∈ (0,1]
   (без дефолта). `size = floor_2(fraction_of_available × initialBankroll)` —
   не зависит от текущего `available`, серии убытков и просадки. Если
   `initialBankroll` не положителен — `Money.ZERO` (как у flat при нулевом
   available). Доступность и лимиты по-прежнему проверяет единый risk-гейт
   (`MinimalRiskGate`: потолок 5% available, достаточность available); при
   отказе гейта ордер не создаётся.
3. **Контракт и фабрика.** `AccountStakingPolicyConfig` валидирует
   `fraction_of_available` одинаково для `flat-fraction` и
   `fixed-flat-fraction`; `DefaultStakingPolicyFactory` создаёт
   `FixedFlatStakingPolicy` по имени `fixed-flat-fraction`.
   `AccountStakingPolicyConfig.fixedFlatFraction()` возвращает параметр; JSON
   `staking-policy-config` не меняет структуру (params — decimal-строки).
   CLI `--staking-policy fixed-flat-fraction --staking-param
   fraction_of_available=<доля>` работает без изменений CLI-кода (`ADR-0035`),
   манифест v2 фиксирует `staking_policy{name,version,params}`.
4. **Границы.** `flat-fraction` сохраняется без изменений; новые политики
   (мартингейл и т.п.) не вводятся. Gate M1, AL-1 paper, `ADR-0013`,
   контракты отчётов не меняются. `initialBankroll` — не лимит и не размер
   ставки; размер остаётся за политикой, лимиты — за risk-гейтом.

## Компромиссы
- `StakingContext` расширен полем `initialBankroll`; все конструкторы контекста
  обновлены (replay, sizing, тесты) — это осознанное изменение контракта
  контекста, а не политики.
- При фиксированной ставке от X и глубоких убытках возможна ситуация, когда
  ставка превышает доступное/потолок — risk-гейт её отклонит; политика не
  подстраивает размер молча.
- Параметр по-прежнему называется `fraction_of_available` (единая схема с
  `flat-fraction`), хотя для `fixed-flat-fraction` база — первоначальный размер
  счёта; смысл зафиксирован в `REQ-STAKING-003` и документации.

## Где реализовано/обеспечено
- Требования: `openspec/specs/staking/spec.md` (`REQ-STAKING-001` — контекст с
  `initialBankroll`, `REQ-STAKING-003` — `FixedFlatStakingPolicy`).
- Контракт: `openspec/changes/archive/2026-12-25-add-fixed-flat-staking/design.md`,
  `design/staking-policy-config.schema.json`.
- Код: `src/main/kotlin/com/example/doer/staking/FixedFlatStakingPolicy.kt`,
  `staking/StakingModels.kt` (`fixed-flat-fraction`, фабрика, валидация),
  `staking/StakingPort.kt` (`initialBankroll`), `feed/adapter/inbound/replay/ReplayRunner.kt`,
  `validate/domain/SizingStress.kt`.
- Тесты: `staking/FixedFlatStakingPolicyTest.kt`,
  `staking/StakingPolicyConfigTest.kt`, `feed/.../ReplayRunnerTest.kt`,
  `archive/ArchiveRunCliTest.kt`, `staking/StakingPolicyRegistryTest.kt`.
- Сессия: `docs/sessions/2026-12-25-45-fixed-flat-staking.md`.

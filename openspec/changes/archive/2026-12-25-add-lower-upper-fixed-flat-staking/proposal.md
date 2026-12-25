# add-lower-upper-fixed-flat-staking

## Why
Нужны две гибридные политики сайзинга между `flat-fraction` (доля текущего
`available`) и `fixed-flat-fraction` (доля первоначального размера счёта):
`LowerFixedFlatStakingPolicy` — при падении банка ставка пропорциональна
текущему банку, при росте фиксирована от старта; `UpperFixedFlatStakingPolicy`
— обратная.

## What Changes
- `LowerFixedFlatStakingPolicy` (`lower-fixed-flat-fraction`):
  `stake = floor_2(fraction × min(available, initialBankroll))`.
- `UpperFixedFlatStakingPolicy` (`upper-fixed-flat-fraction`):
  `stake = floor_2(fraction × max(available, initialBankroll))`.
- `AccountStakingPolicyConfig`/`DefaultStakingPolicyFactory` поддерживают оба
  имени и параметр `fraction_of_available` ∈ (0,1]; CLI/манифест v2 работают по
  имени без изменений флагов.
- Вне среза: новые политики других семейств, live, Gate M1.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `staking`: добавляется `REQ-STAKING-004` — Lower/UpperFixedFlatStakingPolicy.

## Impact
- Спецификации: `openspec/specs/staking/spec.md` (дельта в этом change).
- Документы: `docs/adr/ADR-0037-lower-upper-fixed-flat-staking.md`,
  `docs/STATE.md`, `docs/04-capability-map.md`, `docs/02-glossary.md`,
  `data/runs/README.md`, сессия 47.
- Код: `staking/LowerFixedFlatStakingPolicy.kt`,
  `staking/UpperFixedFlatStakingPolicy.kt`, `staking/StakingModels.kt`; тесты
  `LowerUpperFixedFlatStakingPolicyTest`, `StakingPolicyConfigTest`.

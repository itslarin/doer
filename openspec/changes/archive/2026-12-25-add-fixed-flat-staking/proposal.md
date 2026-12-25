# add-fixed-flat-staking

## Why
`FlatStakingPolicy` (`flat-fraction`) считает ставку от текущего `available`:
после убытков ставка уменьшается. Нужна `FixedFlatStakingPolicy`, где для счёта
с первоначальным размером X ставка всегда равна `fraction_of_available × X`
(доля первоначального размера счёта). В `StakingContext` не было `initialBankroll`.

## What Changes
- `StakingContext.initialBankroll` — первоначальный размер своего счёта
  (genesis/opening bankroll); передаётся из `ReplayRunner` и `SizingStress`.
- Новая `FixedFlatStakingPolicy` (`fixed-flat-fraction`): обязательный
  `fraction_of_available` ∈ (0,1], `stake = floor_2(fraction × initialBankroll)`,
  не зависит от текущего available/серии/просадки; risk-гейт по-прежнему
  ограничивает и отклоняет.
- `AccountStakingPolicyConfig`/`DefaultStakingPolicyFactory` поддерживают
  `fixed-flat-fraction`; CLI `--staking-policy fixed-flat-fraction` доступен без
  изменения флагов; манифест v2 фиксирует имя/версию/параметры.
- `flat-fraction` сохраняется; вне среза — другие политики, live, Gate M1.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `staking`: `REQ-STAKING-001` (контекст с `initialBankroll`), новая
  `REQ-STAKING-003` (`FixedFlatStakingPolicy`).

## Impact
- Спецификации: `openspec/specs/staking/spec.md` (дельта в этом change).
- Документы: `docs/adr/ADR-0036-fixed-flat-staking.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/02-glossary.md`, `data/runs/README.md`,
  сессия 45.
- Код: `staking` (`FixedFlatStakingPolicy`, `StakingModels`, `StakingPort`),
  `feed` (`ReplayRunner`), `validate` (`SizingStress`); тесты staking/replay/CLI.

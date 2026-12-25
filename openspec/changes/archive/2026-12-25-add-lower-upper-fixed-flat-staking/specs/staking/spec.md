# staking Specification

## ADDED Requirements

### Requirement: REQ-STAKING-004 Lower и Upper FixedFlatStakingPolicy
Нормативность: MUST.
`lower-fixed-flat-fraction` считает `fraction_of_available` от
`min(available, initialBankroll)`, `upper-fixed-flat-fraction` — от
`max(available, initialBankroll)`. При росте банка lower фиксирует ставку от
старта, upper растит пропорционально; при падении — наоборот. Обе: явный
параметр (0,1], лимиты — risk-гейт, фабрика по имени.
Источник: `ADR-0037`, `ADR-0036`, `REQ-STAKING-001`, `REQ-STAKING-003`,
`REQ-STRATEGY-010`.

#### Scenario: Lower — рост фиксирован, падение пропорционально
- **WHEN** `initialBankroll` = 300 000, доля 0.01
- **THEN** при `available` = 500 000 ставка 3 000 (доля стартового размера)
- **AND** при `available` = 100 000 ставка 1 000 (доля текущего банка)
- **AND** при `available` ≤ 0 ставка 0

#### Scenario: Upper — рост пропорционален, падение фиксировано
- **WHEN** `initialBankroll` = 300 000, доля 0.01
- **THEN** при `available` = 500 000 ставка 5 000 (доля текущего банка)
- **AND** при `available` = 100 000 ставка 3 000 (доля стартового размера)
- **AND** риск-гейт отклоняет ставку, если `available` недостаточно

#### Scenario: Контракт и фабрика
- **WHEN** конфигурация содержит имя `lower-fixed-flat-fraction` или
  `upper-fixed-flat-fraction` и `fraction_of_available` в (0,1]
- **THEN** фабрика создаёт соответствующую политику с версией из конфигурации
- **AND** отсутствие/лишний параметр или значение вне диапазона отклоняются

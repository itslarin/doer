# staking Specification

## Purpose
Сайзинг ставки от проекций своего счёта: политика и её версия принадлежат счёту и не видят средств других счетов.

## Requirements

### Requirement: REQ-STAKING-001 Сайзинг от Available счёта
Нормативность: MUST.
`StakingPort.size` получает `StakingContext` только из проекций своего счёта:
`available`, `losingStreak`, `drawdown`, `initialBankroll` (genesis счёта).
Политика разрешается по `accountId` из cold-конфигурации (`REQ-CONTROL-001`);
без неё — `POLICY_NOT_CONFIGURED` без дефолта. Общий банкролл, баланс площадки и
средства других счетов не используются; лимиты — `CAP-RISK` (`ADR-0007`).
Источник: `ADR-0017`, `ADR-0027`, `ADR-0007`.

#### Scenario: Доступное другого счёта недоступно
- **WHEN** у счёта A `Available` = 10 000, у счёта B — 500 000
- **THEN** политика счёта A видит в контексте только 10 000
- **AND** предложенный размер не может превышать доступное счёта A

#### Scenario: Контекст после резерва и просадки
- **WHEN** в счёте A есть активный резерв под ордер и серия убытков
- **THEN** контекст сайзинга содержит `available` с учётом резерва и `losingStreak` счёта A
- **AND** значения счёта B не попадают в контекст

#### Scenario: Первоначальный размер счёта в контексте
- **WHEN** счёт A открыт с genesis X
- **THEN** `StakingContext.initialBankroll` равен X независимо от текущего `available`
- **AND** `initialBankroll` другого счёта в контекст не попадает

#### Scenario: Политика счёта не задана
- **WHEN** для счёта нет активной `StakingPolicy`
- **THEN** размер ставки не предлагается с признаком `POLICY_NOT_CONFIGURED`
- **AND** значение по умолчанию не подставляется

### Requirement: REQ-STAKING-002 Политика и версия счёта
Нормативность: MUST.
Каждый счёт имеет активную `StakingPolicy` с дескриптором (имя, версия) и явными
параметрами (`openspec/schemas/staking-policy-config.schema.json`). Смена политики,
версии или параметров создаёт новую версию только своего счёта; прежняя сохраняется,
другой счёт не меняется.
Источник: `ADR-0017`, `ADR-0007`, `ADR-0020`, `ADR-0027`.

#### Scenario: Смена политики одного счёта
- **WHEN** для счёта A подключена другая версия `StakingPolicy`
- **THEN** последующие размеры счёта A считаются новой политикой
- **AND** политика и размеры счёта B не меняются

#### Scenario: Прежняя версия политики сохранена
- **WHEN** политика счёта A обновлена до новой версии
- **THEN** прежняя версия политики A остаётся доступной для аудита
- **AND** история счёта B не смешивается с историей A

#### Scenario: Параметры политики — часть версии
- **WHEN** у счёта A изменён параметр `FlatStakingPolicy`
- **THEN** создаётся новая версия политики счёта A
- **AND** параметры и размеры счёта B не меняются

### Requirement: REQ-STAKING-003 FixedFlatStakingPolicy — доля первоначального размера
Нормативность: MUST.
`FixedFlatStakingPolicy` (дескриптор `fixed-flat-fraction`, параметр
`fraction_of_available` ∈ (0,1]) даёт `stake = floor_2(fraction × initialBankroll)`
— долю первоначального размера счёта; текущий `available`, серия убытков и
просадка не влияют. Лимиты проверяет risk-контроль; фабрика создаёт политику по
имени.
Источник: `ADR-0007`, `ADR-0017`, `ADR-0027`, `REQ-STAKING-001`,
`REQ-STAKING-002`, `REQ-STRATEGY-010`.

#### Scenario: Ставка не меняется при изменении Available
- **WHEN** первоначальный размер счёта 300 000, доля 0.015, а `available` упал до 90 000
- **THEN** политика предлагает 4 500 на каждую ставку
- **AND** серия убытков и просадка не меняют размер

#### Scenario: База — initialBankroll, не available
- **WHEN** `initialBankroll` = 10 000, `available` = 1 000, доля 0.02
- **THEN** политика предлагает 200
- **AND** если risk-контроль отклоняет ставку (потолок/недостаточно available),
  ордер не создаётся

#### Scenario: Контракт и фабрика политики
- **WHEN** конфигурация политики содержит имя `fixed-flat-fraction` и
  `fraction_of_available` в (0,1]
- **THEN** `DefaultStakingPolicyFactory` создаёт `FixedFlatStakingPolicy` с
  версией дескриптора из конфигурации
- **AND** отсутствие параметра, лишний параметр или значение вне диапазона
  отклоняются

### Requirement: REQ-STAKING-004 Lower и Upper FixedFlatStakingPolicy
Нормативность: MUST.
`lower-fixed-flat-fraction` считает `fraction_of_available` от
`min(available, initialBankroll)`, `upper-fixed-flat-fraction` — от
`max(available, initialBankroll)`. При росте банка lower фиксирует ставку от
старта, upper растит пропорционально; при падении — наоборот. Обе: явный
параметр (0,1], лимиты — risk-контроль, фабрика по имени.
Источник: `ADR-0027`, `REQ-STAKING-001`, `REQ-STAKING-003`,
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
- **AND** risk-контроль отклоняет ставку, если `available` недостаточно

#### Scenario: Контракт и фабрика
- **WHEN** конфигурация содержит имя `lower-fixed-flat-fraction` или
  `upper-fixed-flat-fraction` и `fraction_of_available` в (0,1]
- **THEN** фабрика создаёт соответствующую политику с версией из конфигурации
- **AND** отсутствие/лишний параметр или значение вне диапазона отклоняются

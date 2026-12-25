# strategy Specification

## ADDED Requirements

### Requirement: REQ-STRATEGY-010 StakingPolicy по имени в архивном прогоне
Нормативность: MUST.
`ArchiveRunCli` выбирает `StakingPolicy` по имени и явным параметрам через
`AccountStakingPolicyConfig` и `DefaultStakingPolicyFactory`; одна политика
используется в replay, validation и сайте/стрессе. Неизвестная политика или
невалидные параметры отклоняются до загрузки архива; манифест
`archive-run-manifest-v2` фиксирует `staking_policy{name,version,params}`.
Источник: `ADR-0035`, `ADR-0027`, `ADR-0031`, `REQ-STAKING-001`, `REQ-STAKING-002`,
`REQ-STRATEGY-008`.

#### Scenario: Политика задаётся по имени и параметрам
- **WHEN** CLI запущен с `--staking-policy flat-fraction --staking-version v2 --staking-param fraction_of_available=0.02`
- **THEN** прогон использует `FlatStakingPolicy` с долей 0.02 и версией `v2`
- **AND** манифест версии содержит `staking_policy{name,version,params}`
- **AND** `replay-summary.json` содержит имя и версию политики

#### Scenario: Неизвестная политика или невалидные параметры
- **WHEN** указано неизвестное имя политики, неполный набор параметров или значение вне диапазона
- **THEN** запуск завершается ошибкой до загрузки архива
- **AND** каталог версии/вывода не создаётся

#### Scenario: Устаревший `--staking-fraction`
- **WHEN** команда передаёт `--staking-fraction`
- **THEN** CLI отклоняет флаг с подсказкой использовать `--staking-policy`/`--staking-param`
- **AND** значение не подставляется молча

#### Scenario: Одна политика на всех этапах
- **WHEN** прогон выполняется с заданной политикой
- **THEN** `ReplayRunner`, `RunValidation` и `SizingStress` получают один и тот же
  registry политики
- **AND** метрики отчёта согласованы с выбранными параметрами

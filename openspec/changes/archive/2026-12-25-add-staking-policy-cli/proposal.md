# add-staking-policy-cli

## Why
`ArchiveRunner` жёстко создавал `flat-fraction` из `--staking-fraction`; имя и
версия политики были зашиты в раннере, параметры не попадали в манифест, а
выбрать другую `StakingPolicy` без правки кода было нельзя.

## What Changes
- CLI: `--staking-policy <name>`, опциональный `--staking-version <ver>`,
  повторяемые `--staking-param key=value`; `--staking-fraction` удалён и
  отклоняется с подсказкой.
- `ArchiveRunRequest` хранит `AccountStakingPolicyConfig`; `ArchiveRunner`
  создаёт политику через `DefaultStakingPolicyFactory` до загрузки архива и
  использует один registry в replay и validation/сайзинге.
- Манифест прогона `archive-run-manifest-v2`: блок `staking_policy{name,version,
  params}` вместо `staking_fraction`; в `replay-summary.json` — имя/версия
  политики. Исторические v1-версии не переписываются.
- Вне среза: новые политики (кроме существующей `flat-fraction`), live, Gate M1.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `strategy`: добавляется `REQ-STRATEGY-010` — выбор `StakingPolicy` по имени и
  параметрам в архивном прогоне.

## Impact
- Спецификации: `openspec/specs/strategy/spec.md` (дельта в этом change).
- Документы: `docs/adr/ADR-0035-staking-policy-cli.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `data/runs/README.md`, `data/archive/README.md`,
  сессия 44.
- Код: `validate/ArchiveRunCli.kt`, `validate/ArchiveRunner.kt`; тесты
  `ArchiveRunCliTest`, `ArchiveRunnerTest`.

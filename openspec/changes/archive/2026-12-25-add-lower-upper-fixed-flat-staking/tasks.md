# Tasks

## 1. Документы и контракты
- [x] 1.1 `ADR-0037`; change `add-lower-upper-fixed-flat-staking`: proposal,
  дельта `staking` (`REQ-STAKING-004`), `design.md`,
  `design/staking-policy-config.schema.json`, `tasks.md`;
  `openspec validate add-lower-upper-fixed-flat-staking --strict` зелёный

## 2. Код и тесты
- [x] 2.1 `LowerFixedFlatStakingPolicy` (`lower-fixed-flat-fraction`):
  `floor_2(fraction × min(available, initialBankroll))`; `available <= 0` → 0
- [x] 2.2 `UpperFixedFlatStakingPolicy` (`upper-fixed-flat-fraction`):
  `floor_2(fraction × max(available, initialBankroll))`
- [x] 2.3 `AccountStakingPolicyConfig` (`fraction_of_available` для всех 4
  fraction-политик, методы) и `DefaultStakingPolicyFactory` (ветки имён)
- [x] 2.4 Тесты `LowerUpperFixedFlatStakingPolicyTest`, `StakingPolicyConfigTest`
  (контракт/JSON/фабрика для lower/upper)

## 3. Документы, проверки и закрытие
- [x] 3.1 Обновить `data/runs/README.md`, `docs/02-glossary.md`, `STATE.md`,
  `04-capability-map.md`, сессию 47
- [x] 3.2 `mvn verify` и `openspec validate --specs --strict` зелёные;
  синхронизировать основную `staking`; архивировать change; коммит

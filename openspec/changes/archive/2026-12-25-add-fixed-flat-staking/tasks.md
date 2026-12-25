# Tasks

## 1. Документы и контракты
- [x] 1.1 `ADR-0036`; change `add-fixed-flat-staking`: proposal, дельта
  `staking` (`MODIFIED REQ-STAKING-001`, `ADDED REQ-STAKING-003`), `design.md`,
  `design/staking-policy-config.schema.json`, `tasks.md`;
  `openspec validate add-fixed-flat-staking --strict` зелёный

## 2. Код
- [x] 2.1 `StakingContext.initialBankroll`; `ReplayRunner` передаёт
  `openingBankroll`, `SizingStress` — стартовый `bankroll`; обновить все
  конструкторы/тесты
- [x] 2.2 `FixedFlatStakingPolicy` (`fixed-flat-fraction`):
  `floor_2(fraction_of_available × initialBankroll)`, не зависит от
  available/streak/drawdown; `AccountStakingPolicyConfig` +
  `DefaultStakingPolicyFactory` поддерживают имя; `flat-fraction` не меняется
- [x] 2.3 Тесты: `FixedFlatStakingPolicyTest` (постоянная ставка, база
  initialBankroll, диапазон), `StakingPolicyConfigTest` (контракт/фабрика/JSON),
  `ReplayRunnerTest` (ставка 4500 после убытка/выигрыша),
  `ArchiveRunCliTest` (выбор `fixed-flat-fraction` в `--runs-dir`, манифест v2)

## 3. Документы, проверки и закрытие
- [x] 3.1 Обновить `data/runs/README.md` (обе политики), `docs/02-glossary.md`,
  `STATE.md`, `04-capability-map.md`, сессию 45
- [x] 3.2 `mvn verify` и `openspec validate --specs --strict` зелёные;
  синхронизировать основную `staking`; архивировать change; коммит

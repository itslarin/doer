# Tasks

## 1. Документы и контракты
- [x] 1.1 `ADR-0035`; change `add-staking-policy-cli`: proposal, дельта
  `strategy` (`REQ-STRATEGY-010`), `design.md`,
  `design/run-manifest-v2.schema.json`, `tasks.md`;
  `openspec validate add-staking-policy-cli --strict` зелёный

## 2. CLI и раннер
- [x] 2.1 `ArchiveRunCli`: `--staking-policy`, `--staking-version` (дефолт
  `archive`), повторяемые `--staking-param key=value`; отказ
  `--staking-fraction`; сборка/валидация `AccountStakingPolicyConfig` и фабрики
  до создания output-каталога и загрузки архива; манифест v2 с
  `staking_policy{name,version,params}`; summary с именем/версией
- [x] 2.2 `ArchiveRunner`: `ArchiveRunRequest.stakingPolicy:
  AccountStakingPolicyConfig` вместо `stakingFraction`; registry через
  `DefaultStakingPolicyFactory` до загрузки архива; один registry для replay и
  validation/сайзинга
- [x] 2.3 Тесты: `ArchiveRunCliTest` (имя/версия/параметры в манифесте v2 и
  summary, отказ неизвестной политики/значения 1.5/старого флага, fail fast без
  output-dir), `ArchiveRunnerTest` со `stakingPolicy`

## 3. Документы, проверки и закрытие
- [x] 3.1 Обновить команды в `data/runs/README.md`/`data/archive/README.md`;
  `STATE.md`, `04-capability-map.md`, сессия 44
- [x] 3.2 `mvn verify` и `openspec validate --specs --strict` зелёные;
  синхронизировать основную `strategy`; архивировать change; коммит

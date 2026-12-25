# Design: add-staking-policy-cli

## Контекст

`ArchiveRunner.fixedStaking(fraction)` создавал `FlatStakingPolicy(fraction,
"archive")`; CLI принимал только `--staking-fraction`. Контракт
`AccountStakingPolicyConfig` и `DefaultStakingPolicyFactory` уже есть
(`ADR-0027`). Нужно выбирать политику по имени и параметрам, не зашивая её в
раннере, и фиксировать политику в манифесте.

## Решение

1. **CLI (`ArchiveRunCli`).**
   - `--staking-policy <name>` (обязателен), `--staking-version <ver>`
     (опционально, по умолчанию `archive`), `--staking-param key=value`
     (повторяемый; парсинг `parseArgs` переведён на `Map<String, List<String>>`).
   - Строится `AccountStakingPolicyConfig(accountId, StakingDescriptor(name,
     version), params)`; валидация контракта (`flat-fraction` требует ровно
     `fraction_of_available` ∈ (0,1], decimal-строки) и фабрика
     `DefaultStakingPolicyFactory().create` вызываются **до** создания каталога
     результата и загрузки архива.
   - `--staking-fraction` отклоняется с подсказкой; `--generated-at` по-прежнему
     отклоняется (`ADR-0034`).
   - `replay-summary.json` дополняется `staking_policy` и `staking_policy_version`.
2. **`ArchiveRunRequest` / `ArchiveRunner`.**
   - `stakingFraction: BigDecimal` → `stakingPolicy: AccountStakingPolicyConfig`;
     `init` проверяет совпадение `accountId`.
   - `fixedStaking(config)` вызывает `DefaultStakingPolicyFactory().create(config)`
     и возвращает `StakingPolicyRegistry` с `descriptor = config.descriptor`;
     registry создаётся до `ArchiveFeedSession.load` и один передаётся в
     `ReplayRunner` и `RunValidation` (включая `SizingStress`).
3. **Манифест `archive-run-manifest-v2`.** `schema_version =
   "archive-run-manifest-v2"`; топ-level `staking_policy{name,version,params}`
   (params отсортированы), из `parameters` удалён `staking_fraction`. Схема —
   `design/run-manifest-v2.schema.json`. Старые версии `data/runs` (v1) остаются
   как история; тест проверяет v2.
4. **Тесты.** `ArchiveRunCliTest`: аргументы с `--staking-policy flat-fraction
   --staking-version archive-v1 --staking-param fraction_of_available=0.015`,
   проверка манифеста v2 и summary; отказ неизвестной политики, значения 1.5,
   старого `--staking-fraction`, без создания output-dir. `ArchiveRunnerTest`:
   запрос со `stakingPolicy` и прежние метрики.

## Risks / Trade-offs

- Breaking change для скриптов с `--staking-fraction`; заменено явной ошибкой с
  подсказкой.
- Пока фабрика поддерживает только `flat-fraction`; расширение — ветка фабрики,
  без изменения раннера/CLI.
- Версия дескриптора по умолчанию `archive`; для сравнения версий задаётся
  явно через `--staking-version`.

## Migration Plan

1. `ADR-0035`; change `add-staking-policy-cli` (`proposal`, дельта
   `REQ-STRATEGY-010`, `design`, `run-manifest-v2.schema.json`, `tasks`);
   `openspec validate add-staking-policy-cli --strict`.
2. Код/тесты; обновить README-команды и `STATE.md`/`04-capability-map.md`.
3. `mvn verify`, `openspec validate --specs --strict`, синхронизировать основную
   `strategy`, архивировать change, сессия 44, коммит.

Откат: вернуть `stakingFraction`/`--staking-fraction`; манифест v1 остаётся
валидным для истории.

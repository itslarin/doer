---
id: SESSION-2026-12-25-44
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADR-0035, ADR-0027, ADR-0031, ADR-0033, ADR-0034, REQ-STAKING-001, REQ-STAKING-002, REQ-STRATEGY-010, sessions/2026-12-25-42-run-results-in-repo, sessions/2026-12-25-43-system-run-time]
---

# 2026-12-25 · 44 — StakingPolicy по имени и параметрам в CLI

**Цель сессии:** убрать жёстко зашитую `FlatStakingPolicy` из `ArchiveRunner`
и дать CLI выбирать `StakingPolicy` по имени с явными параметрами (через
существующий контракт `AccountStakingPolicyConfig` и фабрику).
**Exit:** `--staking-policy`/`--staking-version`/`--staking-param`;
`--staking-fraction` удалён; манифест `archive-run-manifest-v2` с
`staking_policy`; тесты/README/ADR-0035/STATE/сессия/коммит обновлены;
`mvn verify` и `openspec validate --specs --strict` зелёные.

## Решили

- **CLI (`ArchiveRunCli`).** `--staking-policy <name>` обязателен;
  `--staking-version <ver>` опционален (дефолт `archive`);
  `--staking-param key=value` повторяемый (`parseArgs` → `Map<String, List<String>>`).
  Строится `AccountStakingPolicyConfig(accountId, StakingDescriptor(name,
  version), params)`; валидность контракта и наличие политики в
  `DefaultStakingPolicyFactory` проверяются **до** создания каталога версии и
  загрузки CSV. `--staking-fraction` удалён и отклоняется с подсказкой;
  `--generated-at` по-прежнему отклоняется. В `replay-summary.json` добавлены
  `staking_policy` и `staking_policy_version`.
- **Раннер.** `ArchiveRunRequest.stakingFraction` заменён на
  `stakingPolicy: AccountStakingPolicyConfig` (проверка счёта); `ArchiveRunner`
  создаёт registry через `DefaultStakingPolicyFactory().create(config)` до
  `ArchiveFeedSession.load`; один registry идёт в `ReplayRunner` и
  `RunValidation` (включая `SizingStress`).
- **Манифест v2.** `archive-run-manifest-v2`: топ-level
  `staking_policy{name,version,params}` (params отсортированы), из `parameters`
  удалён `staking_fraction`. Схема —
  `design/run-manifest-v2.schema.json`; исторические версии v1 не переписаны.
- **Тесты.** `ArchiveRunCliTest`: `--staking-policy flat-fraction
  --staking-version archive-v1 --staking-param fraction_of_available=0.015`;
  манифест v2 с именем/версией/параметрами; отказ неизвестной политики
  (`martingale`), значения `1.5`, старого `--staking-fraction`; неудачный запуск
  не создаёт output-dir. `ArchiveRunnerTest`: запрос со `stakingPolicy` и
  прежние метрики. Итого `mvn verify` — 265 unit + 15 IT, 0 failures/errors.
- **Документы.** `ADR-0035`; change `add-staking-policy-cli` архивирован;
  `REQ-STRATEGY-010` в основной `strategy`; команды в `data/runs/README.md` и
  `data/archive/README.md` переведены на `--staking-policy`/`--staking-param`;
  `STATE.md`/`04-capability-map.md`/сессия 44/коммит обновлены.

## Отложили

- Новые `StakingPolicy` (кроме `flat-fraction`) не вводились: архитектура
  готова — новая политика добавляется в `DefaultStakingPolicyFactory` и
  вызывается по имени. `Q-0043` (параметры baseline) и `Q-0044` (политика
  хранения версий) остаются deferred.
- Gate M1 не пройден (полный прогон `REFUSED`); live/реальные деньги —
  `ADR-0013`. Выбор следующего среза/шага — сессия 45.

## Следующий шаг

Сессия 45: выбрать следующий срез/шаг и Gate 1/exit criteria в `STATE.md`
(`CAP-INTAKE` после снятия `Q-0007`/`Q-0019`/`Q-0004`, итерация
baseline/калибровки, `CAP-DETECT`); прогоны запускать с `--staking-policy` и
`--staking-param`.

## Проверки

- `openspec validate add-staking-policy-cli --strict` — valid (до архивации);
  `openspec validate --specs --strict` — 10 passed, 0 failed; активных change нет.
- `mvn verify` — 265 unit + 15 IT, 0 failures/errors.
- `ArchiveRunCliTest`: манифест v2/`staking_policy`, summary с именем/версией
  политики; fail fast для неизвестной политики/невалидных параметров/старого
  флага без создания `output-dir`.

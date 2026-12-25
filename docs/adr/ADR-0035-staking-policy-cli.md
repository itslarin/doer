---
id: ADR-0035
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [ADR-0027, ADR-0030, ADR-0031, ADR-0033, REQ-STAKING-001, REQ-STAKING-002, REQ-STRATEGY-008, REQ-STRATEGY-009, sessions/2026-12-25-25-staking-policy-config-versions, sessions/2026-12-25-44-staking-policy-cli]
open_questions: [Q-0043, Q-0044]
---
# ADR-0035: StakingPolicy по имени и параметрам в архивном прогоне

## Контекст
`ArchiveRunner` жёстко создавал `fixedStaking(fraction)`:
`FlatStakingPolicy(fraction, version="archive")`, а CLI принимал только
`--staking-fraction`. Имя политики и версия были зашиты в раннере, новые
политики нельзя было выбрать без правки кода, а параметры политики не
фиксировались в манифесте прогона. При этом контракт
`AccountStakingPolicyConfig` (`REQ-STAKING-002`, `ADR-0027`) и штатная фабрика
`DefaultStakingPolicyFactory` уже существуют.

## Решение
1. **CLI задаёт политику по имени и параметрам:**
   - `--staking-policy <name>` (обязателен; сейчас `DefaultStakingPolicyFactory`
     поддерживает `flat-fraction`, новые политики добавляются в фабрику);
   - `--staking-version <version>` (опционально; по умолчанию `archive`, входит в
     дескриптор политики/манифест);
   - `--staking-param <key=value>` (повторяемый; значения — decimal-строки,
     повтор ключа/неизвестный/неполный набор отклоняются контрактом
     `AccountStakingPolicyConfig`);
   - `--staking-fraction` удалён и отклоняется с подсказкой на
     `--staking-policy flat-fraction --staking-param fraction_of_available=<доля>`.
2. **Сборка политики до загрузки архива.** CLI строит
   `AccountStakingPolicyConfig(accountId, StakingDescriptor(name, version), params)`
   и проверяет политику через `DefaultStakingPolicyFactory().create(...)` до
   создания каталога версии и парсинга CSV (fail fast; невалидный запуск не
   оставляет пустых каталогов). `ArchiveRunRequest.stakingFraction` заменён на
   `stakingPolicy: AccountStakingPolicyConfig` с проверкой совпадения счёта;
   `ArchiveRunner` создаёт registry через фабрику и передаёт его и в
   `ReplayRunner`, и в `RunValidation`/`SizingStress` — одна и та же политика на
   всех этапах.
3. **Манифест версии — `archive-run-manifest-v2`.** Добавлен топ-level блок
   `staking_policy{name,version,params}`, из `parameters` удалён
   `staking_fraction`. В `replay-summary.json` добавлены `staking_policy` и
   `staking_policy_version`. Исторические версии `data/runs/...` с v1 не
   переписываются; их `staking_fraction` остаётся в старых манифестах.
   Схема — `openspec/changes/archive/2026-12-25-add-staking-policy-cli/design/run-manifest-v2.schema.json`.
4. **Границы.** Новые политики (например, мартингейл-семейство) не вводятся —
   архитектурная возможность уже есть через фабрику и порт; Gate M1, AL-1 paper,
   `ADR-0013`, `strategy-config-v1`/`validate-report-v1`/`coverage-report-v1` не
   меняются. Числовые значения политик по-прежнему явные, без дефолтов в коде
   (дефолт `archive` — только версия дескриптора).

## Компромиссы
- `--staking-fraction` ломает старые команды запуска; это осознанно — единый
  явный путь `--staking-policy` + `--staking-param`.
- Пока реализована только `flat-fraction`; выбор по имени проверяет фабрика и
  падает с понятной ошибкой для неизвестной политики.
- Версия дескриптора по умолчанию `archive`; для сравнения версий политик её
  следует задавать явно (`--staking-version`).

## Где реализовано/обеспечено
- Требование: `openspec/specs/strategy/spec.md` (`REQ-STRATEGY-010`).
- Контракт: `openspec/changes/archive/2026-12-25-add-staking-policy-cli/design.md`,
  `design/run-manifest-v2.schema.json`.
- Код: `src/main/kotlin/com/example/doer/validate/ArchiveRunCli.kt`
  (`--staking-policy`, `--staking-version`, `--staking-param`, манифест v2),
  `src/main/kotlin/com/example/doer/validate/ArchiveRunner.kt` (registry через
  `DefaultStakingPolicyFactory`).
- Тесты: `src/test/kotlin/com/example/doer/archive/ArchiveRunCliTest.kt`,
  `archive/ArchiveRunnerTest.kt`.
- Сессия: `docs/sessions/2026-12-25-44-staking-policy-cli.md`.

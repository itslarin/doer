# use-system-run-time

## Why
`--generated-at` в `ArchiveRunCli` — ручной параметр времени, который задаёт
`generated_at` отчётов/манифеста, `retrievedAt` и имя версии в `--runs-dir`.
Ошибка/забытая смена даты оператором искажает метаданные и версионирование.

## What Changes
- Удалить `--generated-at` из CLI; время генерации брать системное
  (`Instant.now()` в UTC с точностью до секунды) один раз на прогон.
- Использовать это время для `generated_at`, `retrievedAt` и имени каталога
  версии `--runs-dir` (суффикс `-2`, … при совпадении секунды).
- Старый флаг `--generated-at` отклоняется с явной ошибкой.
- Обновить сценарии `REQ-STRATEGY-008`/`REQ-STRATEGY-009`, документацию и
  команды в README; исторические версии `data/runs/...20-00-00Z` и `21-00-00Z`
  не переписываются.
- Вне среза: Gate M1, контракты отчётов, `ADR-0013`, новые стратегии.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `strategy`: `REQ-STRATEGY-008`/`REQ-STRATEGY-009` — системное время прогона
  вместо `--generated-at`.

## Impact
- Спецификации: `openspec/specs/strategy/spec.md` (дельта в этом change).
- Документы: `docs/adr/ADR-0034-system-run-time.md`, `docs/STATE.md`,
  `data/runs/README.md`, `data/archive/README.md`, сессия 43.
- Код: `src/main/kotlin/com/example/doer/validate/ArchiveRunCli.kt`; тест
  `ArchiveRunCliTest`.

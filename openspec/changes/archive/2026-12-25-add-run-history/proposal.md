# add-run-history

## Why
Архив уже в репозитории (`ADR-0032`), но результаты прогонов писались в
произвольный `--output-dir`/temp и не версионировались. Для сравнения версий,
аудита и воспроизводимости результаты нужно хранить в репозитории в нескольких
версиях; имя папки/файла должно содержать дату и время, прошлые версии не
перезаписываются.

## What Changes
- `ArchiveRunCli --runs-dir <dir>`: новый подкаталог
  `<UTC timestamp>` (`uuuu-MM-dd'T'HH-mm-ss'Z'`; при совпадении — `-2`, `-3`, …)
  на каждый прогон; прежний `--output-dir` сохраняется.
- В версии: три отчёта + `strategy-config.json` + `run-manifest.json`
  (`archive-run-manifest-v1`, sha256 входов, параметры, версии); raw-сырьё не
  дублируется (архив и манифест sha256 — в `data/archive/`).
- В репозиторий добавлены `data/runs/README.md` и две версии результатов
  (сессия 40 и повторный прогон из `data/archive/`).
- Вне среза: автоочистка/лимит хранения (`Q-0044` deferred), live, Gate M1,
  новые стратегии/рынки.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `strategy`: добавляется `REQ-STRATEGY-009` — версионируемое хранение
  результатов прогона (`--runs-dir`, дата/время в имени, манифест, без
  перезаписи версий).

## Impact
- Спецификации: `openspec/specs/strategy/spec.md` (дельта в этом change).
- Документы: `docs/adr/ADR-0033-versioned-run-results.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/questions.md` (`Q-0044`), сессия 42.
- Код: `validate/ArchiveRunCli.kt`, тест `ArchiveRunCliTest`.
- Данные: `data/runs/README.md`, `data/runs/2026-12-25T20-00-00Z/`,
  `data/runs/2026-12-25T21-00-00Z/`.

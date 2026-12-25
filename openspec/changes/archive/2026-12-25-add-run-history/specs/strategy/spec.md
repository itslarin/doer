# strategy Specification

## ADDED Requirements

### Requirement: REQ-STRATEGY-009 Версионируемое хранение результатов прогона
Нормативность: MUST.
`ArchiveRunCli` поддерживает `--runs-dir`: каждый прогон пишет результаты в
новый подкаталог с датой и временем UTC в имени (при совпадении — суффикс
`-2`, `-3`, …), не перезаписывая прошлые версии. В версии — отчёты,
`strategy-config.json` и `run-manifest.json`; raw-сырьё не дублируется.
Источник: `ADR-0033`, `ADR-0032`, `ADR-0031`, `REQ-STRATEGY-008`, `NFR-01`, `J-07`.

#### Scenario: Новая версия не перезаписывает прошлую
- **WHEN** CLI запущен дважды с `--runs-dir data/runs` и одинаковым `--generated-at`
- **THEN** созданы каталоги `2026-12-25T12-00-00Z` и `2026-12-25T12-00-00Z-2`
- **AND** файлы первой версии не изменены

#### Scenario: Состав версии и провенанс
- **WHEN** прогон завершён в режиме `--runs-dir`
- **THEN** в каталоге есть `replay-summary.json`, `validation-report.json`,
  `coverage-report.json`, `strategy-config.json`, `run-manifest.json`
- **AND** манифест `archive-run-manifest-v1` содержит сезоны, параметры, sha256
  входных файлов и список выходов
- **AND** `source/raw` в версии не дублируется

#### Scenario: Результаты хранятся в репозитории
- **WHEN** выполнены прогоны полного архива
- **THEN** версии лежат в `data/runs/<timestamp>/` и доступны для сравнения
- **AND** прошлые версии сохраняются при добавлении новых

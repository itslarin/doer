# strategy Specification

## MODIFIED Requirements

### Requirement: REQ-STRATEGY-008 Операционный прогон архива
Нормативность: MUST.
`ArchiveRunner`/`ArchiveRunCli` выполняют воспроизводимый paper-прогон одного
или нескольких сезонов с явным `strategy-config-v1`, пишут
`replay-summary.json`, `validation-report.json` (`validate-report-v1`),
`coverage-report.json` (`coverage-report-v1`) и сохраняют сырьё; БД не нужна,
Gate M1 и PIT-семантика не меняются.
Источник: `ADR-0031`, `ADR-0030`, `ADR-0024`, `REQ-STRATEGY-002`,
`REQ-STRATEGY-006`, `REQ-VALIDATE-001`, `J-07`, `ADR-0034`.

#### Scenario: Пакетный прогон нескольких сезонов
- **WHEN** CLI запущен с `--seasons 1920,2425` и подкаталогами `<archive-dir>/<season>/*.csv`
- **THEN** все файлы загружаются с сезоном своего подкаталога
- **AND** `ValidationReport.input.seasons` содержит оба сезона
- **AND** ставки и покрытие сохраняют атрибуцию сезона

#### Scenario: Полные артефакты прогона
- **WHEN** архивный прогон завершён с `runValidation=true`
- **THEN** в `--output-dir` записаны `replay-summary.json`,
  `validation-report.json` и `coverage-report.json`
- **AND** `validation-report.json` декодируется как `ValidationReport`
  контракта `validate-report-v1`
- **AND** сырьё сохранено в `source/` с sha256

#### Scenario: Детерминизм при повторном запуске
- **WHEN** два прогона выполнены с теми же CSV, конфигом, seed и числом реплик
- **THEN** `replay-summary.json`, `coverage-report.json` и
  `validation-report.json` (кроме системного `generated_at`) совпадают
- **AND** число ставок, P&L и вердикт Gate M1 совпадают

#### Scenario: Время генерации системное
- **WHEN** CLI запускается без параметра времени
- **THEN** `generated_at` отчётов/манифеста, `retrievedAt` и имя версии берутся
  из системного времени UTC, зафиксированного один раз на прогон
- **AND** передача устаревшего `--generated-at` завершается ошибкой
- **AND** ручной параметр времени отсутствует

#### Scenario: Индексация не меняет PIT-фичи
- **WHEN** фичи запрошены для матча на `asOf` при индексированном источнике
- **THEN** Elo/форма/отдых совпадают с пересчётом по завершённым матчам,
  известным к `asOf` и имеющим `kickoff < kickoff(current)`
- **AND** результаты текущего/будущих матчей и внешние фиды не используются

### Requirement: REQ-STRATEGY-009 Версионируемое хранение результатов прогона
Нормативность: MUST.
`ArchiveRunCli` поддерживает `--runs-dir`: каждый прогон пишет результаты в
новый подкаталог с датой и временем UTC в имени (при совпадении — суффикс
`-2`, `-3`, …), не перезаписывая прошлые версии. В версии — отчёты,
`strategy-config.json` и `run-manifest.json`; raw-сырьё не дублируется.
Источник: `ADR-0033`, `ADR-0032`, `ADR-0031`, `REQ-STRATEGY-008`, `NFR-01`, `J-07`, `ADR-0034`.

#### Scenario: Новая версия не перезаписывает прошлую
- **WHEN** CLI запущен дважды подряд с `--runs-dir data/runs`
- **THEN** созданы два уникальных каталога с системными датой и временем в имени
  (при совпадении секунды — второй с суффиксом `-2`)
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

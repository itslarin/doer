# strategy Specification

## ADDED Requirements

### Requirement: REQ-STRATEGY-008 Операционный прогон архива
Нормативность: MUST.
`ArchiveRunner`/`ArchiveRunCli` выполняют воспроизводимый paper-прогон одного
или нескольких сезонов с явным `strategy-config-v1`, пишут
`replay-summary.json`, `validation-report.json` (`validate-report-v1`),
`coverage-report.json` (`coverage-report-v1`) и сохраняют сырьё; БД не нужна,
Gate M1 и PIT-семантика не меняются.
Источник: `ADR-0031`, `ADR-0030`, `ADR-0024`, `REQ-STRATEGY-002`,
`REQ-STRATEGY-006`, `REQ-VALIDATE-001`, `J-07`.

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
- **WHEN** два прогона выполнены с теми же CSV, конфигом, `--generated-at`, seed
  и числом реплик
- **THEN** `replay-summary.json`, `validation-report.json` и
  `coverage-report.json` совпадают
- **AND** число ставок, P&L и вердикт Gate M1 совпадают

#### Scenario: Индексация не меняет PIT-фичи
- **WHEN** фичи запрошены для матча на `asOf` при индексированном источнике
- **THEN** Elo/форма/отдых совпадают с пересчётом по завершённым матчам,
  известным к `asOf` и имеющим `kickoff < kickoff(current)`
- **AND** результаты текущего/будущих матчей и внешние фиды не используются

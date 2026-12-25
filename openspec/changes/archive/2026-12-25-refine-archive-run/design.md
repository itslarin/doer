# Design: refine-archive-run

## Контекст

См. `proposal.md`, `docs/adr/ADR-0031-archive-batch-run.md`,
`docs/adr/ADR-0030-strategy-baseline-and-pit-features.md`, `specs/strategy/spec.md`.
`ArchiveRunCli` (`validate/ArchiveRunCli.kt`) читает `*.csv` из одного каталога,
назначает всем один `season`/`league` и пишет только `replay-summary.json`.
`ArchiveRunner` уже принимает `seasons: List<String>` и передаёт список в
`RunValidation`, но CLI передаёт `listOf(season)`. `ArchiveFeatureSource` на
каждый `features()` заново собирает все матчи и пересчитывает Elo/форму;
`InMemoryFeedStore` ищет фикстуру линейным проходом; `CatalogService` для exact
фильтрует отсортированный список всех событий на каждую строку; `InMemoryLedger`
сворачивает весь поток на каждый запрос. На 70 CSV / 27 997 матчах это
неприемлемо.

## Goals / Non-Goals

**Goals:**
- пакетный запуск `--seasons` с подкаталогами сезонов и прежний `--season`;
- полные артефакты: `replay-summary.json`, `validation-report.json`,
  `coverage-report.json`, `source/`;
- агрегированный базовый replay всех сезонов в `ArchiveRunResult`;
- линейная работа по числу матчей при сохранении точного результата PIT-фич и
  прочих контрактов.

**Non-Goals:**
- новые рынки/стратегии/сигналы, `CAP-INTAKE`, `CAP-DETECT`, live;
- персистентная БД для архивного store/ledger (in-memory достаточно для paper);
- изменение Gate M1, `validate-report-v1`, `strategy-config-v1`, порогов `Q-0043`;
- хранение полных CSV в репозитории.

## Decisions

### 1. CLI и входная раскладка (`validate/ArchiveRunCli.kt`)

Флаги:
- `--archive-dir <dir>` (обязателен), `--output-dir <dir>` (обязателен),
  `--strategy-config <file>` (обязателен), `--generated-at <ISO>` (обязателен);
- `--season <id>` — плоский режим: все `*.csv` в `archive-dir`, сезон `<id>`;
- `--seasons <a,b,...>` — пакетный режим: `<archive-dir>/<id>/*.csv` для каждого
  `<id>`; сезоны и файлы сортируются; сезоны уникальны; взаимоисключает
  `--season`; каталог сезона без CSV — ошибка;
- `--account-id`, `--genesis-at`, `--bankroll`, `--staking-fraction`,
  `--lookback-hours`, `--settlement-offset-hours`, `--policy-version`,
  `--constitution-version` — как раньше; опционально `--league`, `--report-id`,
  `--seed`, `--replicates`.

Каждому `ArchiveCsvFile`: `leagueCode = --league` (может быть null),
`season = сезон каталога/флага`, `url = "archive://$season/$fileName"`,
`retrievedAt = generatedAt`. Порядок файлов: по сезону, затем по имени. BOM в
начале файла `--strategy-config` снимается до `decode`.

### 2. Артефакты (`validate/ArchiveRunCli.kt`, `feed/CoverageReportJson.kt`)

- `replay-summary.json`: существующие поля + `"seasons": ["...", ...]`;
  значения из `ArchiveRunResult.replay` (агрегат всех сезонов).
- `validation-report.json`: `ValidationReportJson.encode(result.validation)`.
- `coverage-report.json`: `CoverageReportJson.encode(result.coverage)` —
  контракт `coverage-report-v1`:
  - `rows`: `league_code`, `season`, `market`, `bookmaker`, `snapshot`,
    `matches_total`, `matches_with_quote`, `share`, `clv_eligible_share`;
  - `season_clv`: `season`, `matches_total`, `matches_clv_eligible`,
    `clv_eligible_share`, `excluded_from_clv_share`;
  - `season_market_clv`: `season`, `market`, `matches_total`,
    `matches_clv_eligible`, `clv_eligible_share`, `excluded_from_clv_share`.
  Доли — decimal-строки; массивы сортируются канонически (см.
  `design/coverage-report.schema.json`).
- `source/` — `SourceFileStore` (как раньше).

### 3. Агрегация базового replay (`validate/ArchiveRunner.kt`)

`ArchiveRunResult.replay` — результат объединения replay-прогонов всех
уникальных сезонов запроса (в порядке `seasons`): ставки с атрибуцией
`season`/`league`, turnover/P&L/ROI/CLV skeleton; `producesEvidence = all`;
поведение как `RunValidation.mergeReports`. Одиночный сезон — без изменений.

### 4. Производительность с сохранением семантики

- `ArchiveFeatureSource`: ленивый хронологический индекс
  `IndexedResult(fixtureId, kickoff, event, outcome, availableAt = kickoff +
  offset)`; для каждого ключа горизонта (`Duration` между `asOf` и `kickoff`)
  хранится скользящее состояние (Elo, очереди формы, последние kickoff, курсор,
  число применённых). События применяются, пока
  `availableAt <= asOf` и `kickoff < kickoff(current)`; при запросе с меньшим
  `asOf`/`kickoff` состояние пересоздаётся с нуля. Математика Elo/формы/отдыха
  не меняется. При `settlementOffsetHours == null` сохраняется прежний
  пересчёт (legacy-ветка), чтобы не угадывать дефолт store.
- `InMemoryFeedStore`: при `save` инвалидируется кэш активного набора;
  строятся `Map<FixtureId, ResolvedFixture>` и `Map<season, List<...>>`;
  `kickoff`/`leagueCode`/`quotes`/`result` — по индексу; `fixtures(season,
  league)` фильтрует сезонный список.
- `CatalogRegistry`: `findEvent(leagueCode, date, homeTeamId, awayTeamId)` по
  нормализованному ключу; `CatalogService.exactMatches` использует его вместо
  полного списка (точное совпадение всё равно уникально по ключу).
- `InMemoryLedger`: кэш `LedgerState` на счёт, сбрасывается при `append`;
  `inAccountTransaction` использует кэшированное состояние и сбрасывает кэш
  после записи.

## Risks / Trade-offs

- Кэш скользящего состояния зависит от монотонности `asOf` по ключу горизонта;
  при немонотонных запросах выполняется пересоздание (корректность сохранена,
  возможна потеря производительности).
- `CoverageReportJson` — новый операционный контракт; схема лежит в change и
  проверяется тестом детерминизма/ключей.
- Полный прогон остаётся in-memory: 70 CSV × ~27 997 матчей требуют памяти под
  store/ledger, но БД не поднимается.

## Migration Plan

1. `ADR-0031`, change `refine-archive-run` (`proposal`, дельта `strategy`
   `REQ-STRATEGY-008`, `design`, `design/coverage-report.schema.json`, `tasks`);
   `openspec validate refine-archive-run --strict` зелёный.
2. Код: `CoverageReportJson`, индексы store/catalog/ledger, оптимизация
   `ArchiveFeatureSource`, CLI/`ArchiveRunner`, тесты.
3. `mvn verify`, `openspec validate --specs --strict` (после синхронизации),
   прогон на полном архиве (внешние CSV в temp-каталоге), отчёт в сессии 40.
4. Синхронизировать `REQ-STRATEGY-008` в `openspec/specs/strategy/spec.md`,
   обновить `STATE.md`/`04-capability-map`/сессию/коммит, архивировать change.

Откат: изменения локальны в `validate`/`feed`/`catalog`/`ledger`; прежний
`--season` остаётся, контракты `validate-report-v1`/`strategy-config-v1` не
меняются.

## Open Questions

- `Q-0043` — числовые параметры baseline остаются явными без дефолтов; полный
  прогон использует явный `strategy-config-v1` из сессии 40.
- `Q-0005`, `Q-0008`, `Q-0024`, `Q-0014`/`Q-0041` — вне среза; Gate M1 не
  меняется.

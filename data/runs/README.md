# Результаты архивных прогонов

Версионируемые результаты paper-прогонов `ArchiveRunCli` (`ADR-0030`,
`REQ-STRATEGY-009`). Каждая версия — отдельный каталог
`data/runs/<UTC timestamp>/`; имя содержит системные дату и время запуска в
формате `uuuu-MM-dd'T'HH-mm-ss'Z'` (`ADR-0030`; ручной `--generated-at` удалён).
При совпадении секунды добавляется суффикс `-2`, `-3`, …; прошлые версии не
перезаписываются.

## Состав версии

| Файл | Что это |
|---|---|
| `replay-summary.json` | сводка прогона (`seasons`, fixtures, strategy, bets, turnover, P&L, validation_status) |
| `validation-report.json` | полный отчёт `validate-report-v1` (`ValidationReportJson`) |
| `coverage-report.json` | отчёт покрытия `coverage-report-v1` (`CoverageReportJson`) |
| `strategy-config.json` | точная входная конфигурация `strategy-config-v1` (без BOM) |
| `run-manifest.json` | `archive-run-manifest-v2`: `strategy`, `staking_policy{name,version,params}`, параметры, сезоны, sha256 входов, выходы (в исторических v1-версиях — `staking_fraction`) |

Raw-сырьё в версию не копируется: архив и его sha256 лежат в `data/archive/`
(`sha256sums.txt`); манифест фиксирует sha256 каждого входного CSV.

## Версии в репозитории

- `2026-12-25T20-00-00Z/` — полный прогон сессии 40 (перенесён из temp; манифест
  содержит фактический temp-путь `archive_dir`, хеши входов совпадают с
  `data/archive/`).
- `2026-12-25T21-00-00Z/` — повторный полный прогон из `data/archive/` новым CLI
  (`--runs-dir data/runs`); метрики совпадают с версией `20-00-00Z`.
- `2026-12-25T19-29-53Z/` — полный прогон `fixed-flat-fraction` 1% от
  первоначального банкролла 300 000 (ставка 3 000): 5 741 ставка, turnover
  17 223 000, P&L −1 633 650, `REFUSED` (`CALIBRATION_FAILED`), `prob_ruin=0`,
  CVaR ≈ −0.81 (сессия 46).
- `2026-12-25T22-54-35Z/` — полный прогон `lower-fixed-flat-fraction` 1%:
  21 876 ставок, turnover 16 909 984.64, P&L −1 865 788.37, `REFUSED`
  (`CALIBRATION_FAILED`), `prob_ruin=1.0`, CVaR ≈ −1.0 (сессия 48).
- `2026-12-26T17-55-45Z/` — первый exploratory-прогон totals-стратегии
  `totals-poisson-ou25` версии `v-archive-2026-12-26-totals`
  (`window_matches=10`, `smoothing_matches=5`, `home_factor=1.10`,
  `min_edge=0.05`, `quote_bookmaker=MARKET_AVG`) с `flat-fraction 1.5%`:
  17 528 ставок, turnover 22 979 376.33, P&L −1 773 481.4776 (ROI −7.72%),
  `REFUSED` (`CLV_NOT_SIGNIFICANT`/`COVERAGE_INSUFFICIENT`: на тот момент не был
  подключён Pinnacle closing `OU_2_5`, `Q-0049`; `ROI_BELOW_THRESHOLD`;
  калибровка недоступна; `prob_ruin=1.0`, CVaR ≈ −1.0) — сессия 60, не Gate M1.
- `2026-12-27T00-06-49Z/` — перепрогон totals после маппинга `PC>2.5`/`PC<2.5`
  в Pinnacle closing (`feed-csv-v2`, `ADR-0021`, `Q-0049` closed), тот же
  конфиг/версия стратегии: 27 966 загружено, 31 в карантине (добавлены 3 `0/0`
  и 3 overround<1), 17 532 ставки, turnover 23 046 670.90, P&L −1 771 795.1095
  (ROI −7.69%), `REFUSED` (`CALIBRATION_FAILED` по всем 10 лигам: log-loss
  стратегии 0.704…0.740 против рынка 0.646…0.687; CLV теперь считается — 20
  записей отрицательные; `LEAK_SUSPECTED` по lookback; `prob_ruin=1.0`,
  CVaR ≈ −1.0) — сессия 61, exploratory, не Gate M1.

## Запуск с сохранением версии в репо

```powershell
java "-Dloader.main=com.example.doer.validate.ArchiveRunCli" `
  -cp target/doer-0.1.0-SNAPSHOT.jar `
  org.springframework.boot.loader.launch.PropertiesLauncher `
  --archive-dir data/archive `
  --runs-dir data/runs `
  --strategy-config strategy-config.json `
  --report-id "archive-full-next" `
  --seasons "1920,2021,2122,2223,2324,2425,2526" `
  --account-id "0190f5e0-0000-7000-8000-000000000001" `
  --genesis-at "2019-07-01T00:00:00Z" `
  --bankroll 300000 `
  --staking-policy flat-fraction --staking-version archive-v1 `
  --staking-param fraction_of_available=0.015 `
  --lookback-hours 72 --settlement-offset-hours 48 `
  --policy-version flat-archive-v1 --constitution-version minimal-v1 `
  --seed 0 --replicates 1000
```

`strategy-config.json` передаётся явно (`Q-0043`/`Q-0048`, без дефолтов в коде);
его копия сохраняется в версии. Стратегия выбирается по `descriptor.name`:
`baseline-elo-form` (1X2) или `totals-poisson-ou25` (`OU_2_5`, `ADR-0030`).
CSV-адаптер с `feed-csv-v2` маппит `PC>2.5`/`PC<2.5` в Pinnacle closing
`OU_2_5` (`ADR-0021`, `REQ-FEED-012`).
`StakingPolicy` задаётся по имени:
`--staking-policy <name>` (`flat-fraction` — доля текущего `available`;
`fixed-flat-fraction` — доля первоначального размера счёта `X`, `ADR-0027`;
`lower-fixed-flat-fraction`/`upper-fixed-flat-fraction` — min/max текущего
`available` и стартового размера, `ADR-0027`), `--staking-version <ver>` (по
умолчанию `archive`) и повторяемыми `--staking-param key=value` (`ADR-0030`, `ADR-0027`);
`--staking-fraction` удалён. Политика хранения/очистки старых версий пока не
ограничена (`Q-0044`, deferred): все версии сохраняются.

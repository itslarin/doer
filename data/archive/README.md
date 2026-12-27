# Архив данных (football-data.co.uk)

Полный архив для paper-прогонов `CAP-STRATEGY`/`CAP-VALIDATE` (`ADR-0032`).
Ранее архив считался внешними данными; с сессии 41 он хранится в репозитории.

## Источник и состав

- **Источник:** `https://www.football-data.co.uk/mmz4281/{season}/{league}.csv`
- **Лиги:** `E0, E1, E2, E3, SP1, I1, D1, F1, N1, P1` (10 лиг).
- **Сезоны:** `1920, 2021, 2122, 2223, 2324, 2425, 2526` (7 сезонов).
- **Объём:** 70 CSV-файлов, 13 261 070 байт, 27 972 загружаемых матча
  (25 строк уходят в карантин `LoadArchive`).
- **Раскладка:** `data/archive/<season>/<league>.csv`.
- **Точность:** `sha256sums.txt` (sha256 каждого файла, порядок по пути).
- **Pinnacle closing OU 2.5:** колонки `PC>2.5`/`PC<2.5` (заполнены в 25 689
  из 27 997 строк; 25/26 — 44,5%); маппятся `feed-csv-v2` в
  `PINNACLE/OU_2_5/CLOSING` (`ADR-0046`, `REQ-FEED-012`); 3 `0/0` и 3 строки
  с overround <1 уходят в карантин.

Сырьё считается неизменяемым (`NFR-01`): повторный прогон без сети использует эти
файлы; `SourceFileStore` пишет sha256/provenance в `source/` результата.

## Проверка целостности

```bash
cd data/archive
sha256sum -c sha256sums.txt
```

## Запуск прогона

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

`strategy-config.json` (`strategy-config-v1`) передаётся явно: стратегия
выбирается по `descriptor.name` — `baseline-elo-form` (`Q-0043`, `ADR-0030`) или
`totals-poisson-ou25` (`OU_2_5`, `Q-0048`, `ADR-0045`), без дефолтов в коде.
Один из прогонов сессии 40 (exploratory, не сертификат и не значения по
умолчанию): `quote_bookmaker=MARKET_AVG`, `min_edge=0.05`, Elo 1500/K20/home60,
форма 5/0.3, отдых 7/0.1, ничья 0.25. Пример totals-прогона сессии 60:
`window_matches=10`, `smoothing_matches=5`, `home_factor=1.10`,
`min_edge=0.05`, `quote_bookmaker=MARKET_AVG` (тоже exploratory, не значения по
умолчанию, не Gate M1; результат — `data/runs/2026-12-26T17-55-45Z/`).
Перепрогон сессии 61 после подключения `PC>2.5`/`PC<2.5` (Pinnacle closing OU,
`feed-csv-v2`) — `data/runs/2026-12-27T00-06-49Z/`: калибровка/CLV считаются,
но модель их проваливает (`CALIBRATION_FAILED`), `REFUSED`.

Артефакты прогона (`--runs-dir data/runs` создаёт версию с датой и временем в
имени; см. `data/runs/README.md`, `ADR-0033`): `replay-summary.json`,
`validation-report.json` (`validate-report-v1`), `coverage-report.json`
(`coverage-report-v1`), `strategy-config.json`, `run-manifest.json`. Сырьё в
версию не дублируется. Результаты прогона сессии 40 —
`docs/sessions/2026-12-25-40-full-archive-run.md` и
`data/runs/2026-12-25T20-00-00Z/`.

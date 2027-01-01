# Баскетбольные данные `MVP-0b`

## Содержимое

- `odds-api-io-2025-26/` — неизменённый снимок free/open-датасета
  **Odds-API.io Historical Closing Odds Sample 2025-26** (v1.1.0, CC BY 4.0):
  `events.csv`, `closing_odds.csv`, `coverage.csv`, `DATA_DICTIONARY.md`,
  `LICENSE.txt`, а также `README.md`, `ATTRIBUTION.md`, `sha256sums.txt`.
  Обязательная атрибуция: Closing odds data from Odds-API.io
  (https://odds-api.io/historical-odds-api), licensed under CC BY 4.0.
- `kaggle-nba-betting-2008-2026/` — неизменённый снимок Kaggle
  `cviaxmiwnptr/nba-betting-data-october-2007-to-june-2024` (v4, CC0: Public
  Domain, файл `nba_2008-2026.csv`, 24 440 матчей 2007-10-30…2026-06-13,
  сводные spread/total/moneyline; не per-book closing и не подключён к feed
  `MVP-0b`); provenance/атрибуция — в `ATTRIBUTION.md`/`provenance.json`.
- `nba-betting-github-v0.1.1/` — выгрузка данных из GitHub-релиза
  **NBA-Betting/NBA_Betting v0.1.1** (MIT, asset `nba_betting_database.zip`,
  SHA-256 `3ac78323…b37db`): CSV.gz всех таблиц SQLite, кроме производной
  `all_features_json` (~1,38 ГБ JSON, не помещается в git); `games` 59 053
  матча 1976-10-21…2026-11-01, `predictions` 45 710, `lines` 31,
  `team_nbastats_*` ~766 тыс. строк; только spread/исходы, без тоталов; не
  подключён к feed `MVP-0b`; provenance/атрибуция — в `ATTRIBUTION.md`/`provenance.json`.
- `runs/<UTC timestamp>/` — версии отчётов paper-прогонов `MVP-0b`
  (`basketball-validation-report.json`, `basketball-coverage-report.json`,
  конфигурация стратегии/конституции); сырьё в версии не дублируется.

## Ограничения среза (`ADR-0047`)

Только NBA, только полное время (FT): moneyline 2-way, point spread/handicap,
total; главные линии целые/`.5`. Без Pinnacle: CLV только исследовательский
консенсус ≥3 букмекеров на одной линии (`Q-0052`), не Gate M1; баскетбольный
`PolicyCertificate` не выдаётся, live-адаптеров в сборке пока нет (`ADR-0049`).
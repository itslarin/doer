# NBA-Betting/NBA_Betting — release v0.1.1 (Data Refresh, Oct 2026)

Данные из GitHub-релиза
[NBA-Betting/NBA_Betting v0.1.1](https://github.com/NBA-Betting/NBA_Betting/releases/tag/v0.1.1)
(asset `nba_betting_database.zip`, 262 803 558 Б, SHA-256
`3ac78323161088e103ac1087e7dad53cb14796c13bc15afa89ae2a5a3d3b37db`,
лицензия репозитория **MIT**; см. `ATTRIBUTION.md`/`provenance.json`).

## Что сохранено

Исходный SQLite-файл из релиза весит 1 644 437 504 Б (~1.57 ГиБ) — это
превышает лимит GitHub на файл (100 МБ) и раздувает репозиторий, поэтому в
репозиторий сохранены **CSV-выгрузки всех таблиц, кроме тяжёлой
`all_features_json`** (gzip, без изменения строк/значений; заголовок — колонки
таблицы; файлы `*.csv.gz`, детали — `tables.json` и `schema.sql`):

| Файл | Строк | Назначение |
|---|---:|---|
| `games.csv.gz` | 59 053 | расписание/счёт/исход (`1976-10-21`…`2026-11-01`), `open_line` (спред; 25 819 непустых), счёт заполнен в 59 048 |
| `lines.csv.gz` | 31 | текущие/открытые линии и цены (спред) на конец периода |
| `predictions.csv.gz` | 45 710 | исторические предсказания моделей (спред) |
| `team_nbastats_general_traditional.csv.gz` | 191 884 | статистика команд NBA.com |
| `team_nbastats_general_advanced.csv.gz` | 190 335 | продвинутая статистика команд |
| `team_nbastats_general_fourfactors.csv.gz` | 192 303 | four factors |
| `team_nbastats_general_opponent.csv.gz` | 191 437 | статистика соперников |
| `bets.csv.gz` | 0 | таблица ставок пуста в релизе |
| `betting_account.csv.gz` | 1 | баланс бумажного счёта из релиза |

**Не сохранена в git таблица `all_features_json`**: 37 844 строки,
~1,38 ГБ сырого JSON (сжатие gzip ~200 МБ); она является производной
feature-матрицей (рассчитывается из `games` + `team_nbastats_*`). Полный
исходный asset доступен по ссылке релиза выше; при необходимости его можно
скачать и извлечь `nba_betting.db` (SHA-256 БД:
`f58c70aabbd539da4b7a810f3bef6135089d9cb5ec0a15ed5dcb02dcb4e58a98`).
Модели `nba_betting_models.zip` (164 890 419 Б) не входят в запрос «данные» и не сохранены.

## Ограничения и отличие от Odds-API.io

- Это база проекта прогноза **point spread**: в `games`/`lines` есть
  `open_line` (спред), но нет тоталов и moneyline-колонок; в
  `all_features_json` также `open_line`. Для стратегии тотала баскетбольного
  среза она не заменяет `data/basketball/odds-api-io-2025-26/`.
- Датасет релиза — снимок на 2026-11-01 (данные до 2026-10-30/11-01), 59 053
  матча с 1976-10-21; в текущий feed-адаптер баскетбольного среза не подключён.
- Сжатые CSV детерминированы (gzip `mtime=0`, порядок строк — `rowid` исходной
  таблицы); контрольные суммы — в `sha256sums.txt`.

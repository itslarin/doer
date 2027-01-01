# Kaggle NBA Betting Data (October 2007 — June 2026)

Неизменённый снимок датасета Kaggle **NBA Betting Data | October 2007 to June 2026**
(`cviaxmiwnptr/nba-betting-data-october-2007-to-june-2024`, версия 4 на момент
скачивания; страница обновлена до июня 2026).

- Источник: https://www.kaggle.com/datasets/cviaxmiwnptr/nba-betting-data-october-2007-to-june-2024
- Файл: `nba_2008-2026.csv` (2 493 308 Б, 24 440 строк, сезоны 2008–2026,
  даты 2007-10-30…2026-06-13); SHA-256 — в `sha256sums.txt`.
- Лицензия по метаданным Kaggle: **CC0: Public Domain** (см. `ATTRIBUTION.md`
  и `provenance.json`); первоисточники котировок по описанию автора —
  Sportsbook Reviews Online (до 2023-01-16) и ESPN (с 2023-01-17), что
  зафиксировано в `provenance.json` для последующей проверки прав (ср. `Q-0046`).
- Колонки: `season, date, regular, playoffs, away, home, score_away, score_home,
  q1_away, q2_away, q3_away, q4_away, ot_away, q1_home, q2_home, q3_home,
  q4_home, ot_home, whos_favored, spread, total, moneyline_away,
  moneyline_home, h2_spread, h2_total, id_spread, id_total`.
  `total` заполнен во всех 24 440 строках, `spread` отсутствует в 3 строках,
  `moneyline_home/away` — в 4 630 строках (по описанию автора, в ESPN-периоде
  moneyline и 2H-линии отсутствуют).
- Важно: это не per-book closing-котировки Odds-API.io и не замена
  `data/basketball/odds-api-io-2025-26/`: здесь одна строка на матч (сводные
  линия/тотал/американские moneyline, положительный spread + `whos_favored`),
  без букмекеров и closing/open-разметки. В текущий feed-адаптер
  баскетбольного среза не подключён; хранится как сырьё для последующих исследований.

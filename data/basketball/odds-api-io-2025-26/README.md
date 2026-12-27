# Баскетбольный архив `MVP-0b`: Odds-API.io Historical Closing Odds Sample 2025-26

Неизменённый снимок free/open-датасета, выбранного в `Q-0050` (`ADR-0047`):
**Odds-API.io Historical Closing Odds Sample 2025-26**, версия **1.1.0**
(HuggingFace `odds-api-io/historical-closing-odds-sample`), лицензия **CC BY 4.0**.

**Обязательная атрибуция** (см. `ATTRIBUTION.md`): Closing odds data from
Odds-API.io (https://odds-api.io/historical-odds-api), licensed under CC BY 4.0.

## Состав

| Файл | Назначение |
|---|---|
| `events.csv` | события и финальный/regulation-счёт, OT, shootout, result |
| `closing_odds.csv` | closing-котировки по букмекерам и рынкам (`ML`/`Spread`/`Totals`) |
| `coverage.csv` | исходная таблица покрытия букмекеров датасета (справочно; отчёт строится из принятых строк) |
| `DATA_DICTIONARY.md` | описание колонок и правил датасета |
| `LICENSE.txt` | текст CC BY 4.0 |
| `ATTRIBUTION.md` | атрибуция Odds-API.io |
| `sha256sums.txt` | SHA-256 исходных файлов |

## Срез `MVP-0b` (`ADR-0047`)

- Только NBA: 963 события (2025-12-09…2026-06-14), 23 047 строк closing odds,
  10 букмекеров; строки Football/NHL в файле присутствуют, но адаптер их
  отфильтровывает.
- Только полное время (FT): moneyline 2-way, point spread/handicap, total;
  главные линии только целые/`.5`. H1/Q1–Q4 и четвертные линии отложены
  (`Q-0055`).
- Pinnacle отсутствует; исследовательский CLV считается по консенсусу ≥3
  букмекеров на одной линии (`Q-0052`), Gate M1 не ослабляется и для
  баскетбола на этом архиве недостижим.
- Адаптер (`CAP-BASKETBALL-FEED`): `parserVersion=basketball-odds-api-v1`,
  только `CLOSING` с `asOf=kickoff`, результат раскрывается не раньше
  `kickoff + settlement_offset_hours`.

Импорт выполнен в сессии 65 после открытия Gate 1 change-ом
`add-mvp0b-basketball`.

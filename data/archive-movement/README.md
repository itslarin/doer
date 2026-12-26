# Архив движения линий (Kaggle: 8 лиг + остальные 28 турниров)

Исследовательский снимок реальной истории изменения коэффициентов до стартового
свистка (`ADR-0038`, `ADR-0039`, сессии 49/50). Используется для проверки гипотез
о движении линий и как источник для будущей интеграции в PIT-слой (`Q-0045`);
в текущий `ArchiveRunCli`/CSV-адаптер (`data/archive/`) не входит и код не меняет.

Полный набор Kaggle v2 (36 турниров, 63 597 матчей) хранится в репозитории двумя
частями: срез 8 лиг в этом каталоге и остальные 28 турниров в `rest/`.

## Источник

- **Датасет:** `archangel0x01/football-odds-movements-2018-2026`, версия **2**.
- **Страница:** https://www.kaggle.com/datasets/archangel0x01/football-odds-movements-2018-2026
- **API-загрузка:** `https://www.kaggle.com/api/v1/datasets/download/archangel0x01/football-odds-movements-2018-2026?datasetVersionNumber=2`
- **Лицензия:** `MIT` — значение `licenseName` в метаданных Kaggle от автора
  датасета. Атрибуция: `archangel0x01`, Kaggle, версия 2. Первоисточник по
  описанию автора — публичные сайты сравнения коэффициентов (октябрь 2026);
  независимая проверка прав первоисточника не проводилась (`Q-0046`).
- **Дата снимка:** 2026-12-26. Оригинальные полные Parquet-файлы в репо не
  коммитятся как есть: `odds_ah.parquet` (112 229 665 Б ≈ 107,03 MiB) и
  `odds_1x2.parquet` (108 683 244 Б ≈ 103,65 MiB) выше лимита GitHub 100 MiB на
  файл. Поэтому полный набор пересобран zstd-3 и разделён на две части: срез
  8 лиг (этот каталог) и `rest/` (остальные 28 турниров); каждый файл обеих
  частей < 50 MiB. ZIP источника ~542 МБ, распакованные CSV+Parquet ~2,98 ГБ,
  оригинальные полные Parquet ~303 МБ.

В репозитории — **срез по 8 европейским лигам** (`comp_key`):
`ENG-PL`, `ENG-CH`, `ESP-LL`, `ITA-SA`, `GER-BL`, `FRA-L1`, `NED-ED`, `POR-LP`;
сезоны `2018-2019 … 2025-2026` (8 сезонов). Это все матчи полного набора с этими
`comp_key`.

## Состав и целостность

| Файл | Строк | Байт | sha256 |
|---|---:|---:|---|
| `matches.parquet` | 23 596 | 379 291 | `f51dec9de2fc9e409a4987ca390693d514d9984ed6d72f1bf7f1ce0f6c2f8a53` |
| `match_closing.parquet` | 94 352 | 2 324 796 | `5c0dbb8b95d4dabed5d780540c394600bd425905d3eb77fa5b4ea834adafeaea` |
| `odds_1x2.parquet` | 4 942 616 | 32 973 873 | `f120e644ea452b0902a46002a0a4086a63009aec80871ba4b68361d7da8b47fd` |
| `odds_ah.parquet` | 6 997 974 | 32 699 876 | `001624d1c9764475708b7b9a1533ed0cb0f1cf3499841f42b8fd4fd3db5d5741` |
| `odds_ou.parquet` | 4 407 712 | 21 361 471 | `2f95a5d62b6e6800a991609357cfcc8a3765305206f6ca90499131cc60bec593` |
| **Итого** | **16 348 302 тика** | **89 739 307** | `sha256sums.txt` |

Матчи (по `comp_key`): `ENG-CH` 4 456, `ITA-SA` 3 041, `ENG-PL` 3 040,
`ESP-LL` 3 040, `FRA-L1` 2 717, `POR-LP` 2 450, `GER-BL` 2 448, `NED-ED` 2 404.
Период `kickoff_utc`: `2018-08-03T19:00:00Z` … `2026-05-24T19:45:00Z`.

Проверка хешей:

```bash
cd data/archive-movement
sha256sum -c sha256sums.txt
```

## Проверки среза (2026-12-26)

- 23 596 уникальных `match_id`; все `match_id` из `odds_*` и `match_closing`
  разрешаются в `matches`, неразрешённых — 0.
- Ни одного тика после `kickoff_utc` (по всем трём `odds_*`), 0.
- Покрытие по матчам: `odds_1x2` — 23 589, `odds_ah` — 23 590, `odds_ou` —
  23 590, `match_closing` — 23 591 из 23 596 (у части матчей букмекер не давал
  котировку; по описанию автора).
- Букмекеры: Pinnacle, Singbet (Crown), SBOBET, Bet365. Строк по букмекерам:
  - `odds_1x2`: Pinnacle 2 242 865, SBOBET 1 305 272, Singbet 948 619, Bet365 445 860;
  - `odds_ah`: Singbet 2 207 992, Bet365 1 835 115, Pinnacle 1 682 730, SBOBET 1 272 137;
  - `odds_ou`: Pinnacle 1 385 533, Singbet 1 323 543, Bet365 1 110 209, SBOBET 588 427;
  - `match_closing`: Bet365 23 591, Singbet 23 588, SBOBET 23 587, Pinnacle 23 586.
- Значения `phase` (как в источнике): `odds_1x2` — `prematch`/`open`;
  `odds_ah` и `odds_ou` — `instant`/`early`. По описанию автора `phase` отделяет
  ранний рынок от основного; Bet365 представлен только в основном рынке.
- Для выборки из 3 матчей `ts_utc` и `seq` монотонно не убывают внутри
  `(match_id, bookmaker)` (полная проверка монотонности по всем группам не
  запускалась).

## Полный набор: `rest/` (остальные 28 турниров)

`rest/` — все матчи полного набора, чей `comp_key` не входит в 8 лиг среза:
`ARG-PD`, `AUS-AL`, `BRA-SA`, `CON-LIB`, `ENG-EFL`, `ENG-FAC`, `ESP-CDR`,
`GER-DFB`, `INT-FRL`, `ITA-CI`, `JPN-J1`, `JPN-J2`, `JPN-LC`, `KOR-K1`, `MEX-LMX`,
`SCO-PR`, `UEFA-CL`, `UEFA-ECL`, `UEFA-EL`, `UEFA-NL`, `USA-MLS`, `WCQ-AFC`,
`WCQ-CAF`, `WCQ-CONCACAF`, `WCQ-CONMEBOL`, `WCQ-OFC`, `WCQ-PO`, `WCQ-UEFA`.
40 001 матч, сезоны `2018` … `2026` (включая кубки, еврокубки, сборные и
неевропейские лиги), `kickoff_utc` c `2018-07-05T12:45:00Z` по
`2026-06-11T00:00:00Z`.

| Файл | Строк | Байт | MiB | sha256 |
|---|---:|---:|---:|---|
| `rest/matches.parquet` | 40 001 | 792 176 | 0,76 | `fc222d15bc09937d2ce24414d4c869328e165f408cbbed04c8b5dc2fcf378f4c` |
| `rest/match_closing.parquet` | 156 974 | 3 761 410 | 3,59 | `a40f5ac83c56f58a0bd1d39ae71a973b071f8672b213115d1366e4caf9d09992` |
| `rest/odds_1x2.parquet` | 6 664 962 | 44 236 936 | 42,19 | `4533e39bd5b441eb715d8a2b61ec2f28129783a8c38d6c0470320a6d88fa383d` |
| `rest/odds_ah.parquet` | 8 616 778 | 40 301 864 | 38,43 | `ee9416b94513a74138fc67de985c0547a3c8cd26db710f7c289cb029f5860f71` |
| `rest/odds_ou.parquet` | 5 400 161 | 26 279 806 | 25,06 | `d6fe9f85e99033435a80db1c2e71d5a57edf34a90259c3c993337b0e7ff9d309` |
| **Итого** | **20 681 901 тик** | **115 372 192** | **110,03** | `rest/sha256sums.txt` |

Проверка хешей `rest/`:

```bash
cd data/archive-movement/rest
sha256sum -c sha256sums.txt
```

Проверки `rest/` (2026-12-26): 40 001 уникальный `match_id`; 0 неразрешённых
`match_id`; 0 тиков после `kickoff_utc`; покрытие по матчам: `odds_1x2` — 39 503,
`odds_ah` — 39 507, `odds_ou` — 39 508, `match_closing` — 39 524 из 40 001.
Букмекеры и `phase` — те же 4 букмекера и значения, что в срезе.

**Срез + `rest/` = полный набор.** `match_id` частей не пересекаются (0 общих);
суммы строк по всем 5 таблицам совпадают с полным датасетом: `matches` 63 597,
`match_closing` 251 326, `odds_1x2` 11 607 578, `odds_ah` 15 614 752,
`odds_ou` 9 807 873. В репозитории обе части занимают 205 111 499 Б
(≈195,6 MiB; срез 89 739 307 Б + `rest/` 115 372 192 Б); оригинальные полные
Parquet-файлы — 303 508 007 Б.

## Схема таблиц

Все таблицы соединяются по `match_id`; время — ISO 8601 UTC (`ts_utc`,
`kickoff_utc`, `close_*_ts`), гранулярность минуты, `seq` упорядочивает
обновления внутри одной минуты.

- `matches`: `match_id`, `kickoff_utc`, `league_name`, `home_team`, `away_team`,
  `ft_home`, `ft_away`, `ht_home`, `ht_away`, `label_book`, `ah_close_line`,
  `ah_home_result`, `ah_away_result`, `ou_close_line`, `ou_over_result`,
  `ou_under_result`, `comp_key`, `season`, `stage`, `home_team_id`,
  `away_team_id`, `aet_home`, `aet_away`, `pen_home`, `pen_away`, `neutral`.
- `match_closing`: `match_id`, `bookmaker`, `open_1x2_home`, `open_1x2_draw`,
  `open_1x2_away`, `close_1x2_home`, `close_1x2_draw`, `close_1x2_away`,
  `open_ah_line`, `open_ah_home`, `open_ah_away`, `close_ah_ts`,
  `close_ah_line`, `close_ah_home`, `close_ah_away`, `ah_home_result`,
  `ah_away_result`, `open_ou_line`, `open_ou_over`, `open_ou_under`,
  `close_ou_ts`, `close_ou_line`, `close_ou_over`, `close_ou_under`,
  `ou_over_result`, `ou_under_result`.
- `odds_1x2`: `match_id`, `bookmaker`, `ts_utc`, `seq`, `home`, `draw`, `away`,
  `phase`.
- `odds_ah`: `match_id`, `bookmaker`, `ts_utc`, `seq`, `line`, `home_odds`,
  `away_odds`, `phase`, `suspended`, `home_result`, `away_result`.
- `odds_ou`: `match_id`, `bookmaker`, `ts_utc`, `seq`, `line`, `over_odds`,
  `under_odds`, `phase`, `suspended`, `over_result`, `under_result`.

`line` в `odds_ah` задаётся с точки зрения хозяев (`−0.75` — хозяева отдают
три четверти гола); четвертные значения `.25`/`.75` сохранены. `*_result` —
разметка расчёта линии (`Win`, `Win Half`, `Push`, `Lose Half`, `Lose` в
`odds_ah`/`odds_ou`; для `match_closing` — те же метки для гандикапа и тотала).
По описанию автора, расчёт — по счёту за 90 минут плюс добавленное время;
доп. время/пенальти в отдельных колонках. Тим-неймы могут быть нестабильны
между сезонами — для сквозной идентичности использовать `home_team_id`/
`away_team_id`.

## Провенанс и ограничения

- `provenance.json` — снимок метаданных: URL, версия 2, лицензия MIT, дата
  снимка, фильтры среза и `rest/`, хеши и размеры исходных полных Parquet-файлов
  и файлов обеих частей, результаты проверок, сверка «срез + rest = полный набор».
- `build_slice.py` — скрипт пересборки из распакованного полного набора
  (нужен `pyarrow`):
  ```bash
  # срез 8 лиг (результат побайтно совпадает с файлами в этом каталоге)
  python data/archive-movement/build_slice.py --source-dir <распакованный-набор> --out-dir data/archive-movement
  # остальные 28 турниров (результат побайтно совпадает с файлами в rest/)
  python data/archive-movement/build_slice.py --source-dir <распакованный-набор> --out-dir data/archive-movement/rest --complement
  ```
  Без `--complement` фильтрует все 5 таблиц по 8 `comp_key`; с `--complement` —
  по всем остальным `comp_key`. Пишет zstd Parquet и `sha256sums.txt`; при
  исходном наборе версии 2 результат побайтно совпадает с файлами репозитория
  (проверено 2026-12-26 для обеих частей: sha256 совпали для всех 10 файлов).
- Полный набор хранится в репозитории как срез + `rest/`; оригинальные полные
  Parquet-файлы можно скачать при необходимости:
  `curl.exe -L -o kaggle-football-odds-movements-v2.zip "https://www.kaggle.com/api/v1/datasets/download/archangel0x01/football-odds-movements-2018-2026?datasetVersionNumber=2"`
  (ZIP ~542 МБ сжатия, ~2,98 ГБ распакованного CSV+Parquet; брать Parquet-файлы).
- Ограничения: только завершённые матчи 2018–2026; только предматчевые обновления
  (без live/in-play); в исходном наборе «несколько сотен» странных цен (например
  `1.0` или односторонние устаревшие) не очищались автором — фильтровать при
  анализе; разметка `phase`/`suspended` не документирована отдельным словарём;
  права первоисточника требуют отдельной проверки перед live/продуктовым
  использованием (`Q-0046`). Срез 8 лиг — основная европейская выборка; `rest/` —
  28 остальных турниров полного набора.

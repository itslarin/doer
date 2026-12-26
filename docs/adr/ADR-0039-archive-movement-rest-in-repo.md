---
id: ADR-0039
status: accepted
maturity: L2-specified
updated: 2026-12-26
sources: [ADR-0038, NFR-01, RES-01, sessions/2026-12-26-49-archive-movement-in-repo, sessions/2026-12-26-50-archive-movement-rest-in-repo]
open_questions: [Q-0046]
---
# ADR-0039: Полный архив движения линий в репозитории — срез + `rest/`

## Контекст
`ADR-0038` сохранил в `data/archive-movement/` только срез 8 европейских лиг
(23 596 матчей, 89 739 307 Б). Пользователь в сессии 50 попросил сохранить в
репозитории остальные данные Kaggle-набора
`archangel0x01/football-odds-movements-2018-2026` v2 и спросил, не превышают ли
файлы лимит GitHub 100 MiB. Проверка исходных полных Parquet-файлов:
`matches.parquet` 1 563 842 Б, `match_closing.parquet` 7 906 900 Б,
`odds_ou.parquet` 73 124 356 Б (69,74 MiB), `odds_1x2.parquet` 108 683 244 Б
(103,65 MiB) и `odds_ah.parquet` 112 229 665 Б (107,03 MiB) — два последних
выше жёсткого лимита GitHub 100 MiB на файл. Пересборка остальных 28 турниров
(все `comp_key` вне среза 8 лиг) из распакованного полного набора в zstd-3
Parquet даёт 5 файлов 0,76 / 3,59 / 42,19 / 38,43 / 25,06 MiB (итого 110,03 MiB,
115 372 192 Б) — каждый файл < 50 MiB.

## Решение
1. **Полный набор хранится в репозитории двумя частями:** срез 8 лиг в
   `data/archive-movement/` (`ADR-0038`, без изменений файлов) и остальные
   28 турниров в `data/archive-movement/rest/` — 5 zstd-Parquet-файлов
   (`matches`, `match_closing`, `odds_1x2`, `odds_ah`, `odds_ou`), 40 001 матч,
   20 681 901 тик, 115 372 192 Б. Все файлы обеих частей < 50 MiB; лимит
   GitHub 100 MiB не затрагивается.
2. **Фильтр `rest/`:** все матчи с `comp_key` ∉ 8 лиг среза (28 турниров:
   `ARG-PD`, `AUS-AL`, `BRA-SA`, `CON-LIB`, `ENG-EFL`, `ENG-FAC`, `ESP-CDR`,
   `GER-DFB`, `INT-FRL`, `ITA-CI`, `JPN-J1`, `JPN-J2`, `JPN-LC`, `KOR-K1`,
   `MEX-LMX`, `SCO-PR`, `UEFA-CL`, `UEFA-ECL`, `UEFA-EL`, `UEFA-NL`, `USA-MLS`,
   `WCQ-AFC`, `WCQ-CAF`, `WCQ-CONCACAF`, `WCQ-CONMEBOL`, `WCQ-OFC`, `WCQ-PO`,
   `WCQ-UEFA`). Сезоны `2018`…`2026`, `kickoff_utc` 2018-07-05…2026-06-11.
3. **Срез + `rest/` = полный набор.** `match_id` частей не пересекаются
   (пересечение 0); суммы строк по всем 5 таблицам совпадают с полным
   датасетом: `matches` 63 597, `match_closing` 251 326, `odds_1x2` 11 607 578,
   `odds_ah` 15 614 752, `odds_ou` 9 807 873. В репозитории 205 111 499 Б
   Parquet (срез 89 739 307 + `rest/` 115 372 192); оригинальные полные
   Parquet-файлы (303 508 007 Б) как есть не коммитятся из-за лимита 100 MiB.
4. **Воспроизводимость.** `data/archive-movement/build_slice.py` дополнен флагом
   `--complement` (поведение по умолчанию для среза не изменено):
   `--complement --out-dir data/archive-movement/rest` пересобирает `rest/`
   побайтно из распакованного полного набора v2 (sha256 всех 5 файлов
   совпали). `rest/sha256sums.txt` — хеши файлов `rest/`; `provenance.json`
   дополнен блоками `rest` и `validation.rest` / `validation.union_with_slice`.
   `README.md` описывает обе части, их состав, проверки и ограничения.
5. **Проверки `rest/`:** 40 001 уникальный `match_id`; 0 неразрешённых
   `match_id`; 0 тиков после `kickoff_utc`; покрытие по матчам: `odds_1x2` 39 503,
   `odds_ah` 39 507, `odds_ou` 39 508, `match_closing` 39 524 из 40 001.
6. **Границы не меняются.** Это исследовательское сырьё; `ArchiveRunCli`,
   CSV-адаптер, PIT-слой, `data/archive/`, `data/runs/`, Gate M1, live и
   `openspec/` не затрагиваются. `Q-0045` закрыт `ADR-0041` (порт
   `MarketLinePort` + `ParquetMarketLineAdapter`); `Q-0046` (права
   первоисточника) остаётся deferred.
7. **Изменение `ADR-0038`.** Пункт 2 `ADR-0038` в части «полный набор не хранится»
   и ограничение README «только 8 из 36 турниров» заменены настоящим решением;
   остальные положения `ADR-0038` (снимок, provenance, границы, альтернативы
   для среза) сохраняются. `ADR-0038` не переписывается, дополняется ссылкой.

## Рассмотренные альтернативы
- **Оригинальные полные Parquet-файлы как есть + Git LFS (~303 МБ).** Отвергнут:
  два файла > 100 MiB не проходят жёсткий лимит GitHub без LFS; LFS требует
  отдельной настройки клонов и хранит бинарники вне обычного git-дерева, при
  этом репозиторий получает ~303 МБ вместо 205 МБ в пересобранных частях.
- **Разбить оригинальные полные Parquet на шарды < 100 MiB (по row groups).**
  Отвергнут: сложнее воспроизводимо пересобрать и проверять, те же ~303 МБ,
  дублирует уже существующий срез; zstd-пересборка обеих частей даёт меньший
  объём и побайтное совпадение скриптом.
- **Оставить только срез 8 лиг (статус-кво `ADR-0038`).** Отвергнут запросом
  пользователя: полный набор теперь доступен офлайн в репозитории без
  превышения лимита на файл.

## Где реализовано/обеспечено
- Данные `rest/`: `data/archive-movement/rest/matches.parquet` (40 001 строк,
  792 176 Б, sha256 `fc222d15bc09937d2ce24414d4c869328e165f408cbbed04c8b5dc2fcf378f4c`),
  `rest/match_closing.parquet` (156 974; 3 761 410 Б; `a40f5ac83c56f58a0bd1d39ae71a973b071f8672b213115d1366e4caf9d09992`),
  `rest/odds_1x2.parquet` (6 664 962; 44 236 936 Б; `4533e39bd5b441eb715d8a2b61ec2f28129783a8c38d6c0470320a6d88fa383d`),
  `rest/odds_ah.parquet` (8 616 778; 40 301 864 Б; `ee9416b94513a74138fc67de985c0547a3c8cd26db710f7c289cb029f5860f71`),
  `rest/odds_ou.parquet` (5 400 161; 26 279 806 Б; `d6fe9f85e99033435a80db1c2e71d5a57edf34a90259c3c993337b0e7ff9d309`).
- Проверка целостности `rest/`: `data/archive-movement/rest/sha256sums.txt`
  (`cd data/archive-movement/rest && sha256sum -c sha256sums.txt` — 5/5 OK).
- Пересборка: `data/archive-movement/build_slice.py --complement` (требует
  `pyarrow`; проверено побайтным совпадением sha256 5 файлов `rest/`).
- Провенанс/документация: `data/archive-movement/provenance.json` (блоки `rest`,
  `validation.rest`, `validation.union_with_slice`),
  `data/archive-movement/README.md` (раздел «Полный набор: `rest/`»).
- Документы: `docs/adr/ADR-0038-archive-movement-in-repo.md` (ссылка на
  настоящее дополнение), `docs/sessions/2026-12-26-50-archive-movement-rest-in-repo.md`,
  `docs/STATE.md`, `docs/04-capability-map.md`, `docs/questions.md`.
- `Q-0045` закрыт `ADR-0041` (сессия 56): `MarketLinePort` и
  `ParquetMarketLineAdapter` читают обе части архива (`data/archive-movement/` +
  `rest/`) без изменения файлов и без нового хранилища.
- Код приложения, `pom.xml`, `openspec/`, `data/archive/`, `data/runs/` не
  менялись.

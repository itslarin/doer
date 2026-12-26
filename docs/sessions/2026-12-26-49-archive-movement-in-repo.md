---
id: SESSION-2026-12-26-49
status: reviewed
maturity: L2-specified
updated: 2026-12-26
sources: [STATE, ADR-0038, ADR-0032, NFR-01, RES-01, sessions/2026-12-26-48-lower-fixed-flat-1pct-run]
---

# 2026-12-26 · 49 — архив движения линий в репозитории

**Цель сессии:** найти внешний архив с историей движения линий и сохранить в
репозиторий пригодный для paper-исследований срез.
**Exit:** `data/archive-movement/` (5 Parquet, `README.md`, `provenance.json`,
`sha256sums.txt`, `build_slice.py`); `ADR-0038`; `Q-0045`/`Q-0046`;
`STATE.md`/`04-capability-map.md`/`questions.md`/сессия/коммит обновлены.

## Решили

- **Источник.** Kaggle `archangel0x01/football-odds-movements-2018-2026`,
  версия 2 (обновлён 2026-10-07; лицензия по метаданным Kaggle — `MIT`):
  63 597 завершённых матчей, июль 2018 — июнь 2026, 36 турниров, 4 букмекера
  (Pinnacle, Singbet, SBOBET, Bet365), 3 рынка (1X2, азиатский гандикап, тотал),
  ~37 млн timestamped-обновлений до стартового свистка; 5 таблиц в CSV/Parquet.
  Прежние exploratory-проверки на `data/archive/` опирались на открытие/закрытие
  и closing-снимок без промежуточных тиков; новый архив даёт реальную историю
  изменений котировок.
- **Выбор объёма (пользователь, вопрос сессии).** Из трёх вариантов выбран срез
  8 европейских лиг 2018–2026 (~90 МБ) в репозитории; отклонены: полный набор
  (ZIP ~542 МБ, распакованно ~2,98 ГБ, `odds_ah.parquet` 112 МБ > лимита GitHub
  100 МБ), компактный топ-5 2024–2026 (~23 МБ; меньше лиг/сезонов), только
  README+скрипт без данных (нет офлайн-воспроизводимости).
- **Срез.** `data/archive-movement/`: 5 zstd-Parquet, 89 739 307 байт, 23 596
  матчей (`ENG-PL`, `ENG-CH`, `ESP-LL`, `ITA-SA`, `GER-BL`, `FRA-L1`, `NED-ED`,
  `POR-LP`; сезоны 2018-2019…2025-2026), 16 348 302 обновления котировок
  (`odds_1x2` 4 942 616, `odds_ah` 6 997 974, `odds_ou` 4 407 712),
  `match_closing` 94 352 строки. Период `kickoff_utc` 2018-08-03 … 2026-05-24.
- **Проверки.** 0 неразрешённых `match_id`, 0 тиков после `kickoff_utc`;
  покрытие по матчам: 1X2 — 23 589, AH — 23 590, OU — 23 590, closing — 23 591
  из 23 596; `phase` как в источнике (`prematch`/`open` для 1X2,
  `instant`/`early` для AH/OU).
- **Воспроизводимость.** `build_slice.py` из распакованного полного набора
  версии 2 собрал срез побайтно (sha256 всех 5 файлов совпали с
  закоммиченными); `provenance.json` фиксирует метаданные, фильтр, хеши
  исходных полных Parquet и файлов среза; `sha256sums.txt` — хеши 5 файлов.
- **Границы.** Архив исследовательский; `ArchiveRunCli`, CSV-адаптер, PIT-слой,
  `data/archive/`, `data/runs/`, Gate M1 и live не меняются. Интеграция в
  PIT-контракт — `Q-0045`; права первоисточника — `Q-0046` (deferred, live).
- **Документы.** `ADR-0038`, `data/archive-movement/README.md`,
  `STATE.md`/`04-capability-map.md`/`questions.md`/сессия/коммит.

## Отложили

- Адаптация Parquet-архива к `CAP-FEED`/`CAP-STRATEGY`/`CAP-VALIDATE` — отдельный
  change после выбора следующего среза (`Q-0045`).
- Проверка прав первоисточника для live/продуктового использования (`Q-0046`).

## Следующий шаг

Сессия 50: выбрать следующий срез/шаг и Gate 1 (кандидаты: проверка гипотез
движения линий на `data/archive-movement/` как exploratory; итерация
baseline/калибровки `Q-0043`; `CAP-INTAKE` после `Q-0007`/`Q-0019`/`Q-0004`;
`CAP-DETECT`; прогон `upper-fixed-flat-fraction`; решение — в сессии выбора).

## Проверки

- Файлы среза: sha256 пересчитаны; `sha256sums.txt` совпадает с файлами.
- `build_slice.py --source-dir <full-v2-parquet> --out-dir <temp>`: sha256
  `f51dec9d…` (`matches`), `5c0dbb8b…` (`match_closing`), `f120e644…` (`odds_1x2`),
  `001624d1…` (`odds_ah`), `2f95a5d6…` (`odds_ou`) — совпали с
  `data/archive-movement/sha256sums.txt`.
- Проверка разрешимости `match_id` и `ts_utc > kickoff_utc` по всем строкам
  трёх `odds_*` в срезе: 0 и 0.
- Код/`pom.xml`/`openspec/` не менялись: `mvn verify` (274 unit + 15 IT,
  0 failures/errors) и `openspec validate --specs --strict` (10 passed)
  переиспользуются из сессии 48.

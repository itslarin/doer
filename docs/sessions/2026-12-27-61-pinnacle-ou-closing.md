---
id: SESSION-2026-12-27-61
status: reviewed
maturity: L3-implementable
updated: 2026-12-27
sources: [STATE, ADR-0046, ADR-0045, Q-0049, REQ-FEED-001, REQ-FEED-002, REQ-FEED-006, REQ-FEED-007, REQ-FEED-012, sessions/2026-12-26-60-add-totals-poisson-strategy]
open_questions: [Q-0046]
---

# 2026-12-27 · 61 — Pinnacle closing OU 2.5 из CSV-архива

**Цель сессии:** найти/подключить источник Pinnacle closing для `OU_2_5`
(`Q-0049`), перепроверить totals-прогон и не менять Gate M1.
**Exit:** маппинг `PC>2.5`/`PC<2.5` в `CAP-FEED`, `feed-csv-v2`, тесты,
перепрогон totals в `data/runs/`, `ADR-0046`, `REQ-FEED-012`, change
архивирован; `mvn clean verify` и `openspec validate --specs --strict`
зелёные; документы/сессия/коммит.

## Решили

- **Источник.** Во всех 70 CSV `data/archive/` есть `PC>2.5`/`PC<2.5` —
  Pinnacle closing over/under 2.5 (подтверждено `football-data.co.uk/notes.txt`
  и внешними справочниками). Покрытие: 25 689/27 997 (91,8%); 25 683 с
  коэффициентами >1 и overround 1.0–1.25; 3 `0/0`, 3 overround <1; 25/26 —
  1 789/4 020 (44,5%); сопоставимо с Pinnacle closing 1X2 (25 760; 44,7% в
  25/26). Внешний платный источник не нужен.
- **Маппинг.** `ColumnMapping` добавляет для `AVG_2019_PLUS` опциональную
  группу `PINNACLE / OU_2_5 / CLOSING` (`OVER → PC>2.5`, `UNDER → PC<2.5`);
  `CsvFeedAdapter` даёт `asOf=kickoff`, `asOfKnown=true`, `clvEligible=true`
  при полном наборе Pinnacle closing рынка. Пустая пара пропускается;
  неполная/невалидная — карантин (`MISSING_SELECTION`/`ODDS_OUT_OF_RANGE`/
  `OVERROUND_IMPLAUSIBLE`).
- **Схема и парсер.** `SchemaVariants` отклоняет частичный набор
  `PC>2.5`/`PC<2.5` как неполный Pinnacle closing OU 2.5;
  `FeedProperties.parserVersion` — `feed-csv-v2` (`REQ-FEED-001`).
- **Перепрогон totals** (тот же явный конфиг: `totals-poisson-ou25`
  `v-archive-2026-12-26-totals`, `window_matches=10`, `smoothing_matches=5`,
  `home_factor=1.10`, `min_edge=0.05`, `MARKET_AVG`, `flat-fraction 1.5%`,
  `lookback=72`, `offset=48`, `seed=0`, `replicates=1000`) —
  `data/runs/2026-12-27T00-06-49Z/`:
  - 27 966 загружено, 31 в карантине (25 + 6 новых: 3 `0/0` + 3 overround<1);
  - 17 532 ставки, turnover 23 046 670.90, P&L −1 771 795.1095
    (ROI −7.69%);
  - **калибровка теперь считается** по всем 10 лигам и провалена: log-loss
    стратегии 0.7041…0.7402 против рынка 0.6464…0.6868 (n 1 106…2 277) →
    `CALIBRATION_FAILED`, ранний стоп Gate M1 (`REFUSED`);
  - **CLV теперь считается** (20 записей по 10 лигам, Shin/proportional), все
    отрицательные: Shin −0.0619…−0.0482, proportional −0.0584…−0.0476;
    `coverage_limited=true`; ROI CLV-покрытой выборки отрицателен;
  - покрытие OU по сезонам 99,5–99,9% (1920 99,89%, 2021 99,63%, 2122 99,90%,
    2223 99,63%, 2324 99,50%, 2425 99,60%), 25/26 — 44,50%, все `limited`;
  - чувствительность: lookback 24/48/72/120 помечен `LEAK_SUSPECTED`
    (на 120 ставок нет), offset 24/48/72/120 — без `LEAK_SUSPECTED`;
  - sizing `prob_ruin=1.0`, `max_required_stake=8036.62`,
    `cvar=-0.9999978102`; stress ROI=0 `prob_ruin=0`, ROI=−2% `prob_ruin=0`,
    CVaR ≈ −1.0.
  - **Q-0049 закрыт:** эталон найден и подключён; проблема теперь не в данных
    CLV, а в отсутствии калибровки/края у модели; Gate M1 не ослаблен.

## Проверки

- `CsvFeedAdapterTest` (+2): маппинг `PC>2.5`/`PC<2.5` → Pinnacle closing OU
  (`asOf=kickoff`, `asOfKnown=true`, `clvEligible=true`), пустая пара
  пропускается, неполная/невалидная пара в карантин.
- `SchemaUnknownTest` (+1): частичные `PC`-колонки отклоняются.
- `CoverageReportTest` (+1): `OU_2_5` `clvEligibleShare` и `seasonMarketClv`;
  `FeedModuleTest`: `parserVersion=feed-csv-v2`.
- `ArchiveRunnerTest`: totals-ставка получает `closingMarketOdds`, CLV-строки
  и доступную калибровку.
- `mvn clean verify` — **388 unit + 15 IT, 0 failures/errors** (4 новых теста).
- `openspec validate add-pinnacle-ou-closing --strict` — valid до архивации;
  `openspec validate --specs --strict` — 10 passed, 0 failed; активных change
  нет.
- Полный прогон: `data/runs/2026-12-27T00-06-49Z/` (5 артефактов); сверка
  «документ ↔ репозиторий» — пути/классы/схемы существуют, `Q-0049` закрыт.

## Отложили

- `Q-0046` (права Kaggle-архива, live/продуктовое использование);
  `Q-0043`/`Q-0048` (числовые параметры стратегий — deferred, без дефолтов);
  `Q-0005`/`Q-0008`/`Q-0024`/`Q-0025` (live/экономика/покрытие); маппинг
  `data/archive-movement/` в `CAP-CATALOG`; улучшение totals-модели —
  только новой версией/гипотезой с пре-регистрацией, не подгонкой после
  результата; `CAP-INTAKE`/`CAP-DETECT`/композиция/экспрессы/live.

## Следующий шаг

Сессия 62: выбрать срез — (а) новая версия totals-модели/фич или отдельная
гипотеза с пре-регистрацией (текущая модель провалила калибровку и CLV) либо
(б) маппинг `data/archive-movement` → `CAP-CATALOG`; Gate M1 не пройден,
режим AL-1 paper, live-адаптеров нет (`ADR-0013`).

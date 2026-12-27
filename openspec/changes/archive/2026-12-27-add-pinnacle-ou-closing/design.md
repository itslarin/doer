# Design: add-pinnacle-ou-closing

## Контекст
См. `proposal.md`, `ADR-0046` и `specs/feed/spec.md`. `data/archive/`
(football-data.co.uk, 10 лиг × 7 сезонов) содержит `PC>2.5`/`PC<2.5` —
Pinnacle closing over/under 2.5. Текущий `CsvFeedAdapter` маппит только
`AvgC>2.5`/`AvgC<2.5` (`MARKET_AVG`) и `PSCH/PSCD/PSCA` (`PINNACLE` X1X2);
поэтому `OU_2_5` не получает `clvEligible`, а `ReplayRunner`/калибровка не
видят `closingMarketOdds`. В `Q-0049` зафиксировано отсутствие эталона.

Фактическое покрытие `PC>2.5`/`PC<2.5` в `data/archive/` (2026-12-27):
25 689 из 27 997 строк (91,8%) с обеими непустыми колонками; 25 683 с
коэффициентами >1 и overround 1.0–1.25; 3 строки `0/0`, 3 строки с
overround <1; 25/26 — 1 789 из 4 020 (44,5%). Покрытие сопоставимо с
Pinnacle closing 1X2 (25 760; 25/26 — 44,7%).

## Goals / Non-Goals
**Goals:**
- Нормализовать `PC>2.5`/`PC<2.5` в `PINNACLE / OU_2_5 / CLOSING` в рамках
  существующего `CsvFeedAdapter`, без изменения `Market`/`Selection`.
- Помечать `OU_2_5` как `clvEligible` только при полном наборе Pinnacle
  closing для рынка; отсутствие пары не ломает строку.
- Поднять `parserVersion` до `feed-csv-v2` и перепроверить totals-прогон.

**Non-Goals:**
- Внешние платные источники, маппинг `match_closing.parquet`/`data/archive-movement`
  в `CAP-CATALOG`, live-поток, ослабление Gate M1, изменение стратегий.

## Decisions

### 1. Маппинг CSV (`ColumnMapping`)
В `AVG_2019_PLUS`, если в заголовке есть обе колонки `PC>2.5` и `PC<2.5`,
добавляется:
```kotlin
QuoteColumns(
    bookmakerId = BookmakerId("PINNACLE"),
    market = Market.OU_2_5,
    snapshot = Snapshot.CLOSING,
    selections = mapOf(
        Selection.OVER to "PC>2.5",
        Selection.UNDER to "PC<2.5",
    ),
    required = false,
)
```
Время снимка и признаки задаются существующей логикой `CsvFeedAdapter`:
`CLOSING` → `asOf = kickoff`, `asOfKnown = true`,
`lookbackHoursApplied = null`. `clvEligibleMarkets` уже вычисляется по
`bookmaker == PINNACLE && snapshot == CLOSING && keys == market.selections`;
после маппинга `OU_2_5` попадает в набор при наличии полной пары. Как и для
X1X2, признак `clvEligible` выставляется котировкам этого рынка строки;
`MARKET_AVG` OU при этом остаётся доступным для стратегии/ROI.

### 2. Опциональность и карантин
- `required = false`: если в строке обе ячейки `PC` пусты, группа
  пропускается; строка остаётся принятой (как Ipswich в фикстуре).
- Если одна из двух ячеек пуста — `MISSING_SELECTION` (карантин).
- Если значение не число/коэффициент ≤ 1 — `ODDS_OUT_OF_RANGE` (карантин).
- Если overround вне 1.0–1.25 — `OVERROUND_IMPLAUSIBLE` (карантин).
- Если в заголовке присутствует только одна из колонок `PC>2.5`/`PC<2.5`,
  `SchemaVariants.detect` отклоняет схему как неполный Pinnacle OU closing —
  по аналогии с `PSCH/PSCD/PSCA`.

### 3. Версия парсера
`FeedProperties.parserVersion` повышается `feed-csv-v1` → `feed-csv-v2`:
изменились производные записи (добавлены Pinnacle closing OU), поэтому
идемпотентность по `(file_id, parser_version)` не должна смешивать старые и
новые записи (`REQ-FEED-001`). Сырьё и его sha256 не меняются.

### 4. Проверка и прогон
- `CsvFeedAdapterTest`: валидная пара даёт 2 котировки
  `PINNACLE/OU_2_5/CLOSING`, `asOf=kickoff`, `asOfKnown=true`, `clvEligible=true`;
  пустая пара пропускается без Pinnacle OU; неполная/невалидная пара уходит в
  карантин.
- `SchemaUnknownTest`: частичный набор `PC`-колонок отклоняется.
- `CoverageReportTest`: для `OU_2_5` появляется `clvEligibleShare` и
  `seasonMarketClv` по наличию Pinnacle closing OU.
- `ArchiveRunnerTest`: totals-ставка получает `closingMarketOdds` и CLV-строки.
- Полный totals-прогон на `data/archive/` с прежним явным конфигом
  (`window_matches=10`, `smoothing_matches=5`, `home_factor=1.10`,
  `min_edge=0.05`, `MARKET_AVG`) в новую версию `data/runs/`; сравнить
  CLV/калибровку/Gate M1, не ослабляя Gate M1.

## Risks / Trade-offs
- 25/26 имеет покрытие 44,5%; Gate M1 требует полного покрытия сезона
  (`REQ-VALIDATE-006`/`Q-0025`), поэтому даже после маппинга сезон 25/26
  остаётся ограниченным; Gate M1 по-прежнему может отказать по покрытию/ROI/CLV.
- 3 строки `0/0` и 3 строки с overround <1 уйдут в карантин: загрузка станет
  меньше на несколько матчей (честнее, чем тихо игнорировать невалидный
  Pinnacle closing); это может немного изменить число ставок/покрытие.
- `PC>2.5`/`PC<2.5` — closing Pinnacle именно на фиксированной линии 2.5;
  динамическая closing-линия из `data/archive-movement` не подменяет её и не
  маппится в `CAP-CATALOG` в этом срезе.
- Права источника — как у `data/archive/` (`Q-0046` для Kaggle-архива не
  затрагивается; внешние платные источники не используются).

## Migration Plan
1. `ADR-0046`, proposal, дельта `feed` (`REQ-FEED-012`), design, tasks;
   `openspec validate add-pinnacle-ou-closing --strict`.
2. Код: `ColumnMapping`, `SchemaVariants`, `FeedProperties` (`feed-csv-v2`).
3. Тесты adapter/schema/coverage/runner; `mvn clean verify`.
4. Полный totals-прогон на `data/archive/`; обновить `data/runs/README.md`,
   `data/archive/README.md`, `docs/research/venue-economics.md`, `questions.md`
   (`Q-0049` closed), `STATE.md`, `04-capability-map.md`, сессия 61.
5. Синхронизировать `REQ-FEED-012` в `openspec/specs/feed/spec.md`;
   архивировать change; финальная сверка/коммит.

Откат: вернуть `ColumnMapping`/`SchemaVariants`/`FeedProperties` к
`feed-csv-v1` без PC-группы и удалить новый прогон; сырьё и денежные
capability не затрагиваются.

## Open Questions
- `Q-0049` закрывается этим изменением (источник найден в `data/archive/`);
  ограничение покрытия 25/26 остаётся известным ограничением данных.
- `Q-0046` (права Kaggle-архива) не меняется; `Q-0043`/`Q-0048` — deferred
  параметры стратегий; Gate M1 не ослабляется.

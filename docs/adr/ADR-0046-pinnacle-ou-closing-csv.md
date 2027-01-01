---
id: ADR-0046
status: accepted
maturity: L3-implementable
updated: 2026-12-27
sources: [ADR-0045, ADR-0030, Q-0049, RES-01, REQ-FEED-001, REQ-FEED-002, REQ-FEED-006, REQ-FEED-007, REQ-FEED-012, sessions/2026-12-27-61-pinnacle-ou-closing]
open_questions: [Q-0046]
---
# ADR-0046: Pinnacle closing OU 2.5 из CSV-архива

## Контекст
После totals-прогона сессии 60 `Q-0049` фиксировал отсутствие эталона Pinnacle
closing для `OU_2_5`: прогон `data/runs/2026-12-26T17-55-45Z/` получил
`CLV_NOT_SIGNIFICANT`/`COVERAGE_INSUFFICIENT`, калибровка была недоступна.
Проверка сырья `data/archive/` показала, что во всех 70 CSV уже есть колонки
`PC>2.5`/`PC<2.5` — Pinnacle closing over/under 2.5 (`football-data.co.uk`,
closing-колонки с суффиксом `C`). `ColumnMapping` их не маппил; фактический
источник был в архиве, но не подключён.

Покрытие `PC>2.5`/`PC<2.5` (2026-12-27): 25 689 из 27 997 строк (91,8%) с
обеими непустыми колонками; 25 683 с коэффициентами >1 и overround 1.0–1.25;
3 строки `0/0` и 3 строки с overround <1; 25/26 — 1 789 из 4 020 (44,5%).
Покрытие сопоставимо с Pinnacle closing 1X2 (25 760; 25/26 — 44,7%).

## Решение

1. **Маппинг CSV.** В `ColumnMapping` для схемы `AVG_2019_PLUS` добавляется
   опциональная группа `PINNACLE / Market.OU_2_5 / Snapshot.CLOSING`:
   `Selection.OVER → PC>2.5`, `Selection.UNDER → PC<2.5`, `required = false`.
   `CsvFeedAdapter` назначает `asOf = kickoff`, `asOfKnown = true`,
   `lookbackHoursApplied = null`; `clvEligibleMarkets` уже помечает рынок
   `OU_2_5` как `clvEligible`, если принят полный набор Pinnacle closing
   (обе стороны). Существующие `MARKET_AVG` OU-котировки остаются доступны
   для стратегии/ROI; `State`/`Market`/`Selection` не меняются.

2. **Пустые и невалидные значения.** Если обе ячейки `PC` пусты, опциональная
   группа пропускается, строка остаётся принятой. Если одна ячейка пуста —
   `MISSING_SELECTION`; коэффициент ≤ 1 — `ODDS_OUT_OF_RANGE`; overround вне
   1.0–1.25 — `OVERROUND_IMPLAUSIBLE` (карантин по `REQ-FEED-006`, без тихого
   исправления). В полном архиве это переводит 3 строки `0/0` и 3 строки с
   overround <1 в карантин (было 25, стало 31; загружено 27 966).

3. **Схема и версия парсера.** `SchemaVariants.detect` отклоняет частичный
   набор `PC>2.5`/`PC<2.5` (только одна колонка) как неполный Pinnacle closing
   OU 2.5 — по аналогии с `PSCH/PSCD/PSCA`. `FeedProperties.parserVersion`
   повышен `feed-csv-v1` → `feed-csv-v2`: изменились производные записи,
   идемпотентность по `(file_id, parser_version)` не смешивает старые и новые
   (`REQ-FEED-001`). Сырьё и sha256 не меняются.

4. **Q-0049 закрыт.** Источник полного (по матчу — обе стороны) Pinnacle
   closing OU 2.5 для бумажного/архивного контура найден в `data/archive/` и
   подключён. Ограничение покрытия 25/26 (44,5%) и неполное покрытие части
   сезонов остаются известным ограничением данных (`REQ-FEED-007`,
   `REQ-VALIDATE-006`, `Q-0025`); Gate M1 не ослабляется. Внешние платные
   источники и маппинг `data/archive-movement/match_closing.parquet` в
   `Q-0049` не нужны; `Q-0046` (права Kaggle-архива) остаётся deferred.

5. **Проверка и перепрогон.** Тесты CSV-адаптера/схемы/покрытия/раннера
   подтверждают маппинг, `clvEligible`, карантин и `closingMarketOdds`/CLV для
   totals-ставки. Полный totals-прогон с тем же явным конфигом
   (`window_matches=10`, `smoothing_matches=5`, `home_factor=1.10`,
   `min_edge=0.05`, `quote_bookmaker=MARKET_AVG`, `flat-fraction 1.5%`,
   `replicates=1000`) выполнен в `data/runs/2026-12-27T00-06-49Z/`:
   27 966 загружено, 31 в карантине, 17 532 ставки, turnover 23 046 670.90,
   P&L −1 771 795.1095 (ROI −7.69%), `REFUSED`.
   - Калибровка теперь доступна по всем 10 лигам и **провалена**:
     log-loss стратегии 0.704…0.740 против рынка 0.646…0.687 (`n` 1 106…2 277
     на страту) → `CALIBRATION_FAILED` (ранний стоп Gate M1).
   - CLV-записи теперь есть (20 записей Shin/proportional по 10 лигам), все
     отрицательные: Shin от −0.0619 до −0.0482, proportional от −0.0584 до
     −0.0476; `coverage_limited=true`; ROI по CLV-покрытой выборке также
     отрицателен. Чувствительность lookback помечена `LEAK_SUSPECTED`, offset
     — без `LEAK_SUSPECTED` (на lookback 120 ставок нет — как у baseline).
   - `sizing.prob_ruin=1.0`, `max_required_stake=8036.62`,
     `cvar=-0.9999978102`; stress ROI=0 — `prob_ruin=0`, ROI=−2% —
     `prob_ruin=0` (CVaR ≈ −1.0).
   Вывод: проблема эталона устранена, но сама totals-модель не показывает
   калибровки/края; Gate M1 остаётся `REFUSED` (не ослаблен).

## Компромиссы
- `PC>2.5`/`PC<2.5` — closing Pinnacle фиксированной линии 2.5; динамическая
  closing-линия из `data/archive-movement/` не подменяет её и остаётся вне
  `CAP-CATALOG`.
- 6 невалидных строк `PC` уходят в карантин: загрузка/покрытие меняются на
  несколько матчей, зато нет тихого игнорирования или искажения эталона.
- Покрытие 25/26 остаётся низким (44,5%); `limited=true` сохраняется, Gate M1
  не может считать сезон 25/26 полным основанием допуска.
- Отрицательный результат totals-прогона — валидный exploratory-результат:
  модель хуже рынка на текущих фичах/параметрах, понижать требования Gate M1
  или подбирать параметры после результата запрещено.

## Миграция и откат
- Изменения локальны в `CAP-FEED`: `ColumnMapping.kt`, `SchemaVariants.kt`,
  `FeedProperties.kt` (`feed-csv-v2`), тесты feed/archive; новый прогон в
  `data/runs/`. `ReplayRunner`, `RunValidation`, `GateM1`, `PolicyCertificate`,
  `pom.xml`, `data/archive-movement/` не менялись.
- Откат: убрать PC-группу/проверку частичных колонок, вернуть `feed-csv-v1`,
  удалить версию прогона; сырьё и денежные capability не затрагиваются.

## Открытые вопросы
- `Q-0046` — права первоисточника Kaggle-архива (deferred, live/продуктовое
  использование `data/archive-movement/`); в этом срезе не затрагивается.
- `Q-0043`/`Q-0048` — числовые параметры стратегий (deferred, без дефолтов);
  `Q-0005`/`Q-0008`/`Q-0024`/`Q-0025` — live/экономика/покрытие.

## Где реализовано/обеспечено
- Требование: `openspec/specs/feed/spec.md` (`REQ-FEED-012`, синхронизировано
  с change `openspec/changes/archive/2026-12-27-add-pinnacle-ou-closing/`).
- Код: `src/main/kotlin/com/example/doer/feed/adapter/outbound/csv/ColumnMapping.kt`
  (группа `PINNACLE/OU_2_5/CLOSING`), `SchemaVariants.kt` (частичные
  `PC`-колонки), `feed/FeedProperties.kt` (`feed-csv-v2`).
- Тесты: `src/test/kotlin/com/example/doer/feed/adapter/outbound/csv/CsvFeedAdapterTest.kt`
  (+2), `feed/SchemaUnknownTest.kt` (+1), `feed/CoverageReportTest.kt` (+1),
  `feed/FeedModuleTest.kt` (`feed-csv-v2`), `archive/ArchiveRunnerTest.kt`
  (`closingMarketOdds`/CLV/калибровка totals); `mvn clean verify` — 388 unit +
  15 IT, 0 failures/errors.
- Прогон: `data/runs/2026-12-27T00-06-49Z/` (5 артефактов: summary, validation,
  coverage, strategy-config, run-manifest `archive-run-manifest-v2`).
- Документы: `docs/STATE.md`, `docs/questions.md` (`Q-0049` closed),
  `docs/research/venue-economics.md`, `docs/04-capability-map.md`,
  `docs/03-domain-model.md`, `docs/05-nfr.md`, `data/archive/README.md`,
  `data/runs/README.md`, `docs/sessions/2026-12-27-61-pinnacle-ou-closing.md`.

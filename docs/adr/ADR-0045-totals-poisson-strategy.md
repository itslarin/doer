---
id: ADR-0045
status: accepted
maturity: L3-implementable
updated: 2026-12-27
sources: [ADR-0030, ADR-0031, ADR-0043, ADR-0046, Q-0048, Q-0049, REQ-STRATEGY-011, REQ-STRATEGY-012, sessions/2026-12-26-60-add-totals-poisson-strategy, sessions/2026-12-27-61-pinnacle-ou-closing]
open_questions: [Q-0048]
---
# ADR-0045: Totals-стратегия totals-poisson-ou25 на PIT-фичах голов

## Контекст
Baseline `baseline-elo-form` (`ADR-0030`) оценивает только 1X2 по PIT-фичам
Elo/формы/отдыха. В архиве `data/archive/` уже есть голы (`FTHG`/`FTAG`) и
полные PREMATCH/CLOSING котировки `OU_2_5` (`MARKET_AVG`), а `ReplayRunner`
уже рассчитывает `OU_2_5` по счёту 90 минут (`result.outcomeOu25`). Для
проверки второй независимой гипотезы на тоталах не хватало PIT-фич голов,
totals-стратегии и выбора стратегии по конфигурации в архивном прогоне.
Числовые гиперпараметры totals не заданы (`Q-0048`); Pinnacle closing для
`OU_2_5` на момент решения не был подключён (`Q-0049`, закрыт `ADR-0046`).

## Решение

1. **Отдельные PIT-фичи голов.** В `strategy` вводятся
   `TeamTotalsFeatures(matches, goalsFor, goalsAgainst)`,
   `TotalsFeatures(fixtureId, asOf, homeTeamId, awayTeamId, home, away,
   leagueAverageGoals)` и `TotalsFeatureSource.features(fixtureId, asOf):
   TotalsFeatures?`. `ArchiveTotalsFeatureSource` размещается в root `feed`
   (как `ArchiveFeatureSource`, чтобы не создавать цикл `feed ↔ strategy`).
   Индекс строится по `HistoryPort.seasons()/fixtures()`; учитываются только
   `FINISHED`-матчи с непустыми голами, с `kickoff < kickoff(current)` и
   `availableAt = kickoff + settlementOffsetHours <= asOf`; результат
   запрашивается через `history.result(other, availableAt, offset)`. Окно
   команды — последние `window_matches` матчей (все лиги), фичи — число матчей
   и суммы забитых/пропущенных; нет матчей — `0/0/0`. Средний тотал лиги —
   средние суммарные голы по всем известным матчам той же `leagueCode` до
   `asOf` и до текущего матча; нет матчей лиги или средний ≤ 0 — `null`
   (fail closed). Хронологический индекс и скользящее состояние по горизонту
   `asOf − kickoff(current)` (`ADR-0031`) сохраняют PIT-границу; при
   `settlementOffsetHours == null` есть fallback без индекса.

2. **Модель и стратегия `totals-poisson-ou25`.** `TotalsPoissonStrategyParams`
   (`windowMatches`, `smoothingMatches`, `homeFactor`, `minEdge`,
   `quoteBookmaker`) — все обязательны, без дефолтов. Модель:
   `base = leagueAverageGoals/2`,
   `attack_i = ((goalsFor_i + k*base)/(matches_i + k))/base`,
   `defense_i = ((goalsAgainst_i + k*base)/(matches_i + k))/base`,
   `λ_home = base*attack_home*defense_away*homeFactor`,
   `λ_away = base*attack_away*defense_home`,
   `P(UNDER 2.5) = exp(-λ_total)*(1 + λ_total + λ_total²/2)`,
   `P(OVER 2.5) = 1 − P(UNDER 2.5)`. Вероятности в (0,1), сумма 1, округление
   до 12 знаков. Берутся только `Quote` с `Market.OU_2_5`, выбранным
   `BookmakerId`, `asOf <= asOf`; для `OVER`/`UNDER` — последняя по
   `(asOf, snapshot.ordinal)`; нужны обе стороны. Для каждой стороны
   `edge = p*odds − 1`; выбирается один исход с максимальным `edge` (при
   равенстве — по `Selection.ordinal`), при `edge < minEdge` — `null`.
   `Assessment` не содержит размера/лимитов/ордеров; `descriptor` —
   `(totals-poisson-ou25, version, producesEvidence=true)`; допуск даёт только
   `GateM1`.

3. **Явная конфигурация `strategy-config-v1`.** `TotalsPoissonStrategyConfig`
   использует общий конверт `strategy-config-v1` и схему
   `design/totals-poisson-config.schema.json` (`design` change
   `add-totals-poisson-strategy`): `descriptor.name` const
   `totals-poisson-ou25`, параметры `window_matches`, `smoothing_matches`,
   `home_factor`, `min_edge`, `quote_bookmaker`, `additionalProperties: false`,
   без `produces_evidence`. Введён `sealed interface StrategyConfig` (его
   реализуют baseline и totals), `StrategyJson` — общий внутренний
   парсер/рендерер, `StrategyConfigJson` выбирает кодек по `descriptor.name`;
   неизвестное имя отклоняется до загрузки архива. Изменение параметров
   требует новой версии дескриптора.

4. **Интеграция архивного прогона.** `ArchiveFeedSession.totalsFeatureSource`
   создаёт `ArchiveTotalsFeatureSource`; `ArchiveRunner` выбирает
   `BaselineStrategy`/`TotalsPoissonStrategy` и соответствующий PIT-источник
   по типу `StrategyConfig`; `quoteBookmaker` берётся из конфигурации.
   `ArchiveRunCli` читает конфиг через `StrategyConfigJson.decode`, сохраняет
   `strategy-config.json` и манифест `archive-run-manifest-v2` без изменения
   схемы. `ReplayRunner`/`RunValidation` не менялись: они уже передают
   PIT-котировки и рассчитывают `OU_2_5`.

5. **Границы и Gate M1.** Gate M1, `PolicyCertificate`, `Market`/`Selection`,
   `pom.xml`, денежные capability и live-границы (`ADR-0013`) не меняются.
   `producesEvidence=true` — свойство реализации, не сертификат. На момент
   решения Pinnacle closing `OU_2_5` не был подключён (`Q-0049`); после
   `ADR-0046` CLV/калибровка тоталов считаются, но модель их проваливает
   (`CALIBRATION_FAILED`, `REFUSED`), Gate M1 остаётся жёстким. Числовые
   значения для live не фиксируются (`Q-0048`, deferred); в paper/тестах они
   задаются явно.

## Компромиссы
- Независимый Poisson игнорирует корреляцию голов и низовые счета; это
  осознанный простой первый срез, а не доказательство края.
- `MARKET_AVG` как источник котировки не гарантирует преимущество; модель
  может быть хуже рынка (первый прогон: ROI −7.72%).
- Средний тотал лиги по всем известным матчам чувствителен к ранним сезонам;
  сглаживание `k` помогает только окну команды, не заменяет калибровку.
- На момент решения не было подключённого Pinnacle closing `OU_2_5` →
  `CLV_NOT_SIGNIFICANT` и `COVERAGE_INSUFFICIENT`; после `ADR-0046` эталон
  есть, но модель проваливает калибровку/CLV, поэтому `PolicyCertificate` не
  выдаётся; Gate M1 не ослабляется.
- Хронологический индекс/скользящее состояние усложняют код, но дают
  приемлемую скорость на полном архиве при сохранении PIT.

## Миграция и откат
- Изменения локальны: `strategy` (новые типы/модель/кодеки/dispatcher,
  baseline-кодек переведён на общий `StrategyJson` без изменения поведения),
  `feed/ArchiveTotalsFeatureSource` и фабрика в `ArchiveFeedSession`,
  `validate/ArchiveRunner`/`ArchiveRunCli` (выбор стратегии по конфигу).
  Baseline-конфиг и тесты совместимы; миграций БД нет.
- Откат: удалить totals-классы/кодек/схему, вернуть
  `BaselineStrategyConfigJson.decode` и `BaselineStrategyConfig` в
  `ArchiveRunRequest`; существующие baseline/денежные модули не затрагиваются.
- Первый exploratory paper-прогон (не доказательство, не значения по
  умолчанию): `data/runs/2026-12-26T17-55-45Z/`, конфиг
  `window_matches=10`, `smoothing_matches=5`, `home_factor=1.10`,
  `min_edge=0.05`, `quote_bookmaker=MARKET_AVG`, `flat-fraction 1.5%`,
  `replicates=1000`; 27 972 загружено, 25 в карантине, 17 528 ставок,
  turnover 22 979 376.33, P&L −1 773 481.4776 (ROI −7.72%), `REFUSED`
  (`CLV_NOT_SIGNIFICANT` по всем 10 лигам, `ROI_BELOW_THRESHOLD`,
  `COVERAGE_INSUFFICIENT`; калибровка недоступна; `prob_ruin=1.0`).

## Открытые вопросы
- `Q-0048` — числовые гиперпараметры/пороги totals-стратегии: параметры без
  дефолтов, fail closed; не блокирует Gate 1.
- `Q-0049` — закрыт 2026-12-27 (`ADR-0046`): источник — `PC>2.5`/`PC<2.5`
  в `data/archive/`, покрытие 91,8% (25/26 — 44,5%); перепрогон
  `data/runs/2026-12-27T00-06-49Z/` — `CALIBRATION_FAILED`, Gate M1 не
  ослаблен.

## Обновление 2026-12-27
`Q-0049` закрыт `ADR-0046`: Pinnacle closing `OU_2_5` найден в `data/archive/`
(`PC>2.5`/`PC<2.5`) и подключён маппингом `REQ-FEED-012`; перепрогон
`data/runs/2026-12-27T00-06-49Z/` получил доступные CLV/калибровку, но модель
их провалила (`CALIBRATION_FAILED`, CLV отрицательный), `REFUSED`. Формулировка
в п. 5 про отсутствие Pinnacle closing OU 2.5 относилась к состоянию до этой
сессии и заменена `ADR-0046`.

## Где реализовано/обеспечено
- Требования: `openspec/specs/strategy/spec.md` (`REQ-STRATEGY-011…012`,
  синхронизированы с change `openspec/changes/archive/2026-12-26-add-totals-poisson-strategy/`);
  схема `design/totals-poisson-config.schema.json` в архиве change.
- Код:
  - `src/main/kotlin/com/example/doer/strategy/TotalsStrategyModels.kt`;
  - `src/main/kotlin/com/example/doer/strategy/TotalsPoissonStrategy.kt`;
  - `src/main/kotlin/com/example/doer/strategy/StrategyJson.kt`,
    `BaselineStrategyConfigJson.kt`, `TotalsPoissonStrategyConfigJson.kt`,
    `StrategyConfigJson.kt`; `StrategyConfig` в `StrategyModels.kt`;
  - `src/main/kotlin/com/example/doer/feed/ArchiveTotalsFeatureSource.kt`,
    `ArchiveFeedSession.kt`;
  - `src/main/kotlin/com/example/doer/validate/ArchiveRunner.kt`,
    `ArchiveRunCli.kt`;
  - без изменений: `ReplayRunner`, `RunValidation`, `GateM1`,
    `PolicyCertificate`, `Market`/`Selection`, `pom.xml`.
- Тесты (20 новых unit-тестов):
  `strategy/TotalsPoissonStrategyTest` (5),
  `strategy/TotalsStrategyModelsTest` (3),
  `strategy/TotalsPoissonStrategyConfigJsonTest` (3),
  `feed/ArchiveTotalsFeatureSourceTest` (6),
  `archive/ArchiveRunnerTest` (+1), `archive/ArchiveRunCliTest` (+2);
  `mvn clean verify` — 384 unit + 15 IT, 0 failures/errors.
- Прогон: `data/runs/2026-12-26T17-55-45Z/` (`strategy-config.json`,
  `run-manifest.json`, `replay-summary.json`, `validation-report.json`,
  `coverage-report.json`).
- Документы: `docs/STATE.md`, `docs/04-capability-map.md`,
  `docs/02-glossary.md`, `docs/03-domain-model.md`, `docs/05-nfr.md`,
  `docs/questions.md` (`Q-0048`, `Q-0049`), `data/runs/README.md`,
  `data/archive/README.md`, `docs/sessions/2026-12-26-60-add-totals-poisson-strategy.md`.

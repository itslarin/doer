---
id: SESSION-2026-12-26-60
status: reviewed
maturity: L3-implementable
updated: 2026-12-26
sources: [STATE, ADR-0045, ADR-0030, ADR-0031, ADR-0043, Q-0048, Q-0049, REQ-STRATEGY-011, REQ-STRATEGY-012, sessions/2026-12-26-59-line-http-api]
open_questions: [Q-0048, Q-0049]
---

# 2026-12-26 · 60 — totals-стратегия totals-poisson-ou25 и PIT-фичи голов

**Цель сессии:** реализовать вариант 1 для тоталов: PIT-фичи голов, независимую
Poisson-модель `OU_2_5` с явным конфигом и выбор стратегии в архивном прогоне;
без изменения baseline, Gate M1 и live-границ.
**Exit:** `TotalsFeatureSource`/`ArchiveTotalsFeatureSource`,
`TotalsPoissonStrategy`, totals-схема/кодек/диспетчер, интеграция
`ArchiveRunner`/`ArchiveRunCli`, тесты, `ADR-0045`, `REQ-STRATEGY-011…012`,
change архивирован; `mvn clean verify` и `openspec validate --specs --strict`
зелёные; первый paper-прогон totals на архиве; документы/сессия/коммит.

## Решили

- **Модель.** `totals-poisson-ou25` оценивает только одиночную `OU_2_5`:
  окно последних `N` завершённых матчей команды (голы за/против) и средний
  тотал лиги по той же `leagueCode`; сглаживание `k`, домашний фактор для
  `λ_home`, независимый Poisson:
  `P(UNDER 2.5)=exp(-λ_total)*(1+λ_total+λ_total²/2)`,
  `P(OVER 2.5)=1-P(UNDER 2.5)`; `edge=p*odds−1` по полному рынку `OU_2_5`
  выбранного `BookmakerId` (последняя котировка по `(asOf, snapshot.ordinal)`),
  один исход с максимальным краем, иначе `null`. `producesEvidence=true`;
  допуск — только `GateM1`.
- **PIT-фичи.** `ArchiveTotalsFeatureSource` (root `feed`): только `FINISHED`
  с непустыми голами, `kickoff < kickoff(current)` и
  `availableAt = kickoff + settlementOffsetHours <= asOf`; хронологический
  индекс + скользящее состояние по горизонту (fallback без offset); нет
  истории лиги или средний ≤ 0 — `null`; команда без матчей получает
  `0/0/0` (при `k>0` нейтральные attack/defense); окно команды — все лиги,
  средний — только своя лига.
- **Конфигурация.** Общий конверт `strategy-config-v1`; totals-схема
  `design/totals-poisson-config.schema.json` с обязательными
  `window_matches`, `smoothing_matches`, `home_factor`, `min_edge`,
  `quote_bookmaker`, без `produces_evidence`; `StrategyConfigJson` выбирает
  кодек по `descriptor.name`; `StrategyConfig` — общий sealed-интерфейс
  baseline/totals; `StrategyJson` — общий внутренний парсер/рендерер (baseline
  поведение сохранено). Числа — `Q-0048` (deferred), задаются явно.
- **Интеграция.** `ArchiveFeedSession.totalsFeatureSource`; `ArchiveRunner`
  выбирает стратегию и PIT-источник по типу конфигурации; `ArchiveRunCli`
  читает конфиг через `StrategyConfigJson.decode`. `ReplayRunner`,
  `RunValidation`, `GateM1`, `PolicyCertificate`, `pom.xml` и
  `data/archive-movement/` не менялись.
- **Прогон.** `data/runs/2026-12-26T17-55-45Z/` (системное UTC
  `17:55:45Z`): `totals-poisson-ou25` версии
  `v-archive-2026-12-26-totals`, конфиг `window_matches=10`,
  `smoothing_matches=5`, `home_factor=1.10`, `min_edge=0.05`,
  `quote_bookmaker=MARKET_AVG`; `flat-fraction 1.5%`, `lookback=72`,
  `offset=48`, `seed=0`, `replicates=1000`, `report-id=archive-full-totals-poisson`.
  27 972 матча загружено, 25 в карантине; 17 528 ставок (все рассчитаны),
  turnover 22 979 376.33, P&L −1 773 481.4776 (ROI −7.72%).
  `ValidationReport`: `REFUSED` — `CLV_NOT_SIGNIFICANT` по всем 10 лигам
  (`OU_2_5`, CLV-записей 0: в CSV-архиве нет Pinnacle closing для тоталов),
  `ROI_BELOW_THRESHOLD`, `COVERAGE_INSUFFICIENT` (покрытие 0% по всем сезонам);
  калибровка недоступна (нет Pinnacle closing), `sizing.prob_ruin=1.0`,
  `max_required_stake=14168.49`, `cvar=-0.9999978100`; stress ROI=0
  `prob_ruin=0`, ROI=−2% `prob_ruin=0.001`; чувствительность lookback
  24/48/72/120 и offset 24/48/72/120 — ROI около −7.6…−7.8%, `LEAK_SUSPECTED`
  нет; на lookback 120 ставок нет (котировки архива имеют `as_of` на 72ч, как
  и у baseline). Результат — exploratory, не Gate M1 и не значения по
  умолчанию.

## Проверки

- `TotalsPoissonStrategyTest` — 5 тестов: формула/вероятности, выбор
  максимального края, `null` без рынка/фич/порога, последняя котировка, только
  `OU_2_5`, `producesEvidence`.
- `TotalsStrategyModelsTest` — 3 теста: диапазоны параметров/фич, имя/версия/
  `producesEvidence` конфигурации.
- `TotalsPoissonStrategyConfigJsonTest` — 3 теста: round-trip/детерминизм,
  соответствие схеме, отказы полей/значений, dispatch baseline/totals/unknown.
- `ArchiveTotalsFeatureSourceTest` — 6 тестов: PIT, окно, средний лиги,
  fail closed/новая команда, детерминизм/fallback, скользящее состояние.
- `ArchiveRunnerTest` (+1) — totals-прогон: стратегия, ставка `OU_2_5 UNDER`,
  расчёт, версия в validation, нет `NOT_EVIDENCE`.
- `ArchiveRunCliTest` (+2) — totals в `--runs-dir` (summary/validation/manifest/
  config), неизвестная стратегия отклоняется до создания `runs-dir`.
- `mvn clean verify` — **384 unit + 15 IT, 0 failures/errors** (20 новых
  unit-тестов); `openspec validate add-totals-poisson-strategy --strict` — valid
  до архивации; `openspec validate --specs --strict` — 10 passed, 0 failed;
  активных change нет.
- Сверка «документ ↔ репозиторий»: пути классов/тестов/схемы/архива
  существуют; `data/runs/2026-12-26T17-55-45Z/` содержит все 5 артефактов;
  baseline-кодек и тесты не изменили поведения.

## Отложили

- `Q-0048` (числовые totals-параметры — deferred, без дефолтов в коде);
- `Q-0049` (нет Pinnacle closing для `OU_2_5` — CLV/калибровка тоталов
  недоступны; нужен отдельный источник или решение по эталону; Gate M1 не
  ослабляется);
- bivariate Poisson/Dixon-Coles, сила лиги/рейтинги голов, несколько ставок
  на событие/композиция, live-адаптеры; `Q-0043`, `Q-0044`, `Q-0046`,
  `CAP-INTAKE`, `CAP-DETECT`.

## Следующий шаг

Сессия 61: выбрать между (а) источником/контрактом полного closing `OU_2_5`
для CLV/калибровки totals (`Q-0049`, без ослабления Gate M1) и (б) маппингом
`data/archive-movement` → `CAP-CATALOG`; также возможны уточнения
totals-фич/модели отдельной версией с явной пре-регистрацией. Gate M1 не
пройден, режим AL-1 paper, live-адаптеров нет (`ADR-0013`).

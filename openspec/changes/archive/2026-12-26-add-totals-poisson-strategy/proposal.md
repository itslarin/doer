# add-totals-poisson-strategy

## Why
`CAP-STRATEGY` сейчас содержит только baseline `baseline-elo-form` для 1X2. В
архиве уже есть результаты матчей с голами и полные котировки `OU_2_5`, а
`ReplayRunner` уже умеет рассчитывать `OVER`/`UNDER` по счёту 90 минут. Для
проверки второй независимой гипотезы на тоталах нужна отдельная
версионируемая стратегия с PIT-фичами голов и Poisson-моделью, без изменения
baseline, Gate M1 и live-границ.

## What Changes
- PIT-фичи тоталов: `TeamTotalsFeatures`/`TotalsFeatures`/`TotalsFeatureSource`,
  `ArchiveTotalsFeatureSource` — голы за/против по последним `N` завершённым
  матчам команды и средний тотал лиги по уже известным матчам лиги; только
  результаты, раскрытые к `asOf`, и матчи с `kickoff < kickoff(current)`.
- `TotalsPoissonStrategy` (`totals-poisson-ou25`): независимый Poisson по
  `λ_home`/`λ_away` со сглаживанием к среднему лиги и домашним фактором;
  `P(OVER 2.5)`/`P(UNDER 2.5)`, край `p * odds − 1` по полному рынку
  `OU_2_5` выбранного `BookmakerId`, выбор одного исхода с максимальным краем,
  `null` при недоступности фич/рынка или крае ниже `min_edge`.
- Явная конфигурация `strategy-config-v1` для totals (`window_matches`,
  `smoothing_matches`, `home_factor`, `min_edge`, `quote_bookmaker`) без
  числовых дефолтов и без `produces_evidence`; отдельная JSON-схема
  `totals-poisson-config.schema.json`.
- Интеграция: `StrategyConfigJson` выбирает кодек по `descriptor.name`;
  `ArchiveRunCli` декодирует конфиг baseline или totals; `ArchiveRunner`/
  `ArchiveFeedSession` создают соответствующую стратегию и источник фич.
  `ReplayRunner` и `RunValidation` используют тот же `StrategyPort`; Gate M1,
  `PolicyCertificate`, денежные capability и live не меняются.
- Вне среза: рейтинги голов/сила лиг, bivariate Poisson/Dixon-Coles,
  нескольких рынков/ног на событие, live-адаптеры, `Q-0048` (числовые
  значения totals-параметров) остаётся deferred.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `strategy`: `ADDED REQ-STRATEGY-011` (PIT-фичи голов и Poisson-оценка тотала
  2.5) и `ADDED REQ-STRATEGY-012` (параметры и конфигурация totals-стратегии).

## Impact
- Спека: `openspec/specs/strategy/spec.md` (после синхронизации/архивации
  change).
- Документы: `docs/adr/ADR-0045-totals-poisson-strategy.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/02-glossary.md`, `docs/03-domain-model.md`,
  `docs/05-nfr.md`, `docs/questions.md`, сессия 60.
- Код: `strategy/TotalsStrategyModels.kt`, `TotalsPoissonStrategy.kt`,
  `TotalsPoissonStrategyConfigJson.kt`, `StrategyConfigJson.kt`,
  `StrategyJson.kt`; `feed/ArchiveTotalsFeatureSource.kt`;
  `feed/ArchiveFeedSession.kt`; `validate/ArchiveRunner.kt`,
  `ArchiveRunCli.kt`; тесты strategy/feed/archive.
- `data/archive/` не изменяется; первый paper-прогон на полном архиве может
  быть добавлен в `data/runs/` отдельной версией.
- Не затрагиваются: `ReplayRunner`, `RunValidation`, `GateM1`,
  `PolicyCertificate`, `Market`/`Selection`, `pom.xml`, `data/archive-movement/`,
  `data/hypotheses/`, live-адаптеры.

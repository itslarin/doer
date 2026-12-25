# add-strategy

## Why
`CAP-STRATEGY` в текущей сборке представлен только `StubStrategy` (всегда HOME,
`producesEvidence=false`): он не оценивает край, помечает прогон как
«не доказательство», и `GateM1` отказывает `NOT_EVIDENCE`. Для осмысленного
прогона на архивных данных и проверки гипотез нужна версионируемая
baseline-стратегия по PIT-фичам архива и воспроизводимый операционный слой
загрузки архива (импорт каталога, раннер), без live и без intake.

## What Changes
- Версионируемый контракт стратегии: `StrategyPort`/`StrategyDescriptor`
  (`name`, `version`, `producesEvidence`), явные параметры версии; стратегия не
  владеет размером ставки, лимитами и исполнением.
- PIT-фичи архива: Elo, форма, домашний фактор, дни отдыха — только из
  завершённых матчей, результат которых известен к `asOf`; без внешних фидов и
  утечки текущих/будущих результатов.
- Baseline-стратегия одиночной 1X2 ставки: вероятности `pHome/pDraw/pAway`,
  выбор максимума `edge = fairProb * odds − 1` по полному рынку выбранного
  `BookmakerId`, `null` без края/данных.
- Параметры baseline без дефолтов (`Q-0043`), машиночитаемый конфиг
  `strategy-config-v1`; fail closed без значений.
- Честный `producesEvidence`: заглушка `false`, baseline-модель `true`, флаг не
  задаётся конфигурацией; `GateM1` по-прежнему решает допуск.
- Единый код `StrategyPort` в `ReplayRunner`/`RunValidation`; `ValidationReport`
  фиксирует версию стратегии.
- Операционный слой архивного прогона: импорт справочника каталога из CSV,
  загрузка через `LoadArchive` с карантином, раннер (архив → store → стратегия →
  `ReplayReport`/`ValidationReport` + отчёт покрытия); полные архивные CSV
  предоставляются вне репозитория.

## Capabilities
### New Capabilities
- `strategy`: версионируемая оценка одиночных ставок по PIT-фичам архива,
  честный `producesEvidence` и границы ответственности.

### Modified Capabilities
- нет (поведение существующих capability не меняется).

## Impact
- Спецификации: новая `openspec/specs/strategy/spec.md` (дельта в этом change).
- Документы: `ADR-0030`, `docs/02-glossary.md` (фичи/стратегия),
  `docs/03-domain-model.md`, `docs/04-capability-map.md`, `docs/questions.md`
  (`Q-0043`), `docs/05-nfr.md` (PIT-фичи при необходимости), `docs/STATE.md`,
  сессия 37.
- Код: `strategy` (`FixtureFeatures`/`FeatureSource`, `ArchiveFeatureSource`,
  `BaselineStrategyParams`/`BaselineStrategyConfigJson`, `BaselineStrategy`),
  `feed`/`catalog` bootstrap-импорт для архива, раннер архивного прогона,
  интеграция в `ReplayRunner`/`RunValidation`; тесты unit + Testcontainers при
  необходимости.
- Вне среза: `CAP-INTAKE`/`Q-0007`/`Q-0019`/`Q-0004`, композиция/экспрессы
  (`Q-0021`), `CAP-DETECT`, live (`ADR-0013`), числовые значения `Q-0043`,
  Gate M1 не меняется.

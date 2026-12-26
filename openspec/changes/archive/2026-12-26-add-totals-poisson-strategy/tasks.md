# Tasks

## 1. Контракты и конфигурация стратегии
- [x] 1.1 `strategy/TotalsStrategyModels.kt`: `TeamTotalsFeatures`,
  `TotalsFeatures`, `TotalsFeatureSource`, `TotalsPoissonStrategyParams`,
  `TotalsPoissonStrategyConfig`; `StrategyConfig` в `StrategyModels.kt`,
  `BaselineStrategyConfig` реализует интерфейс.
- [x] 1.2 `strategy/StrategyJson.kt` (общий парсер/рендерер), обновление
  `BaselineStrategyConfigJson`, `TotalsPoissonStrategyConfigJson`,
  `StrategyConfigJson` с выбором по `descriptor.name`.

## 2. PIT-фичи голов
- [x] 2.1 `feed/ArchiveTotalsFeatureSource.kt`: хронологический индекс,
  PIT-граница, окно `window_matches`, средний тотал лиги, fallback без offset,
  fail closed.
- [x] 2.2 `feed/ArchiveFeedSession.totalsFeatureSource`.

## 3. Стратегия и интеграция
- [x] 3.1 `strategy/TotalsPoissonStrategy.kt`: формула, вероятности, полный
  рынок `OU_2_5`, `edge`, `minEdge`, `producesEvidence`.
- [x] 3.2 `validate/ArchiveRunner.kt`: `StrategyConfig` → нужная стратегия и
  источник фич; `validate/ArchiveRunCli.kt`: `StrategyConfigJson.decode`.

## 4. Тесты
- [x] 4.1 `TotalsPoissonStrategyTest`, `TotalsPoissonStrategyConfigJsonTest`
  (round-trip, схема, отказы, dispatcher), проверки моделей/диапазонов.
- [x] 4.2 `ArchiveTotalsFeatureSourceTest`: PIT, окно, средний лиги,
  детерминизм, скользящее состояние.
- [x] 4.3 `ArchiveRunnerTest`/`ArchiveRunCliTest`: totals-прогон, отчётность,
  манифест/конфиг; неизвестная стратегия отклоняется до загрузки.

## 5. Документы, прогон и архивация
- [x] 5.1 `ADR-0045`, `Q-0048`, `Q-0049`, обновить `STATE.md`,
  `04-capability-map.md`, `02-glossary.md`, `03-domain-model.md`,
  `05-nfr.md`, `questions.md`, сессия 60.
- [x] 5.2 Первый paper-прогон на `data/archive/` с явным totals-конфигом в
  `data/runs/`; обновить `data/runs/README.md`/`data/archive/README.md`.
- [x] 5.3 Синхронизировать `REQ-STRATEGY-011…012` в
  `openspec/specs/strategy/spec.md`; архивировать change.
- [x] 5.4 `mvn clean verify`; `openspec validate --specs --strict`; сверка
  «документ ↔ репозиторий»; коммит сессии 60.

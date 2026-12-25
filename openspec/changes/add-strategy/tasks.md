# Tasks

## 1. Документы и контракты (Gate 1)
- [x] 1.1 `ADR-0030`; новая спека `strategy` (`REQ-STRATEGY-001…007`),
  `design.md`, `design/strategy-config.schema.json`, `tasks.md`;
  `openspec validate add-strategy --strict` зелёный, JSON-схема разбирается как JSON

## 2. Контракт стратегии и конфигурации
- [ ] 2.1 `strategy`: типы `TeamFeatures`, `FixtureFeatures`, `FeatureSource`,
  `BaselineStrategyParams`, `BaselineStrategyConfig` (все параметры обязательны,
  без дефолтов; валидация диапазонов `Q-0043`); тесты инвариантов и отказа без
  параметра/вне диапазона
- [ ] 2.2 `BaselineStrategyConfigJson` (`strategy-config-v1`): детерминированный
  `encode`/`decode`, проверка `descriptor.name = baseline-elo-form`, round-trip;
  тест `BaselineStrategyConfigJsonTest` — сверка ключей с
  `design/strategy-config.schema.json`, отсутствие `produces_evidence` в схеме,
  отказ лишних/недостающих полей

## 3. PIT-фичи и baseline-стратегия
- [ ] 3.1 `ArchiveFeatureSource`: событие/команды из `CatalogRegistry`, прошлые
  матчи через `HistoryPort.seasons()/fixtures()`, результаты только через
  `history.result(other, asOf, offset)` и `kickoff(other) < kickoff(current)`;
  Elo (старт/K/home advantage), форма (окно), дни отдыха; детерминизм,
  `null` без истории/идентичности; тесты `ArchiveFeatureSourceTest` — PIT без
  результата текущего/будущего матча, порядок, отсутствие внешних фидов
- [ ] 3.2 `BaselineStrategy : StrategyPort`: PIT-фичи + полный набор котировок 1X2
  `quoteBookmaker` на `asOf`, вероятности `pHome/pDraw/pAway` (сумма 1, (0,1)),
  выбор максимума `edge = fairProb * odds − 1`, `minEdge`, `null` без края/рынка/
  фич, только 1X2; тесты `BaselineStrategyTest` (`REQ-STRATEGY-001`/`003`/`007`)
- [ ] 3.3 `producesEvidence`: `BaselineStrategy.descriptor.producesEvidence=true`,
  `StubStrategy=false`; конфиг не может включить флаг; тесты `REQ-STRATEGY-005`
  (заглушка → notice «не доказательство» и `GateM1` `NOT_EVIDENCE; baseline не
  обходит GateM1)

## 4. Интеграция replay/validation
- [ ] 4.1 Тесты интеграции `ReplayRunner`/`RunValidation` с `BaselineStrategy` на
  sample-архиве: `ReplayReport.strategy` (имя/версия/producesEvidence),
  `ValidationReport.input.strategyVersion`, один и тот же `StrategyPort`, расчёт
  покрытия/отчёта; тесты `REQ-STRATEGY-006`; существующие тесты `StubStrategy`
  остаются зелёными

## 5. Операционный слой архивного прогона
- [ ] 5.1 `archive`: `ArchiveCatalogSeeder` — разбор CSV через `CsvFeedAdapter`,
  регистрация команд/событий в `CatalogRegistry` с детерминированными id,
  идемпотентность, снимок `catalog-v1`, число отклонённых строк; тесты
  `ArchiveCatalogSeederTest` на sample-фикстурах
- [ ] 5.2 `archive`: `ArchiveRunner`/`ArchiveRunCli` — CSV → сидер каталога →
  `LoadArchive` (`InMemoryFeedStore`/`SourceFileStore`, карантин) →
  `BuildCoverageReport` → `ReplayRunner`/`RunValidation` с `BaselineStrategy` и
  явными конфигами → `ReplayReport`/`ValidationReport` JSON; тест
  `ArchiveRunnerTest` на sample-архиве (воспроизводимость, карантин, полный
  путь); полные 70 CSV — внешний путь, документировать запуск

## 6. Проверки и закрытие
- [ ] 6.1 `mvn verify` зелёный (unit + Testcontainers IT), `openspec validate
  add-strategy --strict` и `openspec validate --specs --strict` зелёные; сверить
  сценарии дельты `strategy` с тестами
- [ ] 6.2 Синхронизировать основную спеку `strategy` с дельтой (новая
  capability), обновить глоссарий (фичи/стратегия), домен, `04-capability-map`,
  `05-nfr` при необходимости, `STATE.md` (зрелость `strategy` —
  `L3-implementable`, Gate 1, следующие сессии), сессию; коммит `spec:`

## Workflow follow-up

- Архивировать change `add-strategy` после реализации и синхронизации основной
  спеки.
- Проверить архивную копию (дельта, design, schema, tasks) и зелёный `openspec
  validate --specs --strict`.

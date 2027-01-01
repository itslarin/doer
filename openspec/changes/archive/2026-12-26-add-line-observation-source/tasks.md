# Tasks

## 1. Контракт и источник наблюдений
- [x] 1.1 `validate/hypothesis/application/LineObservationRule.kt`: `LineMatch`,
  `PlannedLineBet`, `LineRuleResult`, `LineObservationRule`,
  `LineMatchSource`.
- [x] 1.2 `validate/hypothesis/application/LineDropObservationRule.kt`: правило
  `line-drop` по параметрам `RES-02`, валидность котировок, `open`/`h1`/`close`,
  кандидат/компаратор, явные отказы без обязательных параметров.
- [x] 1.3 `validate/hypothesis/adapter/inbound/parquet/ParquetLineMatchSource.kt`:
  чтение `matches.parquet` (срез + `rest/`) через DuckDB JDBC, фильтр по
  `dataset` протокола, сортировка.
- [x] 1.4 `validate/hypothesis/adapter/inbound/parquet/LineObservationSource.kt`:
  `MarketLinePort.history` до `kickoff`, группировка по букмекеру, правило,
  `ObservationBatch`, PnL/`marketOutcome`/`closingOdds`, отказ для `AH`/иных OU.

## 2. Тесты
- [x] 2.1 `LineDropObservationRuleTest`: кандидат/компаратор, cutoff,
  невалидный overround, отсутствующий параметр.
- [x] 2.2 `LineObservationSourceTest`: `MarketLine` → `Observation`, PnL по
  счёту 90 минут, `closingOdds`, `EvaluateHypothesis.partition`, отсутствие
  результата, детерминированный `sourceVersion`.
- [x] 2.3 `ParquetLineMatchSourceTest`: полный набор 63 597 матчей
  (срез + `rest/`), фильтр по сезону/турниру, порядок.

## 3. Документы и процесс
- [x] 3.1 `docs/adr/ADR-0042-line-observation-source.md`; обновить
  `docs/STATE.md`, `docs/04-capability-map.md`,
  `docs/research/hypothesis-evaluation.md`, `docs/sessions/2026-12-26-57-line-observation-source.md`.
- [x] 3.2 Синхронизировать `REQ-VALIDATE-012…013` в
  `openspec/specs/validate/spec.md`; change архивировать.

## 4. Проверки
- [x] 4.1 `mvn -q test -Dtest="com.example.doer.validate.hypothesis.application.LineDropObservationRuleTest,com.example.doer.validate.hypothesis.adapter.inbound.parquet.LineObservationSourceTest,com.example.doer.validate.hypothesis.adapter.inbound.parquet.ParquetLineMatchSourceTest"` — зелёный.
- [x] 4.2 `mvn verify` — зелёный (unit + IT).
- [x] 4.3 `openspec validate --specs --strict`; сверка «документ ↔ репозиторий»;
  коммит сессии 57.

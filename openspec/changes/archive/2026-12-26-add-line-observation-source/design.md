# Design: add-line-observation-source

## Context
См. `proposal.md` и `ADR-0042`. `ADR-0041` добавил `MarketLinePort` и
`ParquetMarketLineAdapter`; `ADR-0040` — `ObservationSource` и
`EvaluateHypothesis`. Не хватает адаптера, который получает линии через порт,
события/результаты из `data/archive-movement/matches.parquet` и применяет
исследовательское правило до формирования `ObservationBatch`.

## Goals / Non-Goals
**Goals:**
- `LineObservationSource`, работающий через `MarketLinePort` (без прямого
  чтения `odds_*` Parquet в источнике).
- `ParquetLineMatchSource` для событий/результатов архива с фильтром по
  `dataset` протокола.
- Первое правило `LineDropObservationRule` с явными обязательными параметрами
  протокола и компаратором без drop.
- Детерминированное отображение в `Observation`/`ObservationBatch`, OOS и
  `EvaluateHypothesis` не меняются.

**Non-Goals:**
- Расширение `Market`/`EvaluateHypothesis` на `AH` и произвольные тоталы.
- Новое хранилище/кэш, live-адаптер, изменение протокола/схемы, Gate M1,
  `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`, `ReplayRunner`.
- Новая гипотеза/доказательство: адаптер только строит наблюдения; проверка
  новой гипотезы — после пре-регистрации на неиспользованных данных.

## Decisions
1. **Разделение портов.** `LineObservationSource` зависит от `MarketLinePort`
   и `LineMatchSource`; `ParquetLineMatchSource` — единственный адаптер чтения
   `matches.parquet` (DuckDB JDBC, корень + `rest/`). Линии читаются только
   через порт, поэтому live-API-адаптер подключается без изменения источника.
2. **Контракт правила.** `LineObservationRule` получает `HypothesisProtocol`,
   `LineMatch` и `Map<BookmakerId, List<MarketLine>>` (тики уже в
   хронологическом порядке), возвращает `LineRuleResult` с
   `PlannedLineBet` для кандидата и компаратора. `PlannedLineBet` несёт
   `MarketLine`, выбор, полный `closingOdds` и `stake`.
3. **Отображение в `Observation`.** `eventId=fixtureId`; `season`,
   `tournament`, `league` из `LineMatch`; `market` только `X1X2`/`OU_2_5`
   (`line=2.5`); `closingOdds` — из правила; `strategyProbability=null`;
   `settled` по наличию `homeGoals`/`awayGoals`; `won`/`marketOutcome` по
   счёту 90 минут; PnL `stake*(odds−1)` или `−stake`; без результата `0`.
4. **Правило `LineDropObservationRule`.** Параметры протокола — ключи
   `RES-02` (см. `REQ-VALIDATE-013`); `open` — первый валидный тик, `h1` —
   последний валидный ≤ `kickoff − minutes`, `close` — последний валидный.
   Валидность: все три коэффициента `> odds_min_exclusive`, overround
   `1/home + 1/draw + 1/away` в открытом интервале
   `(overround_min_exclusive, overround_max_exclusive)`. Кандидат дополнительно
   требует drop; компаратор — нет.
5. **Детерминизм.** Матчи сортируются по `(kickoff, fixtureId)`, тики — по
   `(at, seq)` из порта; `sourceVersion` содержит `line-observation-v1`,
   имя правила, рынок, `protocol.id@version` и число матчей; `inputHash`
   считает существующий `EvaluateHypothesis.inputHash`.
6. **Альтернативы.** Встроить чтение Parquet в источник — отклонено (порт
   должен быть единственной границей линии); правило в домене — отклонено
   (домен оценивает готовые наблюдения); поддержать `AH` — отложено (нужно
   расширение `Market`/правил расчёта).

## Risks / Trade-offs
- Один `history`-запрос на матч: для полного `rest/` (40 001 матч) нужен
  будущий батч/кэш; контракт наблюдений от этого не зависит.
- Параметры правила — соглашение первого правила, не JSON-схема; новые
  правила объявляют их явно.
- `closingOdds` — последний тик того же букмекера, не Pinnacle-эталон;
  основная метрика гипотезы может быть `ROI_NET`; CLV Gate M1 не меняется.
- `FixtureId=match_id` — временная архивная идентичность до `CAP-CATALOG`.

## Migration Plan
Совместимое добавление адаптеров и тестов; `pom.xml` не меняется (DuckDB уже
добавлен в `ADR-0041`). Синхронизировать `REQ-VALIDATE-012…013` в
`openspec/specs/validate/spec.md`; обновить документы и сессию.

## Open Questions
- `Q-0046` (deferred): права/условия источников; не блокирует paper-адаптер.

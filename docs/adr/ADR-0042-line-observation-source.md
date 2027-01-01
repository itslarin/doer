---
id: ADR-0042
status: accepted
maturity: L3-implementable
updated: 2026-12-26
sources: [ADR-0040, ADR-0041, ADR-0013, ADR-0038, ADR-0039, sessions/2026-12-26-56-market-line-port, sessions/2026-12-26-57-line-observation-source]
open_questions: [Q-0046]
---
# ADR-0042: Источник наблюдений из рыночных линий для исследовательских гипотез

## Контекст
`ADR-0041` дал `MarketLinePort` (`latest`/`history`) и исторический
`ParquetMarketLineAdapter` для `data/archive-movement/`. Но слой гипотез
(`validate/hypothesis`) умел получать `ObservationBatch` только из
`ReplayObservationSource` (ставки `ReplayReport`); подключить линии к
`EvaluateHypothesis` было нечем. Пользователь выбрал следующий шаг: связать
`ParquetMarketLineAdapter` с `ObservationSource`/исследовательским слоем без
изменения Gate M1 и `EvaluateHypothesis`.

## Решение
1. **`LineObservationSource` (`validate/hypothesis/adapter/inbound/parquet`).**
   Реализует `ObservationSource`: для каждого события из `LineMatchSource`
   запрашивает `MarketLinePort.history(market, from=EPOCH, to=kickoff)`,
   группирует тики по букмекеру, передаёт правило `LineObservationRule` и
   превращает `PlannedLineBet` в `Observation`. `eventId=fixtureId`,
   `marketOutcome` по счёту 90 минут, `pnl = stake*(odds-1)` при победе и
   `-stake` при поражении; без результата `settled=false`, `won=null`, `pnl=0`.
   Компаратор передаётся в `ObservationBatch.comparator`; `sourceVersion`
   детерминирован (`line-observation-v1:rule=...:market=...:protocol=...`).
2. **`LineMatchSource`/`ParquetLineMatchSource`.** Источник событий и
   результатов читает `matches.parquet` из корня `data/archive-movement/` и
   `rest/` через DuckDB JDBC, фильтрует по `dataset.seasons`,
   `dataset.tournaments`, `dataset.league` (`comp_key`), сортирует по
   `(kickoff, fixtureId)`; `FixtureId` = архивный `match_id`. Нового хранилища
   нет.
3. **Правило `LineDropObservationRule`.** Первое правило гипотез движения линии
   (параметры протокола `RES-02`): группа `(match_id, bookmaker)`, валидность
   котировки (`odds > odds_min_exclusive`, overround в открытом интервале),
   `open` — первый валидный тик, `h1` — последний валидный тик не позже
   `kickoff − snapshot_h1_minutes_before_kickoff`, `close` — последний валидный
   тик. Кандидат: `h1.side ∈ [h1_min, h1_max]` и
   `open.side − h1.side ≥ drop_min − epsilon`; компаратор — те же группы в
   диапазоне без drop. Обязательные параметры: `market=X1X2`, `side`,
   `h1_min`, `h1_max`, `drop_min`,
   `snapshot_h1_minutes_before_kickoff`, `odds_min_exclusive`,
   `overround_min_exclusive`, `overround_max_exclusive`, `epsilon`, `stake`;
   отсутствие параметра — явный отказ. Правило не меняет схему протокола.
4. **Границы.** `Observation`/`EvaluateHypothesis` поддерживают только
   `X1X2` и `OU_2_5` (`line=2.5`); `AH` и другие линии явно отвергаются.
   `GateM1`, `PolicyCertificate`, `RunValidation`, `ReplayObservationSource`,
   `Market`, `ArchiveRunCli`, `ReplayRunner` не меняются. Новые гипотезы
   проверяются на данных, не использованных для их выбора; сам адаптер
   доказательств не создаёт.

## Рассмотренные альтернативы
- **Расширить `ReplayObservationSource`.** Отклонено: он строит наблюдения из
  ставок replay-стратегии и `ReplayReport`, а не из тиковой истории линий.
- **Встроить чтение Parquet прямо в `LineObservationSource`.** Отклонено:
  источник должен зависеть от `MarketLinePort` (`ADR-0041`), чтобы будущий
  live-API-адаптер подключался без изменения исследовательского слоя.
- **Сделать правило частью домена `EvaluateHypothesis`.** Отклонено: домен
  оценивает уже готовые наблюдения; правило выбора ставки — исследовательская
  политика, вынесенная в `LineObservationRule`.
- **Поддержать `AH`/все тоталы в `Observation`.** Отклонено на этом срезе:
  `Market` MVP-0 ограничен `X1X2`/`OU_2_5`, расширение меняет домен и
  валидацию; порт по-прежнему отдаёт сырые `AH`/`OU`.

## Риски и компромиссы
- `LineObservationSource` делает один `history`-запрос порта на матч; для
  полного 40 000 матчей `rest/` может потребоваться батч/кэш за портом —
  отдельная оптимизация, контракт наблюдений от неё не зависит.
- Параметры `LineDropObservationRule` — соглашение первого правила, а не
  формальная схема `rule.parameters`; новые правила должны явно объявлять свои
  параметры и отказывать при отсутствии обязательных.
- `FixtureId = match_id` — временная архивная идентичность до маппинга
  `CAP-CATALOG`; `Q-0046` (права/условия источников) остаётся deferred.
- `closingOdds` в наблюдении — последний валидный тик выбранного букмекера;
  это не эталон Pinnacle для Gate M1/CLV; первичная метрика гипотезы может быть
  `ROI_NET`.

## Где реализовано/обеспечено
- Источник: `src/main/kotlin/com/example/doer/validate/hypothesis/adapter/inbound/parquet/LineObservationSource.kt`,
  `ParquetLineMatchSource.kt`.
- Контракт правила/события: `src/main/kotlin/com/example/doer/validate/hypothesis/application/LineObservationRule.kt`;
  правило: `LineDropObservationRule.kt`.
- Тесты: `LineDropObservationRuleTest.kt`, `LineObservationSourceTest.kt`,
  `ParquetLineMatchSourceTest.kt`.
- Спека/дельта: `openspec/specs/validate/spec.md` (`REQ-VALIDATE-012…013`) и
  change `openspec/changes/archive/2026-12-26-add-line-observation-source/`.
- Документы: `docs/STATE.md`, `docs/04-capability-map.md`,
  `docs/research/hypothesis-evaluation.md`,
  `docs/sessions/2026-12-26-57-line-observation-source.md`.
- Не менялись: `GateM1`, `PolicyCertificate`, `RunValidation`,
  `ArchiveRunCli`, `ReplayRunner`, `Market`, денежные capability, live-адаптеры.

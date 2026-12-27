# Design: add-basketball-totals-strategy

## Контекст
`ADR-0047`, `ADR-0048`, `Q-0056`; реализованный срез `MVP-0b` (сессия 65),
архив `data/basketball/odds-api-io-2025-26/` (963 события, 7 298 строк `Totals`,
6 450 на полуцелых линиях, 962 события с полуцелой линией). В архиве только
`closing_odds.csv` (последняя прематч-цена, `asOf=kickoff`); opening/истории
движения и более раннего прематча нет.

## Goals / Non-Goals
**Goals:** первый реальный PIT-расчёт вероятности баскетбольного тотала; проверка
на имеющихся кэфах без утечки результата; максимальное покрытие событий через
явную консенсусную входную цену; воспроизводимый отчёт `MVP-0b`.
**Non-Goals:** Gate M1/`PolicyCertificate`, live/реальные деньги, целые линии и
push-вероятность, периоды H1/Q1–Q4 (`Q-0055`), генерализация в общее ядро
(`Q-0054`), подгонка параметров под результат, классический CLV до закрытия
(в архиве нет более ранней цены).

## Decisions
### 1. Модель (вариант A, `Q-0056`)
- PIT-фичи: только завершённые матчи с `kickoff < kickoff(current)`, результат
  которых раскрыт к `asOf` через `BasketballFeedStore.result(..., asOf,
  settlement_offset_hours)`. Текущий/будущие матчи исключены.
- `leagueAvgTeam = leagueAverageTotal / 2` по всем доступным завершённым матчам
  к `asOf`; для команды — последние `window_matches` матчей:
  `avgFor = (sumPF + k×leagueAvgTeam)/(n+k)`,
  `avgAgainst = (sumPA + k×leagueAvgTeam)/(n+k)`; `k = shrinkage_matches`.
- `μ = ((avgForHome + avgAgainstAway)/2 + (avgForAway + avgAgainstHome)/2)
  × home_factor`; `P(OVER) = 1 − Φ((line − μ)/sigma)`,
  `P(UNDER) = 1 − P(OVER)`; Φ — приближение нормальной CDF (как в `GateM1`).
- Оцениваются только полуцелые линии `Totals` (без push-массы); при отсутствии
  истории/линии, `P ∉ (0,1)`, `edge < min_edge` — `null`. Сторона с
  максимальным `edge = p × consensusOdds − 1`.
- Альтернатива B (эмпирические остатки) отклонена для первого прогона: сложнее
  и риск переобучения; рыночный baseline отклонён как не самостоятельная модель.

### 2. Консенсусная входная цена (`MARKET_AVG`)
- Для события и `asOf` берутся `CLOSING`-`Totals`-котировки с полуцелой
  линией и полной 2-way котировкой (обе стороны у одного букмекера).
- Кандидат — линия; выбирается линия с максимальным числом различных букмекеров
  с полной 2-way котировкой; тай-брейк — минимальное расстояние до медианы
  доступных полуцелых линий, затем каноническая строка линии. Требуется
  `bookmakers ≥ min_consensus_bookmakers`.
- Цена стороны — равновесное среднее сырых decimal-коэффициентов всех книг на
  выбранной линии, scale 6 `HALF_UP`; источник — `BookmakerId("MARKET_AVG")`.
  Отсутствие подходящей линии — пропуск события; более ранний прематч не
  подменяется и не синтезируется. При `min_consensus_bookmakers=1` охват
  962/963 событий (у одного события только целые линии).
- Это синтетическая входная цена для исследовательского покрытия, а не
  исполнимая котировка книги; отчёт остаётся `research_only=true`.

### 3. Конфигурация, порт и интеграция
- `basketball-totals-strategy-config-v1`:
  `descriptor{name:"basketball-totals-pace-ou", version}`, `params`:
  `window_matches` (int ≥1), `shrinkage_matches` (int ≥0), `home_factor`
  (decimal >0), `sigma` (decimal >0), `min_edge` (decimal [0,1)),
  `min_consensus_bookmakers` (int ≥1); `additionalProperties=false`, без
  `produces_evidence` и дефолтов. Невалидная конфигурация отклоняется до
  загрузки архива/создания output-dir.
- `BasketballStrategyPort`: `priceSource: BookmakerId` и
  `entryPrice(fixtureId, market, selection, quotes, asOf): BasketballEntryPrice?`.
  Заглушка возвращает цену выбранного `quote_bookmaker`; новая стратегия —
  консенсус с `priceSource=MARKET_AVG`. `BasketballReplayRunner` берёт цену
  входа у стратегии, а не у отдельного `quoteBookmaker`; `LegIntent` и
  Ledger по-прежнему единые (`MarketKey`), бумажное исполнение по этой цене.
- `BasketballStrategyConfigs.decode(json)` выбирает кодек по
  `descriptor.name`: `stub-basketball-home-ml` — существующий
  `basketball-strategy-config-v1`; `basketball-totals-pace-ou` — новый
  `basketball-totals-strategy-config-v1`. В отчёте `quote_bookmaker` равен
  `strategy.priceSource` (`MARKET_AVG` для новой стратегии).
- `BasketballFeedFeatureSource` живёт в `basketball/strategy`, читает
  `BasketballFeedStore`; `BasketballTotalsPaceStrategy` получает
  `featureSource` и конфиг.

### 4. Первый прогон (явные параметры до запуска)
`window_matches=10`, `shrinkage_matches=5`, `home_factor=1.0`,
`sigma=20.0`, `min_edge=0.05`, `min_consensus_bookmakers=1`;
`settlement_offset_hours=48`, `fixed-flat-fraction=0.005`, банкролл 300 000,
genesis 2025-12-01. Параметры не подбираются по результату; отчёт помечается
исследовательским (`gate_m1_evidence=false`, `certificate=null`). Для вывода о
крае нужна отдельная пре-регистрация протокола и OOS-разбиение (`ADR-0040`).

## Варианты и трейдоффы
| Выбор | Выбран | Альтернативы |
|---|---|---|
| Модель тотала | A: PIT-средние + нормальное распределение | B: эмпирические остатки; C: рыночный consensus floor |
| Входная цена | консенсус `MARKET_AVG` на линии с максимумом книг (`min=1`) | один букмекер (меньше охват); fallback-порядок (смешивает источники) |
| Линии | только полуцелые | целые с приближением push-массы (сложнее/неточно) |
| Параметры | явный конфиг, фиксированы до прогона | подбор по сетке (переобучение без OOS) |

## Риски
- Нормальное приближение и фиксированная `sigma` огрубляют вероятность;
  результат — исследовательский пилот, не доказательство края.
- Синтетическая консенсусная цена завышает исполнимость/ROI относительно одной
  книги; это осознанно и отражено в отчёте/README.
- Без opening-линии классический CLV недостижим; используется существующий
  исследовательский консенсусный CLV против закрытия.

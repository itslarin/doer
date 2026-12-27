---
id: ADR-0048
status: accepted
maturity: L2-specified
updated: 2026-12-27
sources: [ADR-0047, Q-0056, Q-0052, Q-0051, ADR-0040, sessions/2026-12-27-65-apply-mvp0b, sessions/2026-12-27-66-basketball-totals-strategy]
open_questions: [Q-0054, Q-0055]
---
# ADR-0048: Баскетбольная стратегия тотала — PIT-темп и консенсусная входная цена

## Контекст
`Q-0056` оставлял содержательную баскетбольную стратегию `MVP-0b` открытой:
change `add-mvp0b-basketball` реализовал только контракт, явный конфиг и
заглушку `stub-basketball-home-ml`. В архиве Odds-API.io 2025-26 есть только
`closing_odds.csv` (последняя прематч-цена, `asOf=kickoff`), без opening/
истории движения; `Totals` — 7 298 строк на 963 события, 6 450 строк на
полуцелых линиях, 848 на целых; у 962 из 963 событий есть хотя бы одна
полуцелая линия; покрытие книг на выбранной линии обычно 3–9.

## Решение
1. **Первый выбор — вариант A (`Q-0056` закрыт):** PIT-модель средних очков
   команд + нормальное распределение тотала. Фичи строятся только из
   завершённых матчей, результат которых раскрыт к `asOf` с учётом
   `settlement_offset_hours`; текущий и будущие матчи исключены.
   `avgFor`/`avgAgainst` команд за `window_matches` сглаживаются
   `shrinkage_matches` к среднему лиги, ожидаемый тотал
   `μ = ((avgForHome + avgAgainstAway)/2 + (avgForAway + avgAgainstHome)/2)
   × home_factor`; `P(OVER) = 1 − Φ((line − μ)/sigma)`, `P(UNDER) = 1 − P(OVER)`.
   Первый срез стратегии оценивает только полуцелые линии `Totals`
   (`Q-0055` не расширяется).
2. **Консенсусная входная цена для максимального покрытия.** Для каждого
   события выбирается полуцелая линия `Totals` с наибольшим числом букмекеров
   с полной 2-way котировкой (тай-брейк — ближе к медиане линий, затем
   каноническая строка), `min_consensus_bookmakers` задаётся явно (в первом
   прогоне 1 — охват 962/963 событий). Входная цена `OVER`/`UNDER` —
   равновесное среднее сырых десятичных коэффициентов букмекеров на этой
   линии (scale 6, HALF_UP); источник помечается `MARKET_AVG`. Более раннего
   прематча в архиве нет: если линии у события нет, ставка пропускается;
   консенсус не подменяется фиктивным «кикофф-прематчем».
3. **Явная конфигурация и контракт.** `basketball-totals-strategy-config-v1`
   (`basketball-totals-strategy-config.schema.json`) требует
   `descriptor{name,version}` и параметры `window_matches`,
   `shrinkage_matches`, `home_factor`, `sigma`, `min_edge`,
   `min_consensus_bookmakers`; дефолтов и `produces_evidence` нет.
   `BasketballStrategyPort` расширяется `priceSource` и `entryPrice`;
   раннер берёт цену входа у стратегии (а не у одиночного букмекера).
4. **Границы.** Стратегия реальная (`producesEvidence=true`), но отчёт
   `MVP-0b` остаётся исследовательским: `gate_m1_evidence=false`,
   `certificate=null`; это не Gate M1 и не `PolicyCertificate`. Закрытие
   `Q-0056` не отменяет `Q-0054` (генерализация после обзора) и `Q-0055`
   (периоды/четвертные линии). Начальные параметры прогона фиксируются в
   конфиге до запуска: `window_matches=10`, `shrinkage_matches=5`,
   `home_factor=1.0`, `sigma=20.0`, `min_edge=0.05`,
   `min_consensus_bookmakers=1`; подгонка под результат в этом срезе не
   выполняется, для вывода о крае нужна отдельная пре-регистрация (`ADR-0040`)
   и OOS-разбиение.

## Компромиссы
- Нормальное приближение и фиксированная `sigma` грубы для баскетбольного
  тотала; модель проверяет гипотезу PIT-темпа, а не заявляет точную
  вероятностную калибровку.
- Среднее сырых кэфов — синтетическая входная цена, а не исполнимая котировка
  конкретной книги; это осознанный компромисс ради покрытия по просьбе
  пользователя, результат помечен исследовательским.
- Консенсусный CLV на том же закрытии не является классическим CLV до
  закрытия; отчёт `MVP-0b` уже это фиксирует.

## Где реализовано/обеспечено
- Change `add-basketball-totals-strategy` (сессия 66): `basketball/strategy`
  (`BasketballTotalsPaceConfig`, `BasketballTotalsPaceStrategy`,
  `BasketballConsensusTotalsSelector`, `BasketballFeedFeatureSource`),
  `BasketballStrategyPort.priceSource/entryPrice`, поддержка в
  `BasketballReplayRunner`/`BasketballArchiveRunner`/`BasketballArchiveRunCli`,
  схема `design/basketball-totals-strategy-config.schema.json`.
- Change архивирован: `openspec/changes/archive/2026-12-27-add-basketball-totals-strategy/`;
  спека `basketball-strategy` синхронизирована (`REQ-BASKETBALL-STRATEGY-001`
  MODIFIED, `003…005` ADDED).
- Paper-прогон на `data/basketball/odds-api-io-2025-26/`:
  `data/basketball/runs/2026-12-27T04-09-27Z/` — 626 ставок, ROI −9.23%,
  CLV Shin −0.0553 / proportional −0.0554 (n=623), 3 ставки вне CLV,
  `gate_m1_evidence=false`, `certificate=null`; тесты
  `BasketballTotalsStrategyTest`; `mvn clean verify` — 425 unit + 15 IT,
  `openspec validate --specs --strict` — 14 passed. Gate M1/Pinnacle/
  `PolicyCertificate`/live не меняются.

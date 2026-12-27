---
id: SESSION-2026-12-27-66
status: reviewed
maturity: L2-specified
updated: 2026-12-27
sources: [STATE, ADR-0047, ADR-0048, Q-0056, Q-0052, Q-0051, Q-0054, Q-0055, sessions/2026-12-27-65-apply-mvp0b]
open_questions: [Q-0054, Q-0055]
---

# 2026-12-27 · 66 — баскетбольная стратегия тотала `basketball-totals-pace-ou`

**Цель сессии:** закрыть `Q-0056` первым реальным PIT-расчётом вероятности
баскетбольного тотала и проверить его на имеющихся closing-кэфах; по выбору
пользователя — модель A (PIT-средние очков + нормальное распределение) и
консенсусная входная цена для максимального охвата матчей.
**Exit:** change `add-basketball-totals-strategy` реализован и архивирован;
`ADR-0048`, `Q-0056` closed, `STATE.md`/спеки/сессия обновлены;
`mvn clean verify` и `openspec validate --specs --strict` зелёные; paper-прогон
сохранён в `data/basketball/runs/`; Gate M1/`PolicyCertificate`/live не
затронуты.

## Решили / реализовали

- **Модель (`Q-0056` closed, `ADR-0048`).** `basketball-totals-pace-ou`:
  PIT-фичи только из завершённых матчей с `kickoff < kickoff(current)`,
  результат которых раскрыт к `asOf` с учётом `settlement_offset_hours`;
  `leagueAvgTeam = leagueAverageTotal / 2`; для команды —
  `avgFor = (sumPF + k×leagueAvgTeam)/(n+k)`, `avgAgainst = (sumPA + k×leagueAvgTeam)/(n+k)`,
  `k = shrinkage_matches`;
  `μ = ((avgForHome + avgAgainstAway)/2 + (avgForAway + avgAgainstHome)/2) × home_factor`;
  `P(OVER) = 1 − Φ((line − μ)/sigma)`, `P(UNDER) = 1 − P(OVER)`.
  Оцениваются только полуцелые линии `Totals` (без push-массы); сторона с
  максимальным `edge = p × consensusOdds − 1 ≥ min_edge`; иначе `null`.
- **Консенсусная входная цена.** Для события выбирается полуцелая линия
  `Totals` с максимумом различных букмекеров с полной 2-way котировкой
  (тай-брейк — ближе к медиане линий, затем каноническая строка), требуется
  `min_consensus_bookmakers`; входная цена стороны — равновесное среднее сырых
  decimal-кэфов на линии (scale 6 HALF_UP), источник `MARKET_AVG`. Более
  раннего прематча в архиве нет; при отсутствии подходящей линии ставка
  пропускается. При `min_consensus_bookmakers=1` охват — 962/963 событий
  (у одного события только целые линии). Это синтетическая цена для
  исследовательского покрытия, а не исполнимая котировка книги.
- **Конфиг/порт/интеграция.** `basketball-totals-strategy-config-v1`
  (`design/basketball-totals-strategy-config.schema.json`): явные
  `descriptor{name,version}` + `params` (`window_matches`, `shrinkage_matches`,
  `home_factor`, `sigma`, `min_edge`, `min_consensus_bookmakers`), без
  дефолтов/`produces_evidence`; `BasketballStrategyPort` расширен
  `priceSource`/`entryPrice`, заглушка и раннер обновлены, `BasketballStrategyConfigs`
  выбирает кодек по `descriptor.name`, раннер/CLI берут цену входа у стратегии,
  в отчёте `quote_bookmaker=MARKET_AVG` для тотала. `BasketballFeedFeatureSource`
  и `BasketballConsensusTotalsSelector` — в `basketball/strategy`.
- **Первый прогон (явные параметры до запуска, без подгонки):**
  `window_matches=10`, `shrinkage_matches=5`, `home_factor=1.0`,
  `sigma=20.0`, `min_edge=0.05`, `min_consensus_bookmakers=1`;
  offset 48 ч, `fixed-flat-fraction=0.005`, банкролл 300 000.
  Сохранён в `data/basketball/runs/2026-12-27T04-09-27Z/`: 963 события,
  626 ставок `Totals` (только полуцелые линии, все settled: WON 301 / LOST 325 /
  PUSH 0), turnover 939 000.00, P&L −86 669.48, ROI **−9.23%**;
  исследовательский CLV `TOTALS`: Shin −0.0553 / proportional −0.0554
  (n=623; 3 ставки без группы ≥3 книг исключены только из CLV), знаки
  совпадают; `research_only=true`, `gate_m1_evidence=false`,
  `certificate=null`. Отрицательный результат зафиксирован как есть;
  для вывода о крае нужна отдельная пре-регистрация/OOS (`ADR-0040`).
- **Спеки/архив.** `openspec archive add-basketball-totals-strategy` →
  `2026-12-27-add-basketball-totals-strategy`; `basketball-strategy` обновлена
  (`REQ-BASKETBALL-STRATEGY-001` MODIFIED, `003…005` ADDED);
  `Q-0056` закрыт, `Q-0054`/`Q-0055` deferred.

## Проверки

- `mvn clean verify` — **425 unit + 15 IT, 0 failures/errors**, BUILD SUCCESS.
- `openspec validate --specs --strict` — 14 passed, 0 failed.
- Новые тесты `BasketballTotalsStrategyTest`: явный конфиг/отказ, консенсус
  (модальная линия, средние кэфы, min книг, целые линии), формула/выбор стороны/
  min_edge, PIT-граница offset/текущий-будущий матч, реальный архивный прогон
  (626 ставок, только полуцелые линии, `MARKET_AVG`, `research_only`,
  `certificate=null`). Обновлены существующие тесты под новый порт/раннер.
- Реальный прогон подтвердил: 626 ставок, ROI −9.23%, CLV отрицательный по
  обоим методам, 3 ставки без консенсусной группы ≥3 книг остались в ROI;
  1 строка архива в карантине (overround < 1.0); атрибуция CC BY 4.0 в отчётах
  сохранена.
- Инварианты: Gate M1/Pinnacle/`PolicyCertificate`/футбольные прогоны не
  ослаблены; баскетбольный сертификат не выдаётся; live-адаптеров нет
  (`ADR-0013`); второй risk-гейт/Ledger не создан; `pom.xml`/миграции не
  менялись.

## Отложили

- `Q-0054` — остальная генерализация после обзора (deferred).
- `Q-0055` — H1/Q1–Q4 и четвертные линии/`HALF_WIN`/`HALF_LOSS` (deferred
  до free/open-архива с периодами).
- Целые линии `Totals` (push-вероятность) и подбор параметров/гипотеза с
  пре-регистрацией и OOS-разбиением — не входили в этот срез; при желании
  продолжить исследование нужен отдельный протокол (`ADR-0040`).

## Следующий шаг

Сессия 67: направление не выбрано — либо пре-регистрация/OOS-проверка
гипотезы тотала (с фиксированными параметрами и разбиением по датам), либо
следующий срез/вопрос из `STATE.md`/`questions.md` (`Q-0054`/`Q-0055`
deferred). Режим AL-1 paper, live-адаптеров нет (`ADR-0013`), Gate M1 не
пройден.

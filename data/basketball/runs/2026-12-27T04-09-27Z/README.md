# Paper-прогон `MVP-0b` (тотал) — 2026-12-27T04-09-27Z

- Стратегия: `basketball-totals-pace-ou` v0 (`producesEvidence=true`);
  параметры в `strategy-config.json`: `window_matches=10`,
  `shrinkage_matches=5`, `home_factor=1.0`, `sigma=20.0`, `min_edge=0.05`,
  `min_consensus_bookmakers=1`.
- Входная цена: консенсус `Totals` (полуцелая линия с максимумом книг,
  равновесное среднее сырых decimal-кэфов), источник `MARKET_AVG`; более
  раннего прематча в архиве нет (используется `CLOSING` с `asOf=kickoff`).
- Конституция: `constitution.json` (`allowed_markets`: `basketball:totals:ft:*`);
  политика `fixed-flat-fraction` v1, `fraction_of_available=0.005`; счёт
  `basketball-totals-1`, банкролл 300 000, genesis 2025-12-01; offset 48 ч,
  bootstrap seed 0 / 100 реплик.
- Источник данных: `data/basketball/odds-api-io-2025-26/` (Odds-API.io 2025-26
  v1.1.0, CC BY 4.0; атрибуция в `ATTRIBUTION.md`).
- Ключевые числа: 963 события, 626 paper-ставок по `Totals` (только полуцелые
  линии, все settled, WON 301 / LOST 325 / PUSH 0), turnover 939 000.00,
  P&L −86 669.48, ROI −9.23%; исследовательский CLV `TOTALS`: Shin −0.0553,
  proportional −0.0554 (n=623; 3 ставки без группы ≥3 книг исключены из CLV),
  знаки совпадают; 1 строка карантина (overround < 1.0).
- Отчёт явно исследовательский: `research_only=true`, `gate_m1_evidence=false`,
  `certificate=null`; это не Gate M1 и не `PolicyCertificate`. Параметры не
  подбирались под результат; для вывода о крае нужна отдельная пре-регистрация
  и OOS-разбиение (`ADR-0040`). `Q-0056` закрыт как выбор модели/цены.

# Paper-прогон `MVP-0b` — 2026-12-27T03-44-37Z

- Стратегия: заглушка `stub-basketball-home-ml` v0 (`producesEvidence=false`),
  `quote_bookmaker=Bet365`; параметры — `strategy-config.json`.
- Конституция: `constitution.json` (`allowed_markets`: `basketball:ml:ft`,
  `basketball:spread:ft:*`, `basketball:totals:ft:*`); политика сайзинга —
  `fixed-flat-fraction` v1, `fraction_of_available=0.005`; счёт
  `basketball-paper-1`, банкролл 300 000, genesis 2025-12-01; settlement offset 48 ч,
  bootstrap seed 0 / 100 реплик.
- Источник: `data/basketball/odds-api-io-2025-26/` (Odds-API.io Historical
  Closing Odds Sample 2025-26 v1.1.0, CC BY 4.0; атрибуция в `ATTRIBUTION.md`).
- Ключевые числа: 963 события NBA, 919 paper-ставок (все `ML`, ставка 1 500),
  settled 919 (WON 509, LOST 410, PUSH 0), turnover 1 378 500.00, P&L −83 370.00,
  ROI −6.05%; консенсусный CLV `ML`: Shin −0.0501, proportional −0.0418
  (n=917; 2 ставки без группы ≥3 книг исключены только из CLV), знаки совпадают;
  1 строка карантина (overround < 1.0).
- Отчёт явно исследовательский: `research_only=true`, `gate_m1_evidence=false`,
  `certificate=null`; это не Gate M1 и не `PolicyCertificate`. Заглушка не
  проверяет гипотезу/край (содержательная стратегия — `Q-0056`).
- Сырьё в версии не дублируется: `sha256sums.txt` и исходные файлы лежат в
  `data/basketball/odds-api-io-2025-26/`.

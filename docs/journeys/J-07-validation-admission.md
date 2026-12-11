---
id: J-07
status: draft
maturity: L1-outlined
updated: 2026-12-10
open_questions: [Q-0006, Q-0014, Q-0021]
---
# J-07 Валидация и допуск

**Триггер:** новая или изменённая Strategy / StakingPolicy перед live.
**Шаги:** backtest на истории → out-of-sample и walk-forward → поправка на множественное
тестирование → Monte Carlo / block-bootstrap сайзинга → стресс при ROI = 0 и ROI = −2% →
метрики: P(ruin), P(просадка > X), максимальная требуемая ставка, CVaR → `PolicyCertificate`.
**Результат:** допуск к live либо отказ с числами. В paper допуск не требуется.
**Альтернативы:** сертификат недействителен при смене версии политики, конституции или банкролла.
**Gate M1:** реальные деньги только после доказанного ROI out-of-sample + форвард-теста.

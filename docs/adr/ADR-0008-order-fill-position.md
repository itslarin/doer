---
id: ADR-0008
status: accepted
maturity: L1-outlined
updated: 2026-12-15
sources: [S1, Q-0010, Q-0018]
supersedes: []
---
# ADR-0008: Order/Fill/Position + append-only Ledger

В контексте перехода от back-only к биржевым/on-chain площадкам (unmatched, частичные
исполнения, будущие lay/cash-out), мы решили: пари — не факт, а жизненный цикл
(Order → Fill* → Position), Ledger — append-only поток событий, проекции
(Bankroll/Exposure/Reserved/Available/Position) выводятся свёрткой. Переход к lay и
торговле позицией = новые типы событий, не миграция схемы. Приняли: два понятия денег
available/reserved усложняют сайзинг; метрика fill rate обязательна.

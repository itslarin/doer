---
id: J-01
status: draft
maturity: L1-outlined
updated: 2026-12-10
---
# J-01 Автономный цикл

**Триггер:** расписание сканирования в режиме AL-3 (paper или live).
**Шаги:** поиск возможностей → SignalAssessment → решение о композиции → IntentAssessment
→ StakingPolicy от Available → Constitution → BetDecision → Order → Fill → Position.
**Результат:** позиция открыта либо отказ с причиной; всё отражено в Ledger.
**Альтернативы:** отказ по EV; отказ по лимиту; ордер не сматчился → резерв освобождён;
частичное исполнение → пересчёт экспозиции (`Q-0020`).
**Участие человека:** нет.

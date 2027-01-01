---
id: GLOSSARY-STAKING
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [ADR-0007, ADR-0027, ADR-0049]
open_questions: [Q-0014, Q-0058]
---

# Глоссарий: `CAP-STAKING` (размер ставки)

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `StakingPolicy` | Политика размера ставки | Плагин определения размера ставки: сколько поставить. Класс политики не ограничен (включая мартингейл). Версия для каждого счёта с дескриптором (имя, версия) и явными параметрами без значений по умолчанию; `flat-fraction` — доля текущего `available`, `fixed-flat-fraction` — доля первоначального размера счёта (`initialBankroll`), `lower-fixed-flat-fraction`/`upper-fixed-flat-fraction` — минимум/максимум текущего `available` и стартового размера (`ADR-0027`); нет активной политики — `POLICY_NOT_CONFIGURED`; допуск к реальному режиму (`live`) — операционный (`ADR-0049`, `Q-0058`), в текущей бумажной сборке проверяется `PolicyCertificate` (`ADR-0007`, `ADR-0027`) | `flat-fraction` с `fraction_of_available = 0.015`; `fixed-flat-fraction` с долей `0.01`; `lower-fixed-flat-fraction` и `upper-fixed-flat-fraction` |

## Открытые вопросы

`Q-0014` — пороги допуска политик; `Q-0058` — критерии операционного
live-допуска и режимы live.

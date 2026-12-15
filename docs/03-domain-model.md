---
id: DOMAIN
status: draft
maturity: L1-outlined
updated: 2026-12-15
sources: [GLOSSARY, S1]
open_questions: [Q-0015, Q-0019, Q-0020, Q-0021]
---

# Модель домена

## Связи
```
Publication <-> N:N <-> Signal  (evidence; primary = первая публикация)
Signal -> 1..N Leg, 0..N Condition
Source -> N Signal (track record)

Strategy: 1..N Signal -> BetIntent (1..N Leg)
SignalAssessment (по каждому Signal, независимо)
        -> решение о композиции -> IntentAssessment (по BetIntent целиком)
        -> StakingPolicy (размер от Available)
        -> RiskConstitution (обрезка/отказ)
        -> BetDecision -> Order -> Fill* -> Position
```

## Агрегаты и границы консистентности
| Агрегат | Владеет | Инварианты |
|---|---|---|
| `Signal` | условия, evidence, состояние | оригинал неизменяем; переходы монотонны; TTL обязателен |
| `BetIntent` | ноги, ссылки на Signal | ног ≥ 1; поля размера ставки не существует |
| `Order` | Fill, резерв | размер ≤ Available на момент размещения; Σ fills ≤ запрошено; резерв освобождается в терминальном состоянии |
| `Catalog` | Event/Market/Selection/PriceQuote/Result | типы рынков venue-specific |
| Конфигурация | Strategy, StakingPolicy, Constitution, Detector | версионируются; ослабление лимитов только с задержкой |

`Bankroll`, `Exposure`, `Available`, `TrackRecord`, `Position` — **проекции**, не мутабельные сущности.

## Жизненные циклы

**Signal**
```
RECEIVED -> PARSED -> RESOLVED -> ASSESSED -> { INCLUDED | REJECTED | EXPIRED }
                  \-> OPERATOR_PENDING -> RESOLVED | EXPIRED
       \-> MERGED (совпал ключ дедупа: evidence добавлен к существующему Signal)
EXPIRED достижимо из любого нетерминального состояния
```

**Order**
```
PLACED -> { UNMATCHED | PARTIALLY_MATCHED | MATCHED | CANCELLED | EXPIRED | REJECTED }
терминальные: MATCHED, CANCELLED, EXPIRED, REJECTED
```

**Position**
```
MVP:  OPEN -> { SETTLED | VOID }
later: PARTIALLY_CLOSED, CLOSED (lay / cash-out, ADR-0008)
```

## События Ledger (append-only)
`ENVELOPE_OPENED` (genesis; ровно один на систему — конверт глобальный, ADR-0006),
`FUNDS_ALLOCATED`, `FUNDS_RETURNED`,
`FUNDS_RESERVED`, `FUNDS_RELEASED`,
`ORDER_PLACED`, `ORDER_PARTIALLY_FILLED`, `ORDER_FILLED`, `ORDER_CANCELLED`, `ORDER_EXPIRED`,
`POSITION_SETTLED`, `POSITION_VOIDED`, `FEE`, `WITHDRAWAL`.

`FUNDS_ALLOCATED`/`FUNDS_RETURNED` — перетоки между субсчетами площадок внутри конверта
(сумму конверта не меняют); типы объявлены в словаре (`Model.kt`), продюсер появится
со второй площадкой (ADR-0014). `WITHDRAWAL` — вывод из оборота, отдельный смысл.

**Типа `DEPOSIT` не существует.** Закрытый конверт (`ADR-0006`) обеспечивается отсутствием
события пополнения, а не проверкой в коде. Bankroll = fold(события).

Порядок записей: `commit_seq` — штамп фиксации БД, присваивается под блокировкой
единственной строки-якоря `ledger_envelope_anchor` без денежных полей (`FOR UPDATE`,
ADR-0016); личность события — uuidv7 из приложения (`ADR-0016`).
`Bankroll = fold(события)` — свёртка именно по `commit_seq`,
глобально; порядки внутри venue — её ограничения.

## Правила, вынесенные из S1
1. Дедуп — по смыслу, после entity resolution. Ошибка разрешения ломает и дедуп, и экспозицию (`R-08`).
2. `SOURCE_CONSENSUS` считает различных авторов, не публикации.
3. ROI рекомендации считается по цене на момент **первой** публикации.
4. Композиция может как создавать ценность (коррелированные ноги недооценены оператором),
   так и уничтожать (плохая цена экспресса). Пересчёт обязателен.
5. Атрибуция: Source отвечает за рекомендацию, Strategy — за композицию и сайзинг.
   Отказ на уровне композиции не портит статистику источника.
6. Независимость сигналов ≠ независимость экспозиции. Лимит на событие обязателен.

## Категории track record
`WON` / `LOST` / `NOT_ACTIONABLE` (условие по цене не выполнено — **не убыток**) /
`UNRESOLVED` (истёк TTL или ушёл к оператору).

## Конституция — состав потолков (значения → Q-0014)
максимальная ставка % от Available; экспозиция на событие; просадка за день/неделю;
число одновременных ордеров; разрешённые площадки и рынки; потолок P(ruin) для допуска политики.

## Слои размещения правил (ADR-0009)
`Detector` обнаруживает → `Policy/Strategy` решает → `Constitution` лимитирует числами.
Ядро не содержит запретов на классы поведения.
Реакции на `OPPOSING_EXPOSURE` в MVP: {пропустить, уменьшить, принять обе}.
Хеджирование появится с lay/cash-out без изменения ядра.

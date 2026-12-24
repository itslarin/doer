---
id: DOMAIN
status: draft
maturity: L1-outlined
updated: 2026-12-24
sources: [GLOSSARY, S1, ADR-0017, ADR-0018, ADR-0019]
open_questions: [Q-0015, Q-0019, Q-0020, Q-0021, Q-0035, Q-0036]
---

# Модель домена

## Связи
```
Account 1 --- 1 EnvelopeOpened (genesis)        Account 1 --- N Order / Fill / Position / LedgerEvent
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
| `Account` | своя граница изоляции: genesis, конфигурация, статус | ровно один `EnvelopeOpened` на счёт; денежных полей нет — сумма только в событии; пополнение и перевод между счетами невыразимы; исчерпание = останов счёта; счетов может быть произвольно много одновременно; новый счёт — только холодной операцией с отдельной ролью открытия и барьерами (`ADR-0018`, `ADR-0019`) |
| `Signal` | условия, evidence, состояние | оригинал неизменяем; переходы монотонны; TTL обязателен |
| `BetIntent` | ноги, ссылки на Signal | ног ≥ 1; поля размера ставки не существует |
| `Order` | Fill, резерв | размер ≤ Available счёта на момент размещения; Σ fills ≤ запрошено; резерв освобождается в терминальном состоянии |
| `Catalog` | Event/Market/Selection/PriceQuote/Result | типы рынков venue-specific |
| Конфигурация | Strategy, StakingPolicy, Constitution, Detector | версионируются; привязаны к счёту; ослабление лимитов только с задержкой |

`Bankroll`, `Exposure`, `Available`, `Reserved`, `TrackRecord`, `Position` — **проекции**
счёта, не мутабельные сущности. Cross-account проекции запрещены (`ADR-0017`).

Открытие счёта — отдельная холодная операция с отдельной ролью открытия; роли
открытия и работы со счётом могут различаться, в т.ч. между счетами (`ADR-0019`).
Ролевая модель и доступ — `Q-0036`, до её появления роли не моделируются сущностью.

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
`ENVELOPE_OPENED` (genesis; ровно один на счёт — конверт закрытый и изолированный,
ADR-0017), `FUNDS_ALLOCATED`, `FUNDS_RETURNED`,
`FUNDS_RESERVED`, `FUNDS_RELEASED`,
`ORDER_PLACED`, `ORDER_PARTIALLY_FILLED`, `ORDER_FILLED`, `ORDER_CANCELLED`, `ORDER_EXPIRED`,
`POSITION_SETTLED`, `POSITION_VOIDED`, `FEE`, `WITHDRAWAL`.

Каждое событие Ledger принадлежит одному `Account` (`account_id`).
`FUNDS_ALLOCATED`/`FUNDS_RETURNED` — перетоки между субсчетами площадок внутри одного
счёта (сумму счёта не меняют); типы объявлены в словаре (`Model.kt`), продюсер появится
со второй площадкой (ADR-0014). `WITHDRAWAL` — вывод из оборота, отдельный смысл.
Переводов между счетами нет.

**Типа `DEPOSIT` не существует.** Закрытый конверт (`ADR-0006` в редакции ADR-0017)
обеспечивается отсутствием события пополнения для существующего счёта, а не проверкой
в коде. Bankroll = fold(события счёта).

Порядок записей: `commit_seq` — глобальный identity (штамп фиксации БД), личность
события — uuidv7 из приложения (`ADR-0016`). Append счёта сериализуется локом его
строки-якоря `ledger_envelope_anchor` (`FOR UPDATE`; строка на счёт, без денежных
полей; ADR-0016/0017). Порядок `commit_seq` равен порядку коммитов в пределах потока
счёта; `Bankroll = fold(события счёта)` — свёртка по `commit_seq` с фильтром по
`account_id`; порядки внутри venue — её ограничения. Глобальный порядок между счетами
не требуется: кросс-счётных проекций нет.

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

## Конституция — состав потолков на счёт (значения → Q-0014)
максимальная ставка % от Available; экспозиция на событие; просадка за день/неделю;
число одновременных ордеров; разрешённые площадки и рынки; потолок P(ruin) для допуска политики.
Gate M1, `PolicyCertificate` и цель M4 действуют на счёт: у каждого счёта своя
история, ожидания и критерии (`ADR-0020`).

## Слои размещения правил (ADR-0009)
`Detector` обнаруживает → `Policy/Strategy` решает → `Constitution` лимитирует числами.
Ядро не содержит запретов на классы поведения.
Реакции на `OPPOSING_EXPOSURE` в MVP: {пропустить, уменьшить, принять обе}.
Хеджирование появится с lay/cash-out без изменения ядра.

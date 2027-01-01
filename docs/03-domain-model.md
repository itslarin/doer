---
id: DOMAIN
status: draft
maturity: L1-outlined
updated: 2026-12-25
sources: [GLOSSARY, S1, ADR-0017, ADR-0018, ADR-0019, ADR-0022, ADR-0023, ADR-0025, ADR-0026, ADR-0027, ADR-0028, ADR-0029, ADR-0030]
open_questions: [Q-0015, Q-0019, Q-0020, Q-0021]
---

# Модель домена

## Связи
```
Account 1 --- 1 EnvelopeOpened (genesis)        Account 1 --- N Order / Fill / Position / LedgerEvent
User N --- N Account : AccountMembership (OWNER | WORK | VIEW)
User 1 --- N Account: право открытия ACCOUNT_OPEN (вне домена), открытие пишет запись в журнал открытий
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
| `Account` | своя граница изоляции: genesis, конфигурация, ссылка на владельца, статус | ровно один `EnvelopeOpened` на счёт; ровно один `OWNER` (через `AccountMembership`); денежных полей нет — сумма только в событии; пополнение и перевод между счетами невыразимы; исчерпание = останов счёта; счетов может быть произвольно много одновременно; новый счёт — только холодной операцией с правом `ACCOUNT_OPEN`, количественных барьеров нет (`ADR-0018`, `ADR-0019`, `ADR-0022`, `ADR-0026`) |
| `User` | субъект доступа (`UserId`); право `ACCOUNT_OPEN` задаётся вне домена | аутентификация вне доменной модели (`ADR-0022`) |
| `AccountMembership` | членство `User` × `Account` × роль `OWNER`/`WORK`/`VIEW` | ровно один `OWNER` на счёт; владелец назначает/отзывает `WORK`/`VIEW` только своего счёта; право открытия не даёт доступа к счёту; отказ без побочных эффектов (`ADR-0022`) |
| `Журнал открытий` | append-only запись успешного открытия счёта | отдельно от касаний `NFR-05`/M2; ссылка на остановленный/исчерпанный счёт при наличии; не денежная проекция и не квота (`ADR-0023`, `ADR-0026`) |
| `Signal` | условия, evidence, состояние | оригинал неизменяем; переходы монотонны; TTL обязателен |
| `BetIntent` | ноги, ссылки на Signal | ног ≥ 1; поля размера ставки не существует |
| `Order` | Fill, резерв | размер ≤ Available счёта на момент размещения; Σ fills ≤ запрошено; резерв освобождается в терминальном состоянии |
| `Catalog` | Event/Market/Selection/PriceQuote/Result | типы рынков venue-specific; событие уникально по `(leagueCode, date, homeTeamId, awayTeamId)`, `FixtureId` — канонический id; каталог владеет идентичностью (`TeamId`, алиасы, `VenueMarketMapping`), но не ценами/результатами (`ADR-0029`) |
| Конфигурация | Strategy, StakingPolicy, Constitution, Detector | append-only версии по `(accountId, kind)` с `effective_at`/`cancelled_at`; привязаны к счёту; ужесточение и стоп мгновенны, ослабление и старт — с задержкой (`control_change_delay`), смешанное изменение конституции — `MIXED_CONFIG_CHANGE`; смена версии/банкролла аннулирует сертификат (`ADR-0004`, `ADR-0027`) |

`Bankroll`, `Exposure`, `Available`, `Reserved`, `TrackRecord`, `Position` — **проекции**
счёта, не мутабельные сущности. Cross-account проекции запрещены (`ADR-0017`).

Идентичность события принадлежит `CAP-CATALOG` (`ADR-0029`): канонические
`TeamId` и `Event` (`FixtureId`), нормализованные алиасы команд/лиг
(`CatalogAlias`, конфликт не перезаписывается) и `VenueMarketMapping` —
`(VenueId, venueMarketType)` на канонический `Market` с полной биекцией исходов.
Сопоставление идёт цепочкой exact → alias → fuzzy → probabilistic с типизированным
результатом `Resolved`/`Ambiguous`/`NotFound`; `Ambiguous`/`NotFound` уходят в
карантин (`R-08`), произвольный выбор запрещён. Пороги fuzzy/probabilistic —
параметры без дефолта (`Q-0042`); без них остаются exact/alias. `CAP-FEED` получает
`FixtureId` только через каталог (`REQ-FEED-006`).

`CAP-STRATEGY` (`ADR-0030`): baseline-стратегия `baseline-elo-form` — версионируемая
реализация `StrategyPort` без размера ставки/лимитов/ордеров. Её `FixtureFeatures`
(Elo, форма, дни отдыха; домашний фактор — параметр модели) — PIT-снимок на `asOf`
только из завершённых матчей архива, результат которых известен к `asOf`; внешние
фиды и результаты текущего/будущих матчей недоступны. Baseline оценивает одиночную
1X2-ставку (`pHome/pDraw/pAway`, `edge = fairProb * odds − 1` по полному рынку
выбранного `BookmakerId`), параметры — явные, без дефолтов (`Q-0043`);
`producesEvidence=true` — свойство реализации, не конфига; исследовательский
ориентир края — `GateM1` (`ADR-0024`), операционный live-допуск — `ADR-0049`/`Q-0058`.
OU 2.5, композиция/экспрессы и сигналы intake — вне baseline.
Отдельный totals-плагин `totals-poisson-ou25` (`ADR-0045`): оценивает одиночную
`OU_2_5` по PIT-фичам голов (`TotalsFeatures`: окно последних матчей команды,
средний тотал лиги) и независимому Poisson; параметры явные, без дефолтов
(`Q-0048`); Pinnacle closing `OU_2_5` берётся из `PC>2.5`/`PC<2.5` CSV-архива
(`ADR-0046`, `REQ-FEED-012`), поэтому CLV и калибровка тоталов считаются;
покрытие 25/26 ограничено (`Q-0025`), Gate M1 не ослабляется как исследовательская
метрика.

Track record `Source`/`Strategy` — append-only записи атрибуции в разрезе счёта
(`TrackRecordRecord`): `sourceId` (`SourceId`), версия `Strategy` счёта, исход
рекомендации, решение стратегии (`COMPOSED`/`REFUSED`/`NOT_APPLICABLE`), оборот и
P&L; источник отвечает за рекомендацию, стратегия — за композицию и сайзинг. Отказ
композиции не портит статистику источника; смена версии не переписывает прошлую
историю; сводки `Source` и `Strategy` считаются только по своему счёту (`ADR-0028`).
Отчёт счёта (`AccountReport`) — окно наблюдения `[from, to)`: метрики только из
Ledger/ордеров/конфигурации своего счёта, цель M4 и критерии M1 — на счёт,
справочная сводка по счетам не является целью счёта или основанием допуска
(`ADR-0028`, `ADR-0020`).

Открытие счёта — отдельная холодная операция с правом `ACCOUNT_OPEN`; роли
открытия и работы со счётом могут различаться, в т.ч. между счетами (`ADR-0019`,
`ADR-0022`). Перед genesis проверяется только право `ACCOUNT_OPEN`; количественных
барьеров открытия нет (`ADR-0026`), останов/исчерпание не ограничивает открытие
нового счёта (`R-12` — принятый риск). Успешное открытие пишется в журнал открытий
отдельно от счётчика касаний (`NFR-05`/M2); ролевая модель и доступ — `ADR-0022`.

Единый risk-гейт счёта (`RiskPort.decide(intent, RiskContext)`) проверяет
`RiskConstitution` счёта поверх per-account `StakingPolicy` (контекст сайзинга —
только `available`, `losingStreak`, `drawdown` своего счёта) в одной транзакции под
локом якоря; `Exposure.net = gross` до `Q-0015`. Активная тройка
`PolicyCertificate` = активные версии политики и конституции + `ledger.bankroll`;
`CertificateAdmission` отклоняет чужой/устаревший сертификат (`ADR-0027`).
Стоп счёта (`AccountStatus = STOPPED`) отменяет незавершённые ордера и освобождает
резерв, резервирование отклоняется `ACCOUNT_STOPPED`; старт отложен.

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

**Типа `DEPOSIT` не существует.** Закрытый конверт (`ADR-0017`)
обеспечивается отсутствием события пополнения для существующего счёта, а не проверкой
в коде. Bankroll = fold(события счёта).

Порядок записей: `commit_seq` — глобальный identity (штамп фиксации БД), личность
события — uuidv7 из приложения (`ADR-0016`). Append счёта сериализуется локом его
строки-якоря `ledger_envelope_anchor` (`FOR UPDATE`; строка на счёт, без денежных
полей; ADR-0016/0017). Порядок `commit_seq` равен порядку коммитов в пределах потока
счёта; `Bankroll = fold(события счёта)` — свёртка по `commit_seq` с фильтром по
`account_id`; порядки внутри venue — её ограничения. Глобальный порядок между счетами
не требуется: кросс-счётных проекций нет. Семантика свёртки исполнения (`filled` —
инкремент, переходы резерва/позиции, `Available(venue) = Bankroll − суммарный
Reserved` счёта, `Exposure.net = gross`) зафиксирована `ADR-0025` (`Q-0039`);
check-and-reserve `Available` — одна транзакция под локом якоря счёта (`Q-0022`,
`ADR-0025`).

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
`UNRESOLVED` (истёк TTL или ушёл к оператору). Решение стратегии по рекомендации —
`COMPOSED` / `REFUSED` / `NOT_APPLICABLE`; `REFUSED` учитывается у стратегии отдельно
и не считается убытком источника (`ADR-0028`).

## Конституция — состав потолков на счёт (значения → Q-0014)
максимальная ставка % от Available; экспозиция на событие; просадка за день/неделю;
число одновременных ордеров; разрешённые площадки и рынки; потолок P(ruin) для допуска политики.
Ориентир M1, `PolicyCertificate` и цель M4 действуют на счёт: у каждого счёта своя
история, ожидания и критерии (`ADR-0020`); live-допуск — `ADR-0049`, `Q-0058`.

## Слои размещения правил (ADR-0009)
`Detector` обнаруживает → `Policy/Strategy` решает → `Constitution` лимитирует числами.
Ядро не содержит запретов на классы поведения.
Реакции на `OPPOSING_EXPOSURE` в MVP: {пропустить, уменьшить, принять обе}.
Хеджирование появится с lay/cash-out без изменения ядра.

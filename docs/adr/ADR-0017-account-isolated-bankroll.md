---
id: ADR-0017
status: accepted
maturity: L2-specified
updated: 2026-12-25
sources: [Q-0031, ADR-0006, ADR-0007, ADR-0016, ADR-0018, ADR-0020]
supersedes: [ADR-0006]
---
# ADR-0017: счёт — изолированный закрытый банкролл

## Контекст
Нужна модель с несколькими счетами. Три трактовки: счета внутри одного конверта,
внешние счета площадок под общим банкроллом, независимые банкроллы. Выбрано: **счёт =
изолированный банкролл**, у каждого счёта собственный genesis и стартовый капитал,
правила и отчётность полностью изолированы.

Это меняет `ADR-0006` (конверт был единственным и глобальным) и уточняет `ADR-0016`
(единый якорь и глобальный порядок коммитов). Противоречие с инвариантом 6 и non-goal
«пополнение банкролла» зафиксировано `Q-0031`. Не решаются этим ADR:
`Q-0032` (новый счёт после исчерпания), `Q-0033` (область M1/`PolicyCertificate`/M4),
`Q-0008` (валюта счёта).

## Решение
1. `Account` — граница изоляции: изолированный закрытый банкролл.
2. Деньги счёта: ровно один genesis `EnvelopeOpened` на счёт (свой `account_id`,
   сумма, момент). Сумма и момент живут только в событии (NFR-03); в таблице счёта
   денежных полей нет. Пополнения существующего счёта нет (события `DEPOSIT` не
   существует). Переводов между счетами нет; `FUNDS_ALLOCATED` / `FUNDS_RETURNED`
   остаются перетоками между venue-субсчетами внутри одного счёта. Открытие нового
   счёта с новым genesis — единственный способ появления нового капитала в системе;
   для каждого существующего счёта «исчерпание = останов, не пополнение» сохраняется.
3. Изоляция правил: конституция, `StakingPolicy`, лимиты, `PolicyCertificate`,
   отчётность и track record — на счёт. `ADR-0007` сохраняется: сертификат привязан
   к тройке (версия политики, версия конституции, размер банкролла счёта).
4. Ledger: каждое событие принадлежит счёту (`account_id`), append-only на счёт.
   Append сериализуется локом якорной строки счёта (`ledger_envelope_anchor` — строка
   на счёт, создаётся вместе со счётом); межсчётовых операций нет, поэтому общий лок
   между счетами не нужен. `commit_seq` остаётся глобальным identity (`ADR-0016`), но
   порядок «seq = порядок коммитов» гарантируется в пределах потока одного счёта.
   Кросс-счётные проекции запрещены, поэтому глобальный порядок между счетами не
   требуется. Это уточняет пункты 2, 3 и 6 `ADR-0016`.
5. Схема: `ledger_event.account_id NOT NULL` (FK на счёт); частичный уникальный
   индекс `UNIQUE (account_id) WHERE event_type = 'ENVELOPE_OPENED'` — не более одного
   genesis на счёт; глобальный индекс на `ENVELOPE_OPENED` удаляется новой миграцией;
   индексы — с ведущим `account_id`.
6. Площадка: счёт может использовать одну или несколько `VenueId`; заявка и позиция
   принадлежат счёту; `reportedBalance` — в разрезе счёта и площадки.
7. Допуск live, `PolicyCertificate`, gate M1 и цель M4 считаются на счёт (`ADR-0020`).

## Компромиссы
- Закрытый конверт защищает только внутри счёта: открытие нового счёта добавляет
  капитал в систему. Это осознанное изменение инварианта 6; компенсация — запрет
  пополнения и переводов, изоляция риска на счёт. Граница «после исчерпания» закрыта `ADR-0018`.
- `commit_seq` больше не гарантирует глобальный порядок коммитов между счетами.
  Допустимо, поскольку счета полностью изолированы и общих денежных проекций нет.
- Якорь на счёт снимает глобальное бутылочное горлышко, но требует, чтобы якорь
  существовал до первого append счёта.

## Где реализовано/обеспечено
- Схема: `src/main/resources/db/changelog/ledger/2026-12-18-accounts.sql`
  (таблица `account`, `ledger_event.account_id NOT NULL` + FK, `ledger_envelope_anchor`
  — строка на счёт, уникальный `(account_id) WHERE event_type = 'ENVELOPE_OPENED'`,
  индексы с ведущим `account_id`), включена в
  `src/main/resources/db/changelog/db.changelog-master.yaml`.
- Словарь: `src/main/kotlin/com/example/doer/shared/Model.kt` — `AccountId`,
  `accountId` у `BundleIntent`, `OrderRequest`, `LedgerEvent`/`EnvelopeOpened` и всех
  `VenueLedgerEvent`; ID-поля с суффиксом `Id`; `DEPOSIT`/переводов между счетами нет.
- Порты в разрезе счёта: `ledger/LedgerPort.kt`, `risk/RiskPort.kt`,
  `staking/StakingPort.kt`, `exec/VenuePort.kt`; ID-параметры в `feed/PricePort.kt`,
  `feed/HistoryPort.kt`, `strategy/StrategyPort.kt`.
- Адаптер и свёртка: `src/main/kotlin/com/example/doer/ledger/adapter/outbound/jdbc/JdbcLedgerAdapter.kt`
  (append под `FOR UPDATE` якоря счёта, `events` по `commit_seq`, проекции из fold),
  `src/main/kotlin/com/example/doer/ledger/adapter/outbound/jdbc/LedgerEventCodec.kt`,
  `src/main/kotlin/com/example/doer/ledger/domain/LedgerFold.kt` (проекции счёта;
  семантика исполнения зафиксирована `ADR-0025`/`Q-0039`).
- Тесты: `src/test/kotlin/com/example/doer/shared/AccountModelTest.kt` (accountId
  обязателен, суффиксы `Id`, отсутствие событий пополнения/переводов),
  `ModularityTest.kt`, `ledger/domain/LedgerFoldTest.kt`,
  `ledger/adapter/outbound/jdbc/JdbcLedgerAdapterTest.kt` (миграции на чистом Postgres через
  Testcontainers, изоляция событий/проекций, уникальность genesis по счёту, порядок и
  сериализация на якоре); `mvn test` зелёный.
- Требования: `openspec/specs/ledger|risk|staking|exec|control|report/spec.md`
  (change `add-accounts` архивирован в `openspec/changes/archive/2026-12-25-add-accounts/`).
- Закрыто `ADR-0018`/`ADR-0020`/`ADR-0025`: `Q-0032`, `Q-0033`; сервисная транзакция
  check-and-reserve (`Q-0022`) — `LedgerPort.inAccountTransaction` и
  `exec/OrderReservationService.kt`, семантика свёртки исполнения (`Q-0039`) —
  `LedgerFold.kt`, тесты `OrderReservationServiceIT`, `LedgerFoldTest`.

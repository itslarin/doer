# Design: add-accounts

## Контекст

`ADR-0017` заменил глобальный конверт `ADR-0006` моделью «счёт — изолированный
закрытый банкролл»: у каждого счёта свой genesis `EnvelopeOpened`, конфигурация,
лимиты, сертификат и отчётность; пополнение и переводы между счетами невыразимы.
`ADR-0018`/`ADR-0019`/`ADR-0022`/`ADR-0023` добавили произвольное число счетов,
отдельную роль открытия, ролевую модель и барьеры открытия. `ADR-0025` закрыл
`Q-0039` (семантика свёртки исполнения) и `Q-0022` (граница check-and-reserve).

## Решения

1. **Граница счёта в словаре и портах.** `AccountId` — обязательный параметр
   `BundleIntent`, `OrderRequest`, `LedgerEvent` и всех `VenueLedgerEvent`;
   `LedgerPort`/`RiskPort`/`StakingPort`/`VenuePort` работают в разрезе счёта.
   `OrderId` генерируется приложением (uuidv7) и передаётся в `OrderRequest`,
   связывая резерв с заявкой (`ADR-0025`).
2. **Схема.** `account` без денежных полей; `ledger_event.account_id NOT NULL` +
   FK; якорь `ledger_envelope_anchor` — строка на счёт; частичный уникальный
   индекс genesis `(account_id) WHERE event_type = 'ENVELOPE_OPENED'`; индексы с
   ведущим `account_id`. Отдельная миграция `2026-12-25-control.sql` —
   `control_user`, `account_membership` (частичный уникальный индекс ровно одного
   `OWNER`), `opening_barrier_config`, append-only `account_opening`, `account_stop`.
3. **Свёртка исполнения (`ADR-0025`, `Q-0039`).** `filled` — инкремент объёма
   исполнения; fill переводит исполненное из резерва ордера в matched-позицию;
   частичный fill оставляет остаток резерва; отмена/истечение освобождают остаток;
   терминальный `ORDER_FILLED` освобождает избыточный остаток. `Available(venue) =
   Bankroll − суммарный Reserved счёта` (единый пул MVP-0; per-venue субсчета —
   отдельное решение после второй площадки). `Exposure.net = gross` до решения
   `Q-0015`.
4. **Check-and-reserve (`ADR-0025`, `Q-0022`).** `LedgerPort.inAccountTransaction`
   открывает одну транзакцию БД под локом якоря счёта: fold потока счёта →
   `LedgerTransaction` (снимок проекций + append в ту же транзакцию). Команда
   `CAP-EXEC` `OrderReservationService.checkAndReserve` внутри неё вызывает
   `RiskPort.decide`, проверяет `Available` и пишет `FundsReserved`; отказ не пишет
   событий. Внешний `VenuePort.place` — после коммита; отказ площадки
   компенсируется событиями освобождения резерва.
5. **Роли и открытие счёта (`ADR-0022`, `ADR-0023`).** `Role` (`OWNER`/`WORK`/
   `VIEW`), `AccountMembership`; `ACCOUNT_OPEN` — вне доменной модели, из
   bootstrap-конфигурации. `ControlService` проверяет роль до записи; холодное
   открытие атомарно создаёт `account` + якорь + genesis + членство `OWNER` +
   запись журнала; барьеры (`OpeningBarriers`) проверяются до genesis, в live
   незаданный параметр — отказ. Отчёт `AccountReport` показывает строку открытия
   отдельно от счётчика касаний.

## Контракты и границы

- Доменные типы и порты: `shared/Model.kt`, `ledger/LedgerPort.kt`,
  `risk/RiskPort.kt`, `staking/StakingPort.kt`, `exec/VenuePort.kt`,
  `exec/OrderReservationService.kt`, `control/ControlModels.kt`,
  `control/ControlPorts.kt`, `report/AccountReport.kt`.
- Схема БД: `db/changelog/ledger/2026-12-14-init-ledger.sql`,
  `ledger/2026-12-18-accounts.sql`, `control/2026-12-25-control.sql`.
- Транзакционная граница: `LedgerPort.append` (событие под локом якоря) и
  `LedgerPort.inAccountTransaction` (fold + решение + append в одной транзакции);
  сетевые/внешние вызовы внутри неё запрещены.
- Изоляция модулей Spring Modulith: публичные контракты — в корне модуля
  (`exec.OrderReservationService`, `control.ControlStore` и т. д.), адаптеры и
  домен — во внутренних пакетах.

## Альтернативы

- Глобальный конверт `ADR-0006` вместо счёта отвергнут (`Q-0031`): не позволяет
  изолировать риск и открывать новый капитал; замена — `ADR-0017`.
- Накопительный итог `filled` и per-venue субсчета `available(venue)` отвергнуты
  для MVP-0 (`ADR-0025`): первый ломает дельта-свёртку, второй требует явного
  фондирования и меняет replay; шов `VenueId` сохранён.
- Оптимистичный/SERIALIZABLE check-and-reserve отвергнут (`ADR-0016`,
  `ADR-0025`): лок якоря уже сериализует поток счёта без abort-шторма.

## Открытые вопросы

- `Q-0038` — числовые значения параметров барьеров открытия (live/M1; в paper
  параметры могут быть незаданы);
- `Q-0011` — определение холодного состояния (открытие — явная cold-операция);
- `Q-0015` — модель корреляции для `Exposure.net` (пока `net = gross`).

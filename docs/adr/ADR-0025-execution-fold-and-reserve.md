---
id: ADR-0025
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [Q-0022, Q-0039, Q-0015, ADR-0008, ADR-0014, ADR-0016, ADR-0017, sessions/2026-12-25-20-execution-fold-reserve]
open_questions: [Q-0015]
---
# ADR-0025: семантика свёртки исполнения и атомарность check-and-reserve

## Контекст
`LedgerFold` тонкого скелета зафиксировал рабочую модель исполнения, но она не была
подтверждена до Gate 1: `Q-0039` (инкремент или накопительный итог `filled`; переходы
`Reserved`; формула `available(venue)` при `FUNDS_ALLOCATED`; состав `Exposure.net`) и
`Q-0022` (транзакционная граница сервиса check-and-reserve `Available`). Для Gate 1
`CAP-LEDGER`/`CAP-EXEC` эти решения должны быть явными и проверяемыми тестами, а не
свойством реализации-заглушки. `Q-0015` (корреляция экспозиции на событие) остаётся
открытым и касается только `Exposure.net`.

## Решение

1. **`filled` — инкремент объёма исполнения (`Q-0039`).**
   - В `ORDER_PARTIALLY_FILLED` и `ORDER_FILLED` поле `filled` — объём именно этого
     исполнения (дельта), а не накопительный итог ордера. В `ORDER_FILLED` это дельта
     последнего исполнения (остаток к полному объёму), даже если до него были частичные.
   - Сумма `filled` по fill-событиям ордера равна сматченному объёму (matched).
   - Альтернативы: (A) инкремент — выбрано: событие описывает дельту, append-only поток
     складывается без вычитания предыдущих состояний; (B) накопительный итог — проще
     читать последнее событие, но требует выводить дельту и провоцирует двойной счёт
     при переигровке/повторе; (C) смешанная схема (частичные — инкремент, финальный —
     итог) отвергнута как неоднозначная для свёртки.

2. **Переходы `Reserved`, `Bankroll` и позиции (`Q-0039`).**
   - `FUNDS_RESERVED` увеличивает резерв ордера и `reserved(venue)`; `FUNDS_RELEASED`
     уменьшает резерв ордера/venue (не ниже нуля). Резерв не меняет `Bankroll`.
   - `ORDER_PARTIALLY_FILLED`: инкремент `filled` переводит исполненную часть из резерва
     в позицию — `Bankroll −= filled`, резерв ордера `−= filled`, открытая matched-позиция
     `+= filled`; остаток резерва ордера остаётся под незаполненный объём.
   - `ORDER_FILLED`: тот же перевод для финального инкремента; ордер терминален, и
     оставшийся (избыточный) резерв ордера освобождается — зависший резерв не остаётся.
   - `ORDER_CANCELLED` и `ORDER_EXPIRED`: освобождают весь оставшийся резерв ордера,
     позицию не создают и `Bankroll` не меняют.
   - `POSITION_SETTLED` / `POSITION_VOIDED`: закрывают позицию (экспозиция снимается),
     освобождают остаток резерва и возвращают `payout` / `returned` в `Bankroll`;
     убыточный `profit` увеличивает `losingStreak`.
   - `FEE` / `WITHDRAWAL` уменьшают `Bankroll`; `ENVELOPE_OPENED` — единственный приход
     нового капитала счёта.

3. **`available(venue)` — единый пул счёта (`Q-0039`).**
   - `available(venue) = Bankroll − Σ Reserved по всем площадкам счёта`. Формула одна
     для любой `VenueId`: `reserved(venue)` хранится раздельно для отчётности и сверки,
     но доступный остаток — общий пул счёта. `FUNDS_ALLOCATED` / `FUNDS_RETURNED` —
     перетоки между venue-субсчетами — сумму счёта и `Available` не меняют (в текущей
     модели субсчета не ведутся).
   - Альтернативы: (A) единый пул счёта — выбрано для MVP-0 (одна paper-площадка;
     существующий replay и сайзинг работают от `Bankroll − Reserved`, меньше состояния
     и инвариантов); (B) per-venue субсчета: `available(venue) = allocated(venue) −
     reserved(venue)`, `FUNDS_ALLOCATED` переводит из нераспределённого остатка на
     площадку — точнее для нескольких площадок, но требует явного фондирования,
     правил возврата payout/withdrawal/fee по площадкам и меняет replay/сайзинг;
     (C) гибрид с неявным фондированием — отвергнут как неявная подстановка.
     Переход к (B) — отдельное решение после появления второй площадки; `VenueId`
     в сигнатуре и `reserved(venue)` сохраняют шов `ADR-0014`.

4. **`Exposure.net` (`Q-0039`, связано с `Q-0015`).**
   - `Exposure.gross` = сумма открытых matched-позиций (stake) по событию;
     `Exposure.net = gross` — консервативно, без взаимозачёта коррелированных исходов.
   - Альтернатива (хеджированный `net` с неттингом противоположных исходов/корреляций)
     заблокирована `Q-0015`: модель корреляции не зафиксирована. До её решения `net`
     не выдумывается и равен `gross`.

5. **Атомарность check-and-reserve (`Q-0022`).**
   - Граница — команда `CAP-EXEC` `OrderReservationService.checkAndReserve(bundle, orderId)`,
     выполняемая в одной транзакции БД под локом якоря счёта:
     `BEGIN → SELECT … FROM ledger_envelope_anchor WHERE account_id = ? FOR UPDATE →
     fold событий счёта по commit_seq → available(venue) → RiskPort.decide(bundle,
     available) → при Accepted и stake ≤ available INSERT FundsReserved → COMMIT`.
   - Отказ риска или нехватка `Available` возвращают отказ и не пишут ни одного события;
     резерв и проверки видят одно и то же состояние счёта под локом. Две параллельные
     заявки на один и тот же `Available` сериализуются на якоре: проходит только та,
     для которой после свёртки хватает средств.
   - `OrderId` генерируется приложением (uuidv7, `ADR-0016`) и передаётся в
     `OrderRequest`, поэтому резерв и заявка на площадке связаны одним идентификатором.
   - Внешний вызов `VenuePort.place` — после коммита резерва и в транзакцию БД не входит
     (внешняя площадка не откатывается вместе с БД). Неуспех/отмена на площадке
     освобождают резерв компенсирующими событиями ledger (`ORDER_CANCELLED` /
     `FUNDS_RELEASED`); зависший резерв без ордера не остаётся.
   - Альтернативы: (A) одна пессимистичная транзакция под локом якоря — выбрано:
     тот же сериализатор, что и append (`ADR-0016`), отсутствие abort-шторма;
     (B) оптимистичная свёртка + вставка с проверкой/ретраем — отвергнуто: нужна
     денормализованная версия/проверка доступного на уровне схемы и цикл ретраев;
     (C) SERIALIZABLE — отвергнуто в `ADR-0016`: SSI даёт abort-ы и не даёт порядка;
     (D) внешний вызов площадки внутри транзакции — отвергнуто: внешний побочный эффект
     нельзя откатить, лок якоря держался бы на время сети.

## Компромиссы
- `filled`-инкремент требует от продюсера (exec-адаптера) писать дельту каждого fill;
  накопительный итог из ответа площадки переводится в дельту на границе адаптера.
- Единый пул `available(venue)` не изолирует средства между площадками; до второй
  площадки это осознанное упрощение, шов `VenueId`/`reserved(venue)` сохранён.
- `Exposure.net = gross` консервативен: коррелированные ставки на одно событие
  считаются полной суммой до закрытия `Q-0015`.
- Транзакция check-and-reserve держит лок якоря на время `RiskPort.decide`
  (чистая функция, без сети); внешняя площадка вызывается уже после коммита, поэтому
  возможен разрыв «резерв есть, ордера на площадке ещё нет» — он закрывается
  компенсацией при отказе площадки и не является денежной проекцией.

## Где реализовано/обеспечено
- Требования: `openspec/specs/ledger/spec.md` (`REQ-LEDGER-007`),
  `openspec/specs/exec/spec.md` (`REQ-EXEC-003`).
- Свёртка: `src/main/kotlin/com/example/doer/ledger/domain/LedgerFold.kt`
  (`filled` — инкремент, переходы резерва/позиции, единый пул `available`, `net=gross`);
  тесты `src/test/kotlin/com/example/doer/ledger/domain/LedgerFoldTest.kt`.
- Транзакционная граница: `src/main/kotlin/com/example/doer/ledger/LedgerPort.kt`
  (`inAccountTransaction`, `LedgerTransaction`),
  `src/main/kotlin/com/example/doer/ledger/adapter/outbound/jdbc/JdbcLedgerAdapter.kt`
  (лок якоря счёта, свёртка и append в одной транзакции),
  `src/main/kotlin/com/example/doer/exec/application/OrderReservationService.kt`
  (check-and-reserve), `src/main/kotlin/com/example/doer/shared/Model.kt`
  (`OrderRequest.orderId`), `src/main/kotlin/com/example/doer/exec/adapter/outbound/paper/PaperVenueAdapter.kt`
  (использует переданный `orderId`), `src/main/kotlin/com/example/doer/feed/adapter/inbound/replay/ReplayRunner.kt`
  (replay идёт через тот же `OrderReservationService`).
- Тесты: `src/test/kotlin/com/example/doer/exec/application/OrderReservationServiceTest.kt`,
  `src/test/kotlin/com/example/doer/exec/application/OrderReservationServiceIT.kt`
  (Postgres/Testcontainers: параллельные заявки на всё `Available`, отказ гейта без
  событий), `JdbcLedgerAdapterTest.kt`, `ReplayRunnerTest.kt`, `ReplaySmokeIT.kt`.
- Документы: `docs/02-glossary.md`, `docs/03-domain-model.md`,
  `docs/04-capability-map.md`, `docs/questions.md` (`Q-0022`, `Q-0039` закрыты),
  `docs/STATE.md`; сессия `docs/sessions/2026-12-25-20-execution-fold-reserve.md`.

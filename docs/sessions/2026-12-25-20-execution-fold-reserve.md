---
id: SESSION-2026-12-25-20
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADD-ACCOUNTS, ADR-0025, Q-0022, Q-0039, REQ-LEDGER-007, REQ-EXEC-003]
---

# 2026-12-25 · 20 — `Q-0039`/`Q-0022`, Gate 1 `CAP-LEDGER`/`CAP-EXEC`, архивация `add-accounts`

**Цель сессии:** закрыть `Q-0039`/`Q-0022`, добрать требования/код Gate 1
`CAP-LEDGER`/`CAP-EXEC` и архивировать `add-accounts`.
**Exit:** `ADR-0025` принят, `Q-0022`/`Q-0039` закрыты, `REQ-LEDGER-007`/`REQ-EXEC-003`
с сценариями и источником, `mvn verify` зелёный, `openspec validate --specs --strict`
зелёный, `add-accounts` в архиве, `STATE.md`/сессия/коммит обновлены.

## Решили

- **`Q-0039` → `ADR-0025` (семантика свёртки исполнения).** `filled` в
  `ORDER_PARTIALLY_FILLED`/`ORDER_FILLED` — инкремент объёма этого исполнения
  (включая финальный `ORDER_FILLED` как дельту последнего fill), не накопительный
  итог. Fill переводит исполненное из резерва ордера в matched-позицию (`Bankroll −filled`,
  резерв `−filled`, экспозиция `+filled`); частичный fill сохраняет остаток резерва;
  `ORDER_CANCELLED`/`ORDER_EXPIRED` освобождают остаток; терминальный `ORDER_FILLED`
  освобождает избыточный остаток резерва. `Available(venue) = Bankroll − суммарный
  Reserved` счёта (единый пул MVP-0; `FUNDS_ALLOCATED`/`FUNDS_RETURNED` его не меняют,
  per-venue субсчета — отдельное решение после второй площадки, шов `VenueId` сохранён).
  `Exposure.net = gross` — сумма открытых matched-позиций (stake) по событию, до
  решения `Q-0015` (корреляционное взвешивание не выдумывается). Альтернативы
  (накопительный итог, per-venue `allocated − reserved`, хеджированный `net`)
  и трейд-оффы описаны в `ADR-0025`.
- **`Q-0022` → `ADR-0025` (граница check-and-reserve).** Одна транзакция БД под локом
  якоря счёта: `LedgerPort.inAccountTransaction` (`FOR UPDATE` → fold по `commit_seq` →
  `LedgerTransaction` со снимком проекций и append в ту же транзакцию);
  `exec.OrderReservationService.checkAndReserve(bundle, orderId)` внутри неё вызывает
  `RiskPort.decide`, проверяет `Available` и пишет `FundsReserved`. Отказ гейта или
  нехватка средств не пишут событий. `OrderId` генерируется приложением и передаётся
  в `OrderRequest` (единый идентификатор резерва и заявки); `PaperVenueAdapter`
  использует переданный `orderId`. Внешний `VenuePort.place` — после коммита резерва;
  отказ площадки компенсируется событиями освобождения резерва. Альтернативы
  (оптимистичная вставка с ретраями, SERIALIZABLE, внешний вызов внутри транзакции)
  отвергнуты в `ADR-0025`.
- **Требования Gate 1.** В `ledger` добавлено `REQ-LEDGER-007` (сценарии: инкременты
  fill, отмена/истечение, единый пул `available`, `Exposure.net = gross`), в `exec` —
  `REQ-EXEC-003` (параллельные заявки на всё `Available`, отказ гейта без событий,
  чужой счёт не резервируется). У всех 6 дельт добавлен `## Purpose`; добавлен
  `design.md` change `add-accounts` (архитектура, контракты, транзакционная граница,
  альтернативы, открытые вопросы).
- **Код.** `LedgerFold`: терминальный `ORDER_FILLED` освобождает избыточный остаток
  резерва, KDoc приведён к `ADR-0025`; `LedgerPort` — `LedgerTransaction` +
  `inAccountTransaction`; `JdbcLedgerAdapter` — общий путь лока якоря/fold/append для
  `append` и `inAccountTransaction`; `InMemoryLedgerPort` — та же семантика для unit;
  `shared.Model.OrderRequest.orderId`; `exec/OrderReservationService` (публичный API в
  корне модуля — Modulith); `PaperVenueAdapter` использует `request.orderId` и
  отклоняет дубль; `ReplayRunner` проводит решение через `OrderReservationService`
  (replay и исполнение — один код проверки, `ADR-0015`).
- **Тесты.** `LedgerFoldTest` 14 (добавлены инкременты partial+final, избыточный
  резерв terminal fill, отмена после partial, истечение, единый пул `available`,
  `net = gross`); `OrderReservationServiceTest` 4; `OrderReservationServiceIT` 2
  (Postgres/Testcontainers: параллельные заявки на всё `Available` — проходит одна,
  отказ гейта не пишет событий); обновлены `PaperVenueAdapterTest`, `ReplayRunnerTest`,
  `ReplaySmokeIT` (через общий reservation-путь); `ValidationReportJsonTest`/
  `ValidationReportBuilderTest` — путь к архивной схеме `add-validate` исправлен.
- **Архивация `add-accounts`.** Все 35 задач выполнены (задача 18 закрыта),
  `design.md` добавлен, дельты `control`, `exec`, `ledger`, `report`, `risk`,
  `staking` синхронизированы в `openspec/specs/<cap>/spec.md` (8 основных спек:
  +6; `--strict` 8 passed). Change перенесён в
  `openspec/changes/archive/2026-12-25-add-accounts/`; активных change нет.
- **Документы.** `questions.md`: `Q-0022`, `Q-0039` → closed (`ADR-0025`);
  `ADR-0016`/`ADR-0017`/`ADR-0014` — уточнения; `03-domain-model.md`,
  `04-capability-map.md` — `Q-0039`/`Q-0022` закрыты, ссылки на `ADR-0025`; пути
  требований в `ADR-0017`…`ADR-0023` переведены на `openspec/specs/`; `STATE.md`
  обновлён (Gate 1 `CAP-LEDGER`/`CAP-EXEC` пройден, `add-accounts` архивирован).
- **Gate 1 `CAP-LEDGER`/`CAP-EXEC`:** пройден — спеки `L3-implementable`
  (`openspec/specs/ledger|exec/spec.md`), блокирующих `Q` нет (`Q-0022`, `Q-0039`
  закрыты `ADR-0025`), у каждого требования сценарии и источник, контракты типизированы
  в `shared/Model.kt`/портах и схеме БД, `openspec validate --specs --strict` зелёный.

## Отложили

- Per-venue субсчета (`available(venue) = allocated(venue) − reserved(venue)`) —
  отдельное решение после появления второй площадки; шов `VenueId`/`reserved(venue)`
  сохранён.
- `Q-0015` — модель корреляции для `Exposure.net` (пока `net = gross`).
- `Q-0038` (числа барьеров), `Q-0011` (детектор холодного состояния), `Q-0024`
  (haircut live), `Q-0005`/`Q-0014` (числа NFR/пороги), Gate M1/live.
- Компенсация отказа площадки отдельным сервисом не выделялась: контракт зафиксирован
  в `ADR-0025`/`REQ-EXEC-003`, события `ORDER_CANCELLED`/`FUNDS_RELEASED` уже
  освобождают резерв; сценарий отказа площадки проверится с реальным/полным
  exec-адаптером (paper всегда исполняет).
- Новых `Q` нет, новых `ADR` — один (`ADR-0025`).

## Следующий шаг

Сессия 21: выбрать следующий срез — `CAP-RISK`/`CAP-STAKING` (per-account
конституция/политика, stop/start, сертификат), `CAP-INTAKE`/`CAP-CATALOG` (MVP-2) или
следующий срез исполнения/отчётности; Gate M1 остаётся целевым критерием, live нет,
режим AL-1 paper.

## Проверки

`mvn verify` — BUILD SUCCESS: 154 unit-теста (0 failures, 0 errors; включая
`LedgerFoldTest` 14, `OrderReservationServiceTest` 4, `ControlServiceTest` 9,
`OpeningBarriersTest` 5, `ModularityTest` 4, Testcontainers Postgres
`JdbcLedgerAdapterTest`), failsafe — 9 IT (0 failures, 0 errors: `ControlServiceIT` 6,
`OrderReservationServiceIT` 2, `ReplaySmokeIT` 1). `openspec validate
add-accounts --strict` до архивации — зелёный; после архивации
`openspec validate --specs --strict` — 8 passed, 0 failed; `openspec list` — активных
change нет. Ветка `main`.

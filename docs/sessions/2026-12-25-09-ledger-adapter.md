# 2026-12-25 · 09 — ledger-адаптер тонкого скелета (в разрезе счёта)

**Решили:** реализован `ledger`-адаптер поверх записанной схемы; тонкий скелет
продвинут до проверяемого ledger-среза.

- `ledger/adapter/outbound/jdbc/JdbcLedgerAdapter.kt`: `LedgerPort` поверх `ledger_event`.
  `append` — в транзакции под `SELECT … FROM ledger_envelope_anchor WHERE account_id = ?
  FOR UPDATE` (лок свой у каждого счёта, общего лока между счетами нет); непровижиненный
  счёт отклоняется. `events(accountId)` читает поток по `commit_seq`; проекции не
  денормализуются — сворачиваются из событий (`NFR-03`).
- `ledger/adapter/outbound/jdbc/LedgerEventCodec.kt`: маппинг всех типов `LedgerEvent` в
  колонки + JSONB payload и обратно (BigDecimal — строкой, без потери точности).
- `ledger/domain/LedgerFold.kt`: чистая свёртка банкролла/резерва/available/экспозиции/
  портфеля в разрезе `accountId`. Семантика тонкого скелета: genesis → bankroll;
  `FUNDS_RESERVED`/`FUNDS_RELEASED` → reserved; `filled` в fill-событиях —
  инкремент, fill переводит резерв ордера в позицию; отмена/истечение освобождают
  остаток резерва; `POSITION_SETTLED/VOIDED` возвращают payout/returned; fee/withdrawal
  уменьшают bankroll; `FUNDS_ALLOCATED`/`FUNDS_RETURNED` сумму счёта не меняют;
  `available = Bankroll − Reserved` счёта; `Exposure.net = gross` — сумма открытых
  matched-позиций события. Модель вынесена как открытый **`Q-0039`** (до Gate 1
  `CAP-LEDGER`/`CAP-EXEC`; связан с `Q-0015`).
- Тесты: `LedgerFoldTest` (8 сценариев свёртки); `JdbcLedgerAdapterTest` (Testcontainers
  `postgres:14.5`, чистый Postgres + Liquibase: итоговая схема, изоляция событий и
  проекций счетов, второй genesis отклоняется, roundtrip всех типов событий, порядок
  `commit_seq`, сериализация параллельного append на якоре счёта и отсутствие общего
  лока между счетами, проекции fill/экспозиции/портфеля).
- Сборка: подключён `spring-boot-starter-liquibase` (в Boot 4 Liquibase-автоконфигурация
  вынесена в отдельный стартер — без него changelog не применялся); добавлены
  testcontainers `1.21.4`.
- Документы: `ADR-0016`/`ADR-0017` — «где реализовано» дополнено адаптером и тестами;
  `tasks.md` `add-accounts` — закрыты пункты миграции на чистом Postgres и проверок
  изоляции/уникальности/порядка, добавлен раздел ledger-адаптера; `Q-0039` в реестре;
  `STATE.md`, `03-domain-model.md`, `04-capability-map.md` выровнены.

**Отложили:** семантику свёртки исполнения до Gate 1 (`Q-0039`); сервисную транзакцию
check-and-reserve (`Q-0022`); `catalog`-резолв, `feed-csv`, `PaperVenueAdapter`, replay.

**Следующий шаг:** `catalog`-резолв, `feed-csv` адаптер, `PaperVenueAdapter`,
replay завершённого сезона — по `STATE.md`.

Проверки: `mvn test` зелёный (29 тестов, включая Testcontainers Postgres);
`openspec validate add-accounts --strict` и `add-feed --strict` зелёные.
Ветка `spec/s09-ledger-adapter`.

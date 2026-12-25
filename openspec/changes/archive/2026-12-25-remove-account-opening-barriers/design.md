# remove-account-opening-barriers — design

## Решение (`ADR-0026`)
- Количественные барьеры открытия отменены: `max_openings`, `opening_window`,
  `min_interval`, `post_stop_delay`, `min_genesis_amount` не задаются и не проверяются.
- Сохраняются: право `ACCOUNT_OPEN` (`ADR-0022`), холодная операция открытия
  (`ADR-0018`, `ADR-0019`), журнал открытий отдельно от касаний (`REQ-CONTROL-006`).
- `R-12` — принятый риск: новый счёт (в т.ч. после останова/исчерпания и тому же
  владельцу/инициатору) открывается без задержек; в журнале остаётся ссылка
  `relatedStoppedAccountId` на последний остановленный/исчерпанный счёт.

## Код и схема
- `control/domain/AccountOpeningRules.kt` (вместо `OpeningBarriers.kt`): проверка
  только права `ACCOUNT_OPEN`; возвращает ссылку на последний остановленный счёт.
- `ControlModels.kt`: удаляются `BarrierProfile`, `OpeningBarrierParams`, `BarrierConfig`
  и коды отказов барьеров; `AccountOpening` теряет снимок параметров, сохраняет
  `relatedStoppedAccountId`.
- `ControlPorts`/`JdbcControlStore`: удаляются `barrierConfigs`, `currentBarrierConfig`,
  `appendBarrierConfig`, `lockUser`, `openingsByActor`; `account_stop` и
  `accountStopsFor` остаются для ссылки в журнале.
- Схема `control/2026-12-25-control.sql`: удаляется `opening_barrier_config`;
  из `account_opening` убираются `barrier_config_version` и пять колонок параметров.
- `report`: строка открытия без `barrierConfigVersion`/`barrierParams`.

## Альтернативы
- (A) отменить количественные барьеры — выбрано (`Q-0038`, `ADR-0026`).
- (B) оставить механизм и не задавать значения — отклонено: в live незаданный параметр
  означал бы отказ открытия, что противоречит ответу «ограничений нет».
- (C) отменить и право/холодную операцию — отклонено: ломает `ADR-0018`, `ADR-0019`,
  `ADR-0022` и границу `NFR-05`/M2.

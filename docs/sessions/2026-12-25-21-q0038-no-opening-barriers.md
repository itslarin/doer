---
id: SESSION-2026-12-25-21
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, QUESTIONS, ADR-0023, ADR-0026, Q-0038, R-12, REQ-CONTROL-005, REQ-CONTROL-006, REQ-REPORT-004]
---

# 2026-12-25 · 21 — `Q-0038`: отмена количественных барьеров открытия счёта

**Цель сессии:** закрыть `Q-0038` решением «ограничений на открытие нового счёта нет»
и синхронизировать `ADR`/спеки/код/схему/тесты/документы.
**Exit:** `ADR-0026` принят, `Q-0038` закрыт, дельты `control`/`report` синхронизированы,
`mvn verify` и `openspec validate --specs --strict` зелёные, `STATE.md`/сессия/коммит.

## Решили

- **Ответ на `Q-0038` (вариант A).** Количественных барьеров открытия счёта нет:
  `max_openings`, `opening_window`, `min_interval`, `post_stop_delay`,
  `min_genesis_amount` не задаются и не проверяются. Причина: счета открываются в
  интересах внутренних пользователей (`User`), владелец может не совпадать с
  инициатором (`ADR-0022`); внешние счета на третьих лиц остаются non-goal.
- **Что сохраняется.** Право `ACCOUNT_OPEN`, холодная provisioning-операция открытия
  (`ADR-0018`, `ADR-0019`, `ADR-0022`) и append-only журнал открытий отдельно от
  касаний (`REQ-CONTROL-006`, `REQ-REPORT-004`); отказ до genesis не создаёт счёт,
  genesis и запись журнала.
- **`R-12` принят как осознанный риск.** Останов/исчерпание одного счёта не
  ограничивает открытие нового счёта, в том числе тому же владельцу/инициатору;
  новый счёт — отдельный закрытый конверт, не пополнение (инвариант 6 сохранён).
  Ссылка `relatedStoppedAccountId` в журнале сохраняет наблюдаемость для аудита.
- **`ADR-0026`** — новое решение: заменяет п. 2–4 `ADR-0023` и п. 4 `ADR-0018`;
  `Q-0038` закрыт; строка `Q-0038` из таблицы «Числа, которых здесь нет» в `05-nfr.md`
  удалена.
- **Спеки.** `REQ-CONTROL-005` переписан: только право `ACCOUNT_OPEN` и холодная
  операция, без количественных барьеров и fail-closed по незаданным параметрам;
  `REQ-CONTROL-006` и `REQ-REPORT-004` — без снимка параметров барьеров. Дельта
  `control`/`report` синхронизирована; change архивирован
  `openspec/changes/archive/2026-12-25-remove-account-opening-barriers/`.
- **Код и схема.** `BarrierProfile`/`OpeningBarrierParams`/`BarrierConfig`, коды
  отказов барьеров, `configureBarriers`, `lockUser`, `openingsByActor` удалены;
  `OpeningBarriers` заменён `AccountOpeningRules` (проверка только права, возврат
  ссылки на последний остановленный счёт). Схема `2026-12-25-control.sql`: удалены
  `opening_barrier_config` и колонки параметров/версии из `account_opening`;
  `account_stop` и `related_stopped_account_id` сохранены. Отчёт
  (`AccountOpeningReportRow`, `BuildAccountReport`) без снимка параметров.
- **Тесты.** `AccountOpeningRulesTest` (3), `ControlServiceTest` (6: без права,
  повторное открытие и после останова), `ControlServiceIT` (5 на Postgres: в схеме
  нет таблицы/колонок барьеров, атомарное открытие, отказ без права, повтор после
  останова и ссылка в журнале), `AccountReportTest` (1).

## Отложили

- Детектор холодного состояния (`Q-0011`) — по-прежнему только граница вызова.
- Отложенное ослабление параметров конфигурации счёта и стоп — `REQ-CONTROL-001`/
  `REQ-CONTROL-002` вне среза.
- Gate M1/live — блокируют `Q-0024` (execution haircut) и числа `05-nfr.md`
  (`Q-0005`, `Q-0014` и др.); `Q-0038` больше не блокирует.
- Новый срез не выбран: следующий шаг — по `STATE.md` (`CAP-RISK`/`CAP-STAKING` или иной).

## Следующий шаг

Выбрать и зафиксировать следующий срез (кандидат — `CAP-RISK`/`CAP-STAKING`) с
Gate 1/exit criteria; сводка открытых вопросов в `STATE.md` синхронизирована с
`questions.md` (`Q-0007`/`Q-0008`/`Q-0019` добавлены).

## Проверки

`mvn verify` — BUILD SUCCESS: 149 unit-тестов (0 failures, 0 errors), failsafe — 8 IT
(ControlServiceIT 5, OrderReservationServiceIT 2, ReplaySmokeIT 1), 0 failures/errors.
`openspec validate --specs --strict` — 8 passed, 0 failed; активных change нет.
Ветка `main`.

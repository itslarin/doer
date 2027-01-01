---
id: ADR-0026
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [Q-0038, Q-0035, ADR-0017, ADR-0018, ADR-0019, ADR-0022, ADR-0023, R-12, sessions/2026-12-25-21-q0038-no-opening-barriers]
open_questions: []
---
# ADR-0026: Отмена количественных барьеров открытия счёта

## Контекст
`ADR-0023` ввёл проверяемый механизм количественных барьеров открытия нового счёта
(лимит/частота/интервал, задержка после останова/исчерпания, минимальный стартовый
капитал) в холодной конфигурации, а числовые значения оставил `Q-0038`. Ответ на
`Q-0038` (2026-12-25): количественных ограничений на открытие нового счёта нет —
`Account` открывается в интересах внутренних пользователей (`User`), владелец может
не совпадать с инициатором (`ADR-0022`), поэтому лимиты по инициатору/владельцу и
минимальный капитал не вводятся. Внешние счета на третьих лиц остаются non-goal
(`AGENTS.md`, `01-scope.md`); решение касается только внутреннего `Account`.

Варианты: (A) отменить количественные барьеры целиком, сохранив право `ACCOUNT_OPEN`,
холодную операцию и журнал открытий; (B) оставить механизм и не задавать значения —
в live незаданный параметр означал бы отказ открытия (`ADR-0023`), что противоречит
ответу «ограничений нет»; (C) отменить и право/холодную операцию — ломает `ADR-0018`,
`ADR-0019`, `ADR-0022` и границу `NFR-05`/M2. Выбран **A**.

## Решение
1. **Количественных барьеров открытия нет (`Q-0038` закрыт).** Параметры
   `max_openings`, `opening_window`, `min_interval`, `post_stop_delay`,
   `min_genesis_amount` не задаются и не проверяются; холодной конфигурации барьеров
   (`opening_barrier_config`) и fail-closed по незаданным параметрам больше нет.
2. **Что сохраняется.** Открытие счёта — явная холодная provisioning-операция с
   правом `ACCOUNT_OPEN` (`ADR-0022`); стратегия, система и автоматика открывать счёт
   не могут (`ADR-0018`, `ADR-0019`). Перед genesis проверяется только право
   `ACCOUNT_OPEN`; отказ не создаёт счёт, genesis и запись журнала. Успешное открытие
   пишется в append-only журнал открытий отдельно от касаний `NFR-05`/M2
   (`REQ-CONTROL-006`, `REQ-REPORT-004`) с `actorId`, `ownerId`, временем, суммой
   genesis и ссылкой на остановленный/исчерпанный счёт при наличии.
3. **`R-12` — принятый риск.** Останов или исчерпание одного счёта не ограничивает
   открытие нового счёта, в том числе тому же владельцу или инициатору и без
   задержки. Это не пополнение существующего счёта: новый счёт — отдельный закрытый
   конверт с собственным genesis (инвариант 6 сохраняется). Ссылка
   `relatedStoppedAccountId` в журнале делает факт открытия после останова
   наблюдаемым в аудите и отчёте.
4. **Замена части `ADR-0023` и `ADR-0018`.** Пункты 2–4 `ADR-0023` (барьеры,
   параметры, поведение без значений) заменены настоящим ADR; пункты 1, 5, 6
   `ADR-0023` (право/холод, журнал, связь с `NFR-05`/M2) действуют. Пункт 4
   `ADR-0018` (барьеры открытия) изменён: барьеры отменены.
5. **Числа не добавляются в `05-nfr.md`.** Строка `Q-0038` из таблицы «Числа,
   которых здесь сознательно нет» удаляется: величин нет по решению, а не по
   ожиданию.

## Компромиссы
- `R-12` больше не компенсируется количественным барьером: после исчерпания счёта
  новый счёт можно открыть сразу. Компенсация — отдельная роль открытия, холодная
  операция, изоляция риска на счёт и журнал открытий; риск принят осознанно.
- Отмена барьеров упрощает модель (`AccountOpeningRules` вместо `OpeningBarriers`,
  нет таблицы конфигурации и снимка параметров в журнале) и снимает блокировку
  `live`/gate M1 по `Q-0038`; `Q-0024` (execution haircut) и числа `05-nfr.md`
  остаются блокировками live.
- Схема `account_opening` и журнал не хранят параметров барьеров: история открытий
  остаётся аудитом факта, инициатора, владельца, суммы и связи с остановленным счётом.

## Где реализовано/обеспечено
- Требования: `openspec/specs/control/spec.md` (`REQ-CONTROL-005`, `REQ-CONTROL-006`),
  `openspec/specs/report/spec.md` (`REQ-REPORT-004`); change
  `openspec/changes/archive/2026-12-25-remove-account-opening-barriers/`.
- Код: `src/main/kotlin/com/example/doer/control/domain/AccountOpeningRules.kt`
  (проверка только права `ACCOUNT_OPEN`, ссылка на последний остановленный счёт),
  `src/main/kotlin/com/example/doer/control/ControlModels.kt` (без `BarrierProfile`/
  `OpeningBarrierParams`/`BarrierConfig` и кодов отказов барьеров),
  `src/main/kotlin/com/example/doer/control/ControlPorts.kt` (без конфигурации
  барьеров и `lockUser`), `src/main/kotlin/com/example/doer/control/application/ControlService.kt`
  (`openAccount` без проверки барьеров), `src/main/kotlin/com/example/doer/control/adapter/outbound/jdbc/JdbcControlStore.kt`,
  `src/main/kotlin/com/example/doer/report/AccountReport.kt`,
  `src/main/kotlin/com/example/doer/report/application/BuildAccountReport.kt`.
- Схема: `src/main/resources/db/changelog/control/2026-12-25-control.sql` — нет
  `opening_barrier_config` и колонок параметров в `account_opening`; `account_stop`
  и `related_stopped_account_id` сохранены для аудита ссылки.
- Тесты: `src/test/kotlin/com/example/doer/control/domain/AccountOpeningRulesTest.kt`
  (нет права — отказ; без ограничений; ссылка на последний остановленный счёт),
  `src/test/kotlin/com/example/doer/control/ControlServiceTest.kt` (отказ без права
  без побочных эффектов; повторное открытие и после останова допустимы),
  `src/test/kotlin/com/example/doer/control/ControlServiceIT.kt` (Postgres/Testcontainers:
  в схеме нет таблицы/колонок барьеров, атомарное открытие, отказ без права, повтор
  после останова и ссылка в журнале), `src/test/kotlin/com/example/doer/report/AccountReportTest.kt`.
- Документы: `docs/questions.md` (`Q-0038` закрыт), `docs/01-scope.md` (`R-12`),
  `docs/02-glossary.md`, `docs/03-domain-model.md`, `docs/04-capability-map.md`,
  `docs/05-nfr.md`, `docs/journeys/J-06-bankroll-exhaustion.md`, `docs/STATE.md`;
  `ADR-0023`, `ADR-0018` помечены как частично заменённые/изменённые.
  Сессия: `docs/sessions/2026-12-25-21-q0038-no-opening-barriers.md`.

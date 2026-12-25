---
id: SESSION-2026-12-25-19
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-accounts, REQ-CONTROL-003..006, REQ-REPORT-004, ADR-0022, ADR-0023, ADR-0024]
---

# 2026-12-25 · 19 — `CAP-CONTROL`/`CAP-REPORT`: роли, барьеры открытия и журнал

**Цель сессии:** реализовать `CAP-CONTROL`/`CAP-REPORT` по `REQ-CONTROL-003…006`,
`REQ-REPORT-004` (`ADR-0022`, `ADR-0023`), задачи 26–31 `add-accounts`.
**Exit:** 6 задач отмечены, `mvn verify` зелёный (включая тесты ролей/барьеров/журнала),
`openspec validate add-accounts --strict` зелёный, `STATE.md`/сессия/коммит обновлены.

## Решили

- **Словарь и роли (задача 26).** `UserId`, `OpeningId` — в `shared/Model.kt`.
  `control/ControlModels.kt`: `Role` (`OWNER`/`WORK`/`VIEW`), `User`,
  `AccountMembership`, `AccountOperation` (`READ`/`CONFIGURE`/`STOP_START`/
  `MANAGE_MEMBERSHIP`). `ACCOUNT_OPEN` — `AccountOpenAuthority` (функциональный порт),
  реализация из bootstrap-конфигурации `doer.control.account-open-user-ids`
  (`ControlProperties`, пустой список = fail closed); в доменную модель и таблицы
  право не входит. Схема `2026-12-25-control.sql`: `control_user`,
  `account_membership` с частичным уникальным индексом `ux_account_membership_owner`
  (ровно один `OWNER` на счёт) и `CHECK (role IN ...)`.
- **Граница доступа (задача 27).** `ControlService` (composition: `ControlStore`,
  `LedgerPort`, `ClockPort`, `AccountOpenAuthority`, `TransactionRunner`) проверяет
  роль до записи: `authorize` (матрица операций), `grantMembership`/`revokeMembership`
  (только `OWNER` своего счёта; `WORK`/`VIEW`; второй `OWNER` → `SECOND_OWNER`;
  владелец не отзывается → `OWNER_CANNOT_BE_REVOKED`; отказ без побочных эффектов).
  `TransactionRunner` — порт границы транзакции; Spring-реализация через
  `TransactionTemplate` (`ControlConfiguration`), `JdbcControlStore` — `@Component`.
- **Барьеры открытия (задача 28).** `OpeningBarrierParams` (`maxOpenings`,
  `openingWindow`, `minInterval`, `postStopDelay`, `minGenesisAmount`; все `null` —
  не заданы; пара `maxOpenings`+`openingWindow` валидируется вместе), `BarrierConfig`
  (`version`, версия 0 — `UNCONFIGURED`), `BarrierProfile` (`PAPER`/`LIVE` — профиль
  жёсткости политики, не режим исполнения/live-адаптер, `ADR-0013`). Чистая проверка
  `OpeningBarriers.check`: право `ACCOUNT_OPEN`; в `LIVE` любой незаданный параметр —
  `BARRIER_CONFIG_INCOMPLETE` (fail closed, значение по умолчанию не подставляется);
  в `PAPER` незаданные проверки пропускаются; лимит открытий за скользящее окно
  (`OPEN_LIMIT_EXCEEDED`), минимальный интервал (`OPEN_INTERVAL_TOO_SHORT`), задержка
  после останова/исчерпания по инициатору/владельцу (`POST_STOP_DELAY_ACTIVE`),
  минимальный genesis (`GENESIS_BELOW_MINIMUM`). Версии конфигурации — append-only
  `opening_barrier_config` (`appendBarrierConfig` = `MAX(version)+1`), холодная
  операция `configureBarriers`; числовые значения — `Q-0038` (не задаются).
  Холодное состояние — граница вызова (отдельная cold-операция), детектор ждёт `Q-0011`.
- **Атомарное открытие и журнал (задачи 28–29).** `ControlService.openAccount` в
  одной транзакции (лок `control_user` инициатора сериализует проверку окна/интервала):
  проверка права/пользователей/барьеров → `account` + якорь `ledger_envelope_anchor` +
  genesis `EnvelopeOpened` (через `LedgerPort`, присоединяется к общей транзакции) +
  членство `OWNER` указанного владельца + запись `account_opening`; отказ по барьеру
  не создаёт ни одной строки. Инициатор членство не получает. Журнал append-only:
  `accountId`, `actorId`, `ownerId`, `openedAt`, `genesisAmount`, снимок
  `barrierConfigVersion` и значений параметров, `relatedStoppedAccountId` (последний
  остановленный/исчерпанный счёт того же владельца/инициатора). `account_stop` —
  факт останова/исчерпания для `post_stop_delay` (сам стоп `REQ-CONTROL-002` вне среза;
  `recordAccountStop` — порт для будущего продюсера и тестов).
- **Отчёт (задача 30).** `report/AccountReport.kt` (`AccountReport`,
  `AccountOpeningReportRow`) и `report/application/BuildAccountReport.kt`: строка
  открытия читается из журнала `CAP-CONTROL` и показывается отдельно от
  `humanTouchesInWorkCycle = 0` (`NFR-05`/M2); журнал не влияет на денежные проекции.
  `ReportConfiguration` — бин `BuildAccountReport`.
- **Тесты (задача 31).** Unit: `ControlServiceTest` (9: право открытия ≠ право работы;
  второй `OWNER`; отказ без побочных эффектов; paper без параметров; отказ барьера не
  создаёт счёт/genesis/журнал; live fail closed; лимит за окно и интервал; задержка
  после останова и ссылка в журнале; версии конфигурации и снимок), `OpeningBarriersTest`
  (5: чистая логика барьеров), `AccountReportTest` (1: строка открытия отдельно от
  касаний, проекции другого счёта не меняются), `AccountModelTest` (+ новые ID-типы).
  Интеграция: `ControlServiceIT` (6 на Postgres/Testcontainers: миграция control после
  accounts, уникальность `OWNER` схемой и сервисом, атомарное открытие + genesis +
  журнал + отчёт, отказ барьера не оставляет строк, fail closed live, `post_stop_delay`
  и ссылка на остановленный счёт).
- **Документы.** `tasks.md` `add-accounts` — задачи 26–31 отмечены (34/35; осталась
  задача 18 — `Q-0039`/`Q-0022`). `ADR-0022`, `ADR-0023` — `L3-implementable`,
  заполнен раздел «Где реализовано/обеспечено»; `STATE.md` обновлён. Заодно поправлены
  пути к схеме отчёта валидации в `ValidationReportJsonTest` и
  `ValidationReportBuilderTest` после архивации `add-validate`
  (`openspec/changes/archive/2026-12-25-add-validate/design/validate-report.schema.json`).

## Отложили

- Детектор холодного состояния (`Q-0011`) — открытие остаётся явной cold-операцией
  без рабочего входа; буквальная проверка «система в холодном состоянии» не выдумывается.
- Числовые значения барьеров (`Q-0038`) — значения не задаются; в paper при незаданных
  действуют право и холодная операция, в live незаданный параметр = отказ.
- Отложенное ослабление параметров барьеров (асимметрия `ADR-0004`) и версии
  конфигурации счёта/стоп сцены — `REQ-CONTROL-001`/`REQ-CONTROL-002`, не входили в
  задачи 26–31.
- Gate 1 `CAP-LEDGER`/`CAP-EXEC` — блокируют `Q-0039` (семантика свёртки исполнения) и
  `Q-0022` (граница транзакции check-and-reserve). Gate M1/live — без изменений.
- Новых `Q` и `ADR` нет.

## Следующий шаг

Сессия 20: выбор следующего среза — снятие `Q-0039`/`Q-0022` и Gate 1
`CAP-LEDGER`/`CAP-EXEC` (закрывает последнюю задачу `add-accounts` и открывает путь к
исполнению) либо иной приоритет по `STATE.md`; затем архивация `add-accounts` после
закрытия задачи 18.

## Проверки

`mvn verify` — BUILD SUCCESS: 144 unit-теста (0 failures, 0 errors; включая
`ControlServiceTest` 9, `OpeningBarriersTest` 5, `AccountReportTest` 1, Testcontainers
Postgres `JdbcLedgerAdapterTest`), failsafe — 7 IT (0 failures, 0 errors; включая
`ControlServiceIT` 6 и `ReplaySmokeIT` 1). `openspec validate add-accounts --strict` и
`openspec validate --specs --strict` зелёные. Ветка `main`.

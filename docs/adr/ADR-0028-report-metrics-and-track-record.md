---
id: ADR-0028
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [REQ-REPORT-001..004, ADR-0005, ADR-0010, ADR-0017, ADR-0020, ADR-0024, ADR-0027, Q-0007, Q-0008, Q-0033, sessions/2026-12-25-28-choose-report-slice, sessions/2026-12-25-29-add-report]
open_questions: [Q-0007, Q-0008]
---
# ADR-0028: Контракт отчёта счёта, track record Source/Strategy и целей M4/M1

## Контекст
Срез `CAP-REPORT` (выбран в сессии 28) должен перевести `REQ-REPORT-001…003` из
`L2` в `L3-implementable`: зафиксировать состав и границы метрик счёта, формат
track record `Source`/`Strategy` и правила целей M4/M1 на счёт. `REQ-REPORT-004`
уже реализован (`AccountReport`, строка открытия отдельно от касаний). Открытые
`Q-0007` (доля авто-разрешения и TTL — территория `CAP-INTAKE`) и `Q-0008` (валюта)
не блокируют срез: без intake доля авто-разрешения отсутствует (`null`), деньги в
paper-единицах. Требуется машиночитаемый контракт отчёта и хранилище атрибуции
`Source`/`Strategy`, не смешивающее счета и версии конфигурации.

## Решение

1. **Отчёт счёта — чистая проекция своего счёта.**
   `AccountReport` собирается по `accountId` из его Ledger-потока
   (`LedgerPort.events(accountId)` в порядке `commit_seq`), ордеров/сделок того же
   счёта, конфигурации и журнала открытий этого счёта за окно `[from, to)`.
   Чтение не пишет событий и не меняет конфигурацию; другие счета не читаются и в
   отчёт не попадают. Отчёт — окно наблюдения: действий из него не следует
   (`ADR-0005`, `J-08`). Окно полуоткрытое: `from` включительно, `to` исключительно;
   момент отчёта `generatedAt` и `reportId` (uuidv7) — параметры сборки.

2. **Определения метрик (`account-report-v1`).**
   Денежные величины — paper-единицы (`Money`, `Q-0008`), доли — `BigDecimal` в
   `[0,1]` (или иная явная шкала), в JSON — строки `BigDecimal`:
   - `realized_pnl` (абсолютный P&L) — сумма `PositionSettled.profit` по событиям окна
     минус сумма `Fee.amount` окна. `PositionVoided` возвращает ставку и прибыли не
     даёт; `Withdrawal` — отдельный смысл и в P&L не входит. Нереализованные ставки
     открытых позиций в P&L не входят (они видны в `closing_bankroll`). Альтернатива
     «дельта Bankroll за окно» отвергнута: смешивала бы движение денег с
     нереализованными позициями и выводами и расходилась бы с `ReplayReport` и
     `CAP-VALIDATE`.
   - `turnover` — сумма исполненных ставок (`filled`) по позициям, расчёт/возврат
     которых (`PositionSettled`/`PositionVoided`) произошёл в окне; ставка ордера —
     сумма его fill-событий (для void — `returned`). `roi = realized_pnl / turnover`
     (округление 6 знаков `HALF_UP`), `null` при нулевом обороте. Совпадает с
     определениями `ReplayReport`/`validate`.
   - `max_drawdown` — максимум доли просадки от пика банкролла на точках окна (снимок
     на `from` и после каждого события окна), где просадка считается по семантике
     `LedgerFold`/`PortfolioSnapshot` (пик — по истории счёта с genesis). При
     отсутствии пика — `0`.
   - `fill_rate` — объёмный: `filled_volume / placed_volume` по ордерам,
     выставленным в окне (`OrderPlaced.leg.stake` — выставленный объём; fill-события
     этих ордеров до `to` — исполненный); `null`, если ордеров в окне нет. Альтернативы
     (доля ордеров с любым исполнением; доля полностью исполненных) отвергнуты: не
     различают частичное исполнение по размеру; объёмный fill rate показывает,
     какая доля заявленного объёма реально исполнена. `placed_volume`, `filled_volume`,
     `orders_placed` входят в контракт явно.
   - `auto_resolution_share` — наблюдаемая доля сигналов, разрешённых автоматически
     без оператора; в MVP-0 без `CAP-INTAKE` источников сигналов нет, поэтому
     значение `null` (не `0`). Шов — необязательный источник статистики intake;
     контракт допускает `null` и число `[0,1]`. Порог/TTL (`Q-0007`) — территория
     `CAP-INTAKE`; в отчёт как квота не входит.
   - `human_touches_in_work_cycle` — счётчик касаний человека к счёту/размеру ставки
     в рабочем цикле (`NFR-05`/M2). Рабочей операции касания не существует
     (`ADR-0002`), поэтому в MVP-0 счётчик равен нулю; открытие счёта показывается
     отдельной строкой и счётчик не меняет (`REQ-REPORT-004`, `ADR-0019`).
   - `opening` — строка открытия счёта (`AccountOpeningReportRow`, `REQ-REPORT-004`)
     сохраняется без изменений.

3. **Track record `Source` и `Strategy` — append-only атрибуция в разрезе счёта.**
   Вводится `SourceId` (идентификатор автора рекомендации; сама сущность `Source`
   появится с `CAP-INTAKE`). Запись `TrackRecordRecord` принадлежит ровно одному
   счёту и несёт: `recordId`, `accountId`, `sourceId`, `strategyVersion` (версия
   `Strategy` этого счёта, действовавшая при рассмотрении рекомендации),
   `recommendationId` (идентификатор рекомендации/сигнала, в MVP-0 — синтетический
   в тестах), опциональные `bundleId`/`orderId`, `recordedAt`, `outcome`
   (`WON`/`LOST`/`NOT_ACTIONABLE`/`UNRESOLVED` — категории доменной модели),
   `strategyDecision` (`COMPOSED`/`REFUSED`/`NOT_APPLICABLE`), `turnover`,
   `realizedPnl`.
   - Источник отвечает за рекомендацию: сводка `Source` считает `outcome` по всем
     записям окна. Отказ стратегии (`strategyDecision = REFUSED`) не меняет исход
     рекомендации и не считается убытком источника.
   - Стратегия отвечает за композицию и сайзинг: сводка `Strategy` по
     `strategyVersion` считает `recommendations` (все записи с известным решением),
     `composed` (`COMPOSED`), `refused` (`REFUSED`), исходы только по `COMPOSED`
     (отказ композиции — не `LOST`), `turnover`/`realizedPnl`/`roi` — только по
     `COMPOSED`. `NOT_APPLICABLE` (рекомендация не дошла до стратегии) в composed/
     refused не входит.
   - Хранилище `TrackRecordStore` — append-only, только `append` и выборка по
     `accountId` за окно; таблица `track_record_entry` (миграция
     `report/2026-12-26-track-record.sql`) с ведущим `account_id` и FK на `account`.
     `strategyVersion` хранится строкой и не переписывается: смена версии
     конфигурации создаёт новую строку track record, прежняя сохраняется для аудита.
     Альтернатива «дополнять `OrderPlaced` в ledger полями `SourceId`/версии»
     отвергнута: ledger — источник истины о деньгах, а track record включает
     неисполненные/недействительные рекомендации и должен быть отдельной
     append-only проекцией; кросс-счётность исключается `account_id`. Альтернатива
     «хранить track record только в памяти» отвергнута: история версий должна
     переживать перезапуск и смену конфигурации.

4. **Цель M4 — на счёт, по полным месяцам.**
   `M4GoalProgress` в отчёте счёта: `target_monthly_average = 50 000` (paper-единицы
   до `Q-0008`, число из `00-vision.md`), `horizon_months = 12`; `observed_months` —
   число полных календарных месяцев UTC, целиком лежащих в `[genesisAt, period.to)`
   (момент genesis — `EnvelopeOpened` счёта); `average_monthly_pnl` — среднее
   `realized_pnl` этих полных месяцев (6 знаков `HALF_UP`), `null` без полных месяцев;
   `horizon_reached = observed_months >= 12`. Неполный первый месяц в среднюю не
   входит: иначе результат зависел бы от даты открытия. M4 остаётся целью на
   горизонте, а не месячной квотой: в отчёте нет флага «выполнено» и нет действия
   «пополнить/повысить ставку» (`ADR-0005`, `ADR-0020`).

5. **Критерии M1 — на счёт; отчёт не выдаёт допуск.**
   `M1Criteria` в отчёте счёта: константные критерии `ADR-0010`/`ADR-0024`
   (`CLV > 0 out-of-sample, 95%, Shin и proportional, знак совпадает`; подтверждающая
   `ROI >= 0.02 net`), статус `NOT_EVALUATED`/`GRANTED`/`REFUSED` и коды причин
   отказа из свидетельства валидации **этого** счёта; `certificate_admission`
   (`ADMITTED`/`CERTIFICATE_MISSING`/`CERTIFICATE_STALE` или `null` без проверки) —
   результат `CertificateAdmission` для текущей тройки счёта. Свидетельство
   приходит в сборку как `AccountM1Evidence` для того же `accountId`; свидетельство
   или сертификат другого счёта отклоняется (не отображается). Без свидетельства —
   `NOT_EVALUATED` и `certificate_admission = null`. Допуск live по-прежнему даёт
   `GateM1`/`CertificateAdmission` (`REQ-RISK-003`), отчёт — только наблюдение.

6. **Справочная сводка по счетам.**
   `AccountReportsSummary` строится только из уже собранных `AccountReport` за одно
   окно (окна должны совпадать) и содержит по строке на счёт (`realized_pnl`,
   `closing_bankroll`, `m4_average_monthly_pnl`, `m4_horizon_reached`, `m1_status`) и
   `total_realized_pnl` — сумму по строкам. В контракте жёстко зафиксировано
   `reference_only = true` и `admission_basis = false`; сводка не подменяет цель
   счёта, не является выполнением M4 и не является основанием допуска (`ADR-0020`).
   Сборка сводки не читает ledger/config других счетов и не меняет отчёты счетов.

7. **Машиночитаемый контракт и детерминизм.**
   `design/account-report.schema.json` (`account-report-v1`) и
   `design/account-report-summary.schema.json` (`account-report-summary-v1`).
   Kotlin-типы — в `report`, JSON-кодек `AccountReportJson` (encode/decode,
   round-trip): дроби и деньги — plain-строки `BigDecimal`, `null` явные, массивы
   упорядочены канонически (`sources` по `source_id`, `strategies` по
   `strategy_version`, `accounts` по `account_id`); одинаковый вход даёт одинаковый
   JSON. Формат повторяет стиль `validate-report-v1`.

## Компромиссы
- P&L реализованный (по расчётным позициям минус комиссии), а не дельта банкролла:
  сопоставим с `ReplayReport`/`CAP-VALIDATE`, но открытые позиции не попадают в P&L
  до расчёта; их стоимость видна в `closing_bankroll`.
- Fill rate объёмный: взвешивает частичные исполнения, но не показывает долю
  полностью исполненных ордеров; контракт раскрывает объёмы и число ордеров явно.
- Track record хранится отдельной append-only таблицей: включает неисполненные
  рекомендации и не трогает ledger, но требует нового хранилища и записи атрибуции
  будущим `CAP-INTAKE`/стратегией; в MVP-0 таблица может быть пустой.
- `Q-0007`/`Q-0008` не закрываются: доля авто-разрешения `null` без intake, деньги —
  paper-единицы; после решений контракт не ломается (nullable-поле и `Money`).
- M4 по полным UTC-месяцам: воспроизводимо и не зависит от даты открытия, но первый
  неполный месяц не участвует в средней.

## Миграция и откат
- Миграция `report/2026-12-26-track-record.sql` аддитивна (только новая таблица
  `track_record_entry` с FK на `account`); существующие таблицы не меняются.
- `AccountReport` расширяется полями метрик/track record/M4/M1; существующий
  `AccountOpeningReportRow` и `humanTouchesInWorkCycle` сохраняются. Изменение
  типа — в рамках change `add-report`, существующие тесты `AccountReportTest`
  адаптируются.
- Откат: удаление новой таблицы/полей отчёта и изменение сборки; ledger, risk,
  control, validate и миграции других модулей не затрагиваются.

## Открытые вопросы
- `Q-0007` — доля авто-разрешения и TTL (`CAP-INTAKE`, MVP-2): в отчёте `null` без
  intake; порог/TTL не утверждаются.
- `Q-0008` — валюта учёта: до решения — paper-единицы (`Money`).
- `Q-0005` — реалистичный ROI/M4: числа не выдумываются, цель 50 000 — из
  `00-vision.md`.

## Где реализовано/обеспечено
- Требования: основная спека `openspec/specs/report/spec.md` (`REQ-REPORT-001…004`,
  синхронизирована с дельтой); дельта
  `openspec/changes/archive/2026-12-25-add-report/specs/report/spec.md`
  (`REQ-REPORT-001…003`, `REQ-REPORT-004` сохраняется).
- Контракты: `openspec/changes/archive/2026-12-25-add-report/design.md`,
  `openspec/changes/archive/2026-12-25-add-report/design/account-report.schema.json`,
  `openspec/changes/archive/2026-12-25-add-report/design/account-report-summary.schema.json`.
- Реализация (сессия 30, `add-report/tasks.md` 13/13):
  - `src/main/kotlin/com/example/doer/shared/Model.kt` (`SourceId`);
  - `report/AccountReport.kt` (`ReportPeriod`, `AccountMetrics`, `M4GoalProgress`,
    `AccountM1Evidence`, `M1CriteriaView`, `AccountReport`),
    `report/TrackRecordModels.kt` (`TrackRecordRecord` и агрегаты),
    `report/AccountReportSummary.kt`, `report/TrackRecordStore.kt`,
    `report/AutoResolutionSource.kt`;
  - `report/domain/AccountMetricsCalculator.kt`, `TrackRecordAggregator.kt`,
    `M1Criteria.kt`; `report/application/BuildAccountReport.kt`,
    `BuildAccountReportSummary.kt`; `report/adapter/outbound/json/AccountReportJson.kt`;
  - `report/adapter/outbound/jdbc/JdbcTrackRecordStore.kt`, `report/ReportConfiguration.kt`;
  - публичный доступ к проекциям Ledger — `src/main/kotlin/com/example/doer/ledger/LedgerProjections.kt`
    (делегирует `LedgerFold`, чтобы `report` не зависел от внутренних типов `ledger`);
  - миграция `src/main/resources/db/changelog/report/2026-12-26-track-record.sql`
    (`track_record_entry`), включена в `db/changelog/db.changelog-master.yaml`.
- Тесты: `report/ReportModelsTest.kt`, `report/domain/AccountMetricsCalculatorTest.kt`,
  `report/domain/TrackRecordAggregatorTest.kt`, `report/BuildAccountReportTest.kt`,
  `report/BuildAccountReportSummaryTest.kt`, `report/AccountReportJsonTest.kt`,
  `report/adapter/outbound/jdbc/TrackRecordStoreIT.kt`, `report/ReportModuleTest.kt`,
  `report/AccountReportTest.kt`, обновлён `control/ControlServiceIT.kt`.
- Change `add-report` архивирован (`2026-12-25-add-report`, 13/13 задач).
- Сессии: `docs/sessions/2026-12-25-29-add-report.md`,
  `docs/sessions/2026-12-25-30-implement-add-report.md`,
  `docs/sessions/2026-12-25-31-archive-add-report.md`.

# Tasks

## 1. Документы и контракты (Gate 1)
- [x] 1.1 `ADR-0028`; дельта `report` (`REQ-REPORT-001…003`, `004` сохраняется),
  `design.md`, `design/account-report.schema.json`,
  `design/account-report-summary.schema.json`, `tasks.md`;
  `openspec validate add-report --strict` зелёный, JSON-схемы разбираются как JSON

## 2. Модель отчёта и метрики
- [x] 2.1 `shared/Model.kt`: `SourceId`; `report` — типы `ReportPeriod`,
  `AccountMetrics`, `TrackRecordRecord`/`TrackRecordOutcome`/`StrategyDecision`/
  `TrackRecordCounts`/`SourceTrackRecordRow`/`StrategyTrackRecordRow`/
  `TrackRecordReport`, `M4GoalProgress`, `M1Status`/`AccountM1Evidence`/
  `M1CriteriaView`, расширенный `AccountReport`, `AccountSummaryRow`/
  `AccountReportsSummary`; тесты инвариантов (окно `from < to`, счётчики ≥ 0,
  `referenceOnly=true`/`admissionBasis=false`, `AccountReport` без чужих полей)
- [x] 2.2 Чистые функции `report/domain`: расчёт метрик по событиям счёта
  (`openingBankroll`/`closingBankroll`, `realizedPnl` с комиссиями, `turnover` по
  расчётным позициям, `roi` либо `null`, `maxDrawdown` по `LedgerFold`,
  `fillRate` либо `null`, `placedVolume`/`filledVolume`/`ordersPlaced`), M4 по полным
  UTC-месяцам (`observedMonths`, `averageMonthlyPnl`, `horizonReached`); юнит-тесты
  на сценарии `REQ-REPORT-001` (включая убыточный месяц, пустые метрики `null`,
  частичный fill, комиссии, неполный первый месяц, 12 полных месяцев)

## 3. Track record Source/Strategy
- [x] 3.1 `TrackRecordStore` (append-only, выборка по `accountId` и `[from, to)`),
  in-memory реализация для тестов, `report/adapter/outbound/jdbc/JdbcTrackRecordStore.kt`,
  миграция `src/main/resources/db/changelog/report/2026-12-26-track-record.sql`
  (`track_record_entry`, FK на `account`, CHECK исходов/решений, индекс с ведущим
  `account_id`), подключение в `db.changelog-master.yaml`; тест
  `TrackRecordStoreIT` на чистом Postgres (append, фильтр счёта/окна, история не
  переписывается)
- [x] 3.2 Агрегация track record: `sources` по `sourceId`, `strategies` по
  `strategyVersion`; `REFUSED` не портит статистику источника, отказ учтён в
  стратегии отдельно, `NOT_APPLICABLE` не входит в composed/refused, исходы/оборот/P&L
  стратегии только по `COMPOSED`, категории `WON`/`LOST`/`NOT_ACTIONABLE`/
  `UNRESOLVED`; юнит-тесты на сценарии `REQ-REPORT-002` (один источник в двух
  счетах, смена версии стратегии, отказ композиции, категории, сортировка строк)

## 4. Сборка отчёта и справочная сводка
- [x] 4.1 `BuildAccountReport`: собирает `AccountReport` по `accountId` из Ledger
  своего счёта, `ControlStore.opening` и `TrackRecordStore`; строка открытия
  отдельно от `humanTouchesInWorkCycle = 0` (`REQ-REPORT-004` сохранён); отчёт не
  пишет событий/не меняет конфигурацию; юнит-тесты на `REQ-REPORT-001`/`004`
  (месячный отчёт счёта A без метрик B, изоляция счетов, без побочных эффектов)
- [x] 4.2 `M1CriteriaView` из `AccountM1Evidence`: `NOT_EVALUATED` без свидетельства,
  `GRANTED`/`REFUSED` + `refusalCodes` + `certificateAdmission` своего счёта;
  чужое свидетельство (`accountId != accountId`) отклоняется; константа
  `roiNetThreshold` равна `GateM1.MIN_ROI_NET`; юнит-тесты `REQ-REPORT-003`
  (критерии своего счёта, отсутствие валидации)
- [x] 4.3 `BuildAccountReportSummary`: одно окно для всех отчётов, строки по
  `accountId`, `totalRealizedPnl` — сумма, `referenceOnly=true`,
  `admissionBasis=false`, отчёты счетов не меняются; тесты сценариев
  `REQ-REPORT-003` (прибыль A не засчитывается B, справочная сводка, раздельные M4/M1)
- [x] 4.4 Шов доли авто-разрешения: `AutoResolutionSource` необязателен, без него
  `autoResolutionShare = null`; при заданном источнике значение из `[0,1]`
  валидируется, вне диапазона — отказ; юнит-тесты `Q-0007`-границы (без intake —
  `null`, не `0`)

## 5. JSON-контракт и wiring
- [x] 5.1 `report/adapter/outbound/json/AccountReportJson.kt`: `encode`/`decode` отчёта и
  сводки, канонический порядок массивов, `BigDecimal`-строки, `null` явный;
  `AccountReportJsonTest` — детерминизм и round-trip обоих контрактов, сверка ключей
  с `design/account-report.schema.json` и `design/account-report-summary.schema.json`
  (`additionalProperties: false`, `required`, `$defs`)
- [x] 5.2 `ReportConfiguration`: бины `BuildAccountReport` (LedgerPort, ControlStore,
  TrackRecordStore, ClockPort) и `BuildAccountReportSummary`; `JdbcTrackRecordStore`
  как `@Component`; `ModularityTest` зелёный (границы модулей, domain без Spring)

## 6. Проверки и закрытие
- [x] 6.1 `mvn verify` зелёный (unit + Testcontainers IT), `openspec validate
  add-report --strict` и `openspec validate --specs --strict` зелёные; прочитать
  сценарии дельты `report` и сверить с тестами
- [x] 6.2 Синхронизировать основную спеку `report` с дельтой, обновить глоссарий
  (`SourceId`, `TrackRecord`), домен, `04-capability-map`, `05-nfr` (метрики
  отчёта), `STATE.md` (зрелость `report` — `L3-implementable`, Gate 1, следующие
  сессии), сессию; коммит `spec:`

## Workflow follow-up

- Архивировать change `add-report` после реализации и синхронизации основной спеки.
- Проверить архивную копию (дельта, design, schema, tasks) и зелёный `openspec
  validate --specs --strict`.

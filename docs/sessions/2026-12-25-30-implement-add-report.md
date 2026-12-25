---
id: SESSION-2026-12-25-30
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-report, ADR-0028, REQ-REPORT-001..004, ADR-0005, ADR-0010, ADR-0017, ADR-0020, ADR-0027, Q-0007, Q-0008]
---

# 2026-12-25 · 30 — реализация `add-report`

**Цель сессии:** реализовать change `add-report` по `tasks.md` — типы отчёта и
`SourceId`, чистые функции метрик и M4, `TrackRecordStore` + миграция,
`BuildAccountReport`/`BuildAccountReportSummary`, `AccountReportJson`, wiring;
синхронизировать основную спеку `report` и обновить `STATE.md`.
**Exit:** `mvn verify` и `openspec validate add-report --strict` /
`--specs --strict` зелёные; задачи 2.1–6.2 отмечены; `STATE.md`/сессия/коммит
обновлены; change готов к архивации.

## Решили

- **Модель отчёта (`report`, `shared`).** Добавлены `SourceId` (`shared/Model.kt`),
  `ReportPeriod` (`from < to`), `AccountMetrics`, `TrackRecordOutcome`/
  `StrategyDecision`/`TrackRecordCounts`/`TrackRecordRecord`/`SourceTrackRecordRow`/
  `StrategyTrackRecordRow`/`TrackRecordReport`, `M4GoalProgress`, `M1Status`/
  `AccountM1Evidence`/`M1CriteriaView`, расширенный `AccountReport` (инвариант:
  `m1.accountId == accountId`), `AccountSummaryRow`/`AccountReportsSummary`
  (`referenceOnly=true`, `admissionBasis=false` жёстко), `TrackRecordStore`,
  `AutoResolutionSource`. `TrackRecordRecord` не допускает ненулевые
  `turnover`/`realizedPnl` вне `COMPOSED`; `StrategyTrackRecordRow` требует
  `counts.total == composed` и `roi != null` ровно при положительном обороте.
- **Метрики (`AccountMetricsCalculator`).** Открывающий/закрывающий банкролл —
  `LedgerProjections.bankroll` (публичный доступ к свёртке `LedgerFold` в
  `ledger/LedgerProjections.kt`, чтобы `report` не зависел от внутреннего
  `ledger.domain`); `realized_pnl = Σ PositionSettled.profit − Σ Fee` окна;
  `turnover` — ставки расчётных/возвращённых позиций окна (fill-суммы до `to` или
  `returned` для void); `roi` 6 знаков или `null`; `max_drawdown` — максимум
  `portfolio.drawdown` на снимке `from` и после каждого события окна; объёмный
  `fill_rate` по ордерам, выставленным в окне, или `null`; `auto_resolution_share`
  валидируется `[0,1]` и `null` без источника; M4 — полные UTC-календарные месяцы
  в `[genesisAt, period.to)`, среднее с 6 знаками, `horizonReached = observed >= 12`.
- **Track record (`TrackRecordStore`, `TrackRecordAggregator`, JDBC).**
  Append-only порт `append`/`records(accountId, from, to)`; агрегатор фильтрует
  `accountId` и `[from, to)`, считает `sources` по `sourceId` (все исходы, `REFUSED`
  не портит источник), `strategies` по `strategyVersion` (`recommendations`,
  `composed`, `refused`, исходы/оборот/P&L/ROI только по `COMPOSED`), сортирует
  строки. `JdbcTrackRecordStore` + миграция
  `src/main/resources/db/changelog/report/2026-12-26-track-record.sql`
  (`track_record_entry`: PK uuid, FK на `account`, CHECK исходов/решений/неотрицательности
  и денег только для `COMPOSED`, индекс `(account_id, recorded_at, id)`), включена
  в `db.changelog-master.yaml`.
- **Сборка отчёта и сводка.** `BuildAccountReport` читает только `ledger.events`
  своего счёта, `ControlStore.opening` и `TrackRecordStore`; без побочных эффектов;
  `humanTouchesInWorkCycle = 0`; строка открытия сохраняется отдельно
  (`REQ-REPORT-004`). `M1Criteria` — константы `ROI_NET_THRESHOLD = 0.02`
  (тест сверяет с `GateM1.MIN_ROI_NET`), `CLV_PRIMARY`, `ROI_CONFIRMING`;
  свидетельство чужого счёта отклоняется `IllegalArgumentException`; без
  свидетельства — `NOT_EVALUATED`, пустые коды, `null`-сертификат.
  `BuildAccountReportSummary` требует непустой список, одно окно и уникальные счета,
  сортирует строки, `totalRealizedPnl` — сумма, отчёты не меняет.
- **JSON и wiring.** `AccountReportJson` (encode/decode отчёта и сводки) —
  plain-строки `BigDecimal`, явные `null`, канонический порядок (sources по
  `sourceId`, strategies по `strategyVersion`, accounts по `accountId`,
  `refusal_codes` по алфавиту), round-trip; `ReportConfiguration` — бины
  `BuildAccountReport` (LedgerPort, ControlStore, TrackRecordStore, ClockPort) и
  `BuildAccountReportSummary`; `JdbcTrackRecordStore` — `@Component`.
- **Документы.** `ADR-0028` обновлён (фактическая реализация, `LedgerProjections`,
  тесты, миграция); `design.md` — примечание о `LedgerProjections`; основная спека
  `openspec/specs/report/spec.md` синхронизирована с дельтой (все 4 требования,
  `REQ-REPORT-004` сохранён); глоссарий уточнён; `STATE.md` — фаза, зрелость
  (`report` `L3-implementable`, change активен 13/13), тесты, следующая сессия 31.

## Отложили

- Архивацию change `add-report` — следующий шаг (после проверки этого коммита).
- `Q-0007` (доля авто-разрешения/TTL), `Q-0008` (валюта), `Q-0005`, `Q-0019`,
  `Q-0004`, `Q-0015`, `Q-0024`, `Q-0014`/`Q-0041` — вне среза; live и Gate M1 не
  меняются (`ADR-0013`).

## Следующий шаг

Сессия 31: архивировать `add-report` (перенос change в архив, проверка
`openspec validate --specs --strict`), затем выбрать следующий срез и Gate 1.

## Проверки

- `mvn verify` — 218 unit + 15 IT, 0 failures/errors
  (IT: `AccountConfigStoreIT` 1, `ControlServiceIT` 6, `OrderReservationServiceIT` 2,
  `ReplaySmokeIT` 1, `TrackRecordStoreIT` 1, `RiskConstitutionStoreIT` 2,
  `StakingPolicyConfigStoreIT` 2).
- `openspec validate add-report --strict` — `Change 'add-report' is valid`.
- `openspec validate --specs --strict` — 8 passed, 0 failed.
- `AccountReportJsonTest` — детерминизм, round-trip и сверка ключей с
  `account-report.schema.json` / `account-report-summary.schema.json`.
- `TrackRecordStoreIT` — миграция на чистом Postgres, фильтр счёта/окна,
  append-only и CHECK схемы.
- Ветка `main`, коммит `code:`/`spec:` — при фиксации сессии.

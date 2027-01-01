# Design: add-report

## Контекст

См. `proposal.md`, `docs/adr/ADR-0028-report-metrics-and-track-record.md` и дельту
`specs/report/spec.md`. `report` уже содержит `AccountReport`/`BuildAccountReport`
только для `REQ-REPORT-004` (строка открытия отдельно от счётчика касаний) и
`ReportConfiguration`. `LedgerPort.events(accountId)` даёт поток событий счёта в
порядке `commit_seq`, `ControlStore.opening(accountId)` — журнал открытий,
`AccountConfigStore.history(accountId, kind)` — версии конфигурации,
`risk.PolicyCertificate`/`CertificateAdmission` и `validate.domain.GateM1` уже
задают критерии и проверку сертификата. Track record `Source`/`Strategy`, метрики и
цели M4/M1 в коде отсутствуют; `SourceId` в словаре нет.

## Goals / Non-Goals

**Goals:**
- `L3-implementable` контракт `account-report-v1`: метрики, track record, M4, M1,
  строка открытия, касания; справочная сводка `account-report-summary-v1`.
- Append-only track record в разрезе счёта и версии стратегии; контракт записи
  атрибуции для будущего `CAP-INTAKE`/стратегии.
- Детерминированный JSON-кодек и round-trip; изоляция счетов на типах и запросах.

**Non-Goals:**
- Реализация `CAP-INTAKE`/`Signal`/`Publication` и фактическая доля авто-разрешения:
  в MVP-0 `auto_resolution_share = null`, `Source`-сущность появится с intake.
- Пересчёт CLV/ROI gate M1 внутри отчёта: отчёт показывает критерии и свидетельство
  счёта, решение выдаёт `GateM1`/`CertificateAdmission`.
- Числа `Q-0005`, валюта `Q-0008`, порог/TTL `Q-0007`, live-пути (`ADR-0013`),
  изменение Gate M1.

## Decisions

### 1. Модель отчёта и окно

Новые типы в `report` (расширяют `AccountReport.kt`; старый `AccountReport`
становится полным отчётом):

```kotlin
data class ReportPeriod(val from: Instant, val to: Instant) {
    init { require(from.isBefore(to)) { "окно отчёта: from должен быть раньше to" } }
}

data class AccountMetrics(
    val openingBankroll: Money,
    val closingBankroll: Money,
    val realizedPnl: Money,
    val turnover: Money,
    val roi: BigDecimal?,               // null при turnover = 0
    val maxDrawdown: BigDecimal,        // доля [0,1]
    val fillRate: BigDecimal?,          // null без ордеров окна
    val placedVolume: Money,
    val filledVolume: Money,
    val ordersPlaced: Int,
    val autoResolutionShare: BigDecimal?, // null без CAP-INTAKE
)

enum class TrackRecordOutcome { WON, LOST, NOT_ACTIONABLE, UNRESOLVED }
enum class StrategyDecision { COMPOSED, REFUSED, NOT_APPLICABLE }

data class TrackRecordCounts(
    val won: Int, val lost: Int, val notActionable: Int, val unresolved: Int,
) {
    init { require(listOf(won, lost, notActionable, unresolved).all { it >= 0 }) }
    val total: Int get() = won + lost + notActionable + unresolved
}

data class TrackRecordRecord(
    val recordId: String,
    val accountId: AccountId,
    val sourceId: SourceId,             // shared/Model.kt
    val strategyVersion: String,
    val recommendationId: String,
    val bundleId: BundleId? = null,
    val orderId: OrderId? = null,
    val recordedAt: Instant,
    val outcome: TrackRecordOutcome,
    val strategyDecision: StrategyDecision,
    val turnover: Money = Money.ZERO,
    val realizedPnl: Money = Money.ZERO,
)

data class SourceTrackRecordRow(
    val sourceId: SourceId,
    val counts: TrackRecordCounts,
    val total: Int,
)

data class StrategyTrackRecordRow(
    val strategyVersion: String,
    val recommendations: Int,           // все записи версии в окне
    val composed: Int,                  // strategyDecision = COMPOSED
    val refused: Int,                   // strategyDecision = REFUSED
    val counts: TrackRecordCounts,      // исходы только COMPOSED
    val turnover: Money,                // только COMPOSED
    val realizedPnl: Money,             // только COMPOSED
    val roi: BigDecimal?,               // null при нулевом turnover
)

data class TrackRecordReport(
    val sources: List<SourceTrackRecordRow>,
    val strategies: List<StrategyTrackRecordRow>,
)

data class M4GoalProgress(
    val targetMonthlyAverage: Money,    // 50 000, paper-единицы (Q-0008)
    val horizonMonths: Int,             // 12
    val observedMonths: Int,            // полные UTC-календарные месяцы
    val averageMonthlyPnl: Money?,      // null без полных месяцев
    val horizonReached: Boolean,        // observedMonths >= 12
    val note: String,
)

enum class M1Status { NOT_EVALUATED, GRANTED, REFUSED }

data class AccountM1Evidence(
    val accountId: AccountId,
    val status: M1Status,
    val refusalCodes: List<String>,
    val certificateAdmission: CertificateAdmission?, // null — не проверялось
)

data class M1CriteriaView(
    val accountId: AccountId,
    val clvPrimary: String,             // "CLV > 0 out-of-sample (95%, Shin и proportional, знак совпадает)"
    val roiConfirming: String,          // "ROI >= 0.02 net"
    val roiNetThreshold: BigDecimal,    // 0.02 (= GateM1.MIN_ROI_NET, тест сверяет)
    val status: M1Status,
    val refusalCodes: List<String>,
    val certificateAdmission: CertificateAdmission?,
)

data class AccountReport(
    val schemaVersion: String = "account-report-v1",
    val reportId: String,
    val generatedAt: Instant,
    val accountId: AccountId,
    val period: ReportPeriod,
    val metrics: AccountMetrics,
    val trackRecord: TrackRecordReport,
    val m4: M4GoalProgress,
    val m1: M1CriteriaView,
    val opening: AccountOpeningReportRow?,
    val humanTouchesInWorkCycle: Int,
    val notice: String,                 // "окно наблюдения; paper-единицы (Q-0008)"
)
```

`SourceId` добавляется в `shared/Model.kt` (идентификатор автора рекомендации;
связь с `Signal` — при `CAP-INTAKE`). `SourceTrackRecordRow.total` дублирует сумму
`counts.total` для удобства чтения контракта; инвариантен к ней.

Агрегация (чистые функции в `report/domain`):
- `sources`: группировка всех записей окна по `sourceId`; `counts` по `outcome`
  всех записей, включая `REFUSED`-композицию (отказ не портит источник).
- `strategies`: группировка по `strategyVersion`; `recommendations` = все записи
  версии, `composed` = `COMPOSED`, `refused` = `REFUSED`; `counts` — исходы только
  `COMPOSED`; `turnover`/`realizedPnl` — сумма только `COMPOSED`; `roi` = pnl /
  turnover (6 знаков `HALF_UP`) или `null`.
- сортировка: `sources` по `sourceId.value`, `strategies` по `strategyVersion`.

### 2. Метрики из Ledger одного счёта

`BuildAccountReport` получает `LedgerPort`, `ControlStore`, `TrackRecordStore`,
`ClockPort` и необязательный `AutoResolutionSource`:
```kotlin
fun interface AutoResolutionSource {
    fun share(accountId: AccountId, period: ReportPeriod): BigDecimal?
}
```
Без источника (production MVP-0) доля = `null`; если источник вернул значение, оно
валидируется в `[0,1]`.

Проекции свёртки (`bankroll`, `drawdown`) доступны через публичный
`ledger.LedgerProjections` (делегирует `LedgerFold`), чтобы `report` не зависел от
внутреннего пакета `ledger.domain` по границам Spring Modulith.

Расчёт по событиям `ledger.events(accountId)` (порядок `commit_seq`, только этот
счёт; период — по `occurredAt`, окно `[from, to)`):
- **Снимки банкролла**: `openingBankroll` = fold событий с `occurredAt < from`;
  `closingBankroll` = fold событий с `occurredAt < to` (полуоткрытое окно).
  `LedgerFold.fold` уже учитывает семантику `ADR-0025`.
- **P&L**: `Σ PositionSettled.profit` (события окна) − `Σ Fee.amount` (окно).
  `PositionVoided`/`Withdrawal` в P&L не входят.
- **Оборот**: set ордеров, у которых в окне есть `PositionSettled`/`PositionVoided`;
  для каждого ордера ставка = сумма `filled` его fill-событий до `to`
  (`OrderPartiallyFilled`/`OrderFilled`), для `PositionVoided` — `returned`.
  `roi = realizedPnl / turnover` (`BigDecimal`, 6 знаков `HALF_UP`), `null` если
  оборот ноль.
- **Просадка**: точки — снимок на `from` и после каждого события окна; для каждой
  точки `LedgerFold` по событиям до неё (пик банкролла по истории счёта);
  `maxDrawdown` = максимум `portfolio().drawdown` (доля, 8 знаков). Нет пика — `0`.
- **Fill rate**: `OrderPlaced` окна → `ordersPlaced`, `placedVolume =
  Σ leg.stake`; `filledVolume` = сумма `filled` по fill-событиям этих `orderId`
  в окне (до `to`); `fillRate = filledVolume / placedVolume` (6 знаков), `null`
  при `placedVolume == 0`. Fill-события ордеров, выставленных до окна, в метрику
  окна не входят.
- **M4**: `genesisAt` = `occurredAt` единственного `EnvelopeOpened` счёта. Полные
  UTC-календарные месяцы `[monthStart, nextMonthStart)`, целиком лежащие в
  `[genesisAt, period.to)`; `observedMonths` = их число; для каждого месяца
  `realizedPnl` считается по тем же правилам P&L в его границах; `averageMonthlyPnl`
  = сумма / `observedMonths` (6 знаков) или `null`; `horizonReached = observedMonths
  >= 12`. Цель 50 000 и горизонт 12 — константы из `00-vision.md`/`ADR-0020`
  (`M4_TARGET_MONTHLY_AVERAGE`, `M4_HORIZON_MONTHS`); `note` прямо говорит, что это
  наблюдение, не квота, и paper-единицы до `Q-0008`.
- **M1**: критерии-константы `ROI_NET_THRESHOLD = BigDecimal("0.02")` (тест сверяет
  с `GateM1.MIN_ROI_NET`), строки критериев из `ADR-0010`. Если `m1Evidence == null`
  → `NOT_EVALUATED`, пустые `refusalCodes`, `certificateAdmission = null`. Если
  `m1Evidence.accountId != accountId` → `IllegalArgumentException` (чужое
  свидетельство не принимается). Иначе поля переносятся как есть; отчёт не меняет
  `status` по сертификату — допуск остаётся за `CertificateAdmission`.
- **Касания**: `humanTouchesInWorkCycle = 0`; рабочей операции касания нет
  (`ADR-0002`), открытие не меняет счётчик (`REQ-REPORT-004`).
- **opening**: `controlStore.opening(accountId)` → `AccountOpeningReportRow`
  (как сейчас).

`BuildAccountReport.build(accountId, period, m1Evidence = null)` возвращает
`AccountReport`; `reportId = Ids.newId().toString()`, `generatedAt = clock.now()`.
Никаких `append` в ledger/control/config во время сборки.

### 3. Track record: порт, JDBC, миграция

```kotlin
interface TrackRecordStore {
    fun append(record: TrackRecordRecord)
    fun records(accountId: AccountId, from: Instant, to: Instant): List<TrackRecordRecord>
}
```
`records` фильтрует по `accountId` и `[from, to)` (по `recordedAt`), сортирует по
`recordedAt, recordId`; методов update/delete нет. In-memory реализация — в тестах;
JDBC-адаптер `report/adapter/outbound/jdbc/JdbcTrackRecordStore.kt` поверх таблицы
`track_record_entry` (миграция `src/main/resources/db/changelog/report/2026-12-26-track-record.sql`,
подключается в `db.changelog-master.yaml`):
```sql
CREATE TABLE track_record_entry (
    id                UUID          PRIMARY KEY,
    account_id        UUID          NOT NULL REFERENCES account (id),
    source_id         TEXT          NOT NULL CHECK (length(btrim(source_id)) > 0),
    strategy_version  TEXT          NOT NULL CHECK (length(btrim(strategy_version)) > 0),
    recommendation_id TEXT          NOT NULL CHECK (length(btrim(recommendation_id)) > 0),
    bundle_id         TEXT          NULL,
    order_id          UUID          NULL,
    recorded_at       TIMESTAMPTZ   NOT NULL,
    outcome           TEXT          NOT NULL CHECK (outcome IN ('WON','LOST','NOT_ACTIONABLE','UNRESOLVED')),
    strategy_decision TEXT          NOT NULL CHECK (strategy_decision IN ('COMPOSED','REFUSED','NOT_APPLICABLE')),
    turnover          NUMERIC(24,8) NOT NULL DEFAULT 0 CHECK (turnover >= 0),
    realized_pnl      NUMERIC(24,8) NOT NULL DEFAULT 0
);
CREATE INDEX ix_track_record_entry_account_recorded
    ON track_record_entry (account_id, recorded_at, id);
```
`recordId` — uuidv7 приложения (`Ids.newId()`), вставляется в `id`. `strategyVersion`
не FK: версия — неизменяемая строка из `account_config_version`, история не
переписывается. Записи пишет будущий `CAP-INTAKE`/стратегия; в MVP-0 таблица может
быть пустой, тесты наполняют её напрямую через порт.

### 4. Справочная сводка

```kotlin
data class AccountSummaryRow(
    val accountId: AccountId,
    val realizedPnl: Money,
    val closingBankroll: Money,
    val m4AverageMonthlyPnl: Money?,
    val m4HorizonReached: Boolean,
    val m1Status: M1Status,
)

data class AccountReportsSummary(
    val schemaVersion: String = "account-report-summary-v1",
    val generatedAt: Instant,
    val period: ReportPeriod,
    val accounts: List<AccountSummaryRow>,
    val totalRealizedPnl: Money,
    val referenceOnly: Boolean = true,
    val admissionBasis: Boolean = false,
    val notice: String,
)
```
`BuildAccountReportSummary.build(reports, generatedAt)` требует, чтобы все отчёты
имели одно окно (`ReportPeriod`) и разные `accountId` (иначе `IllegalArgumentException`),
сортирует строки по `accountId.value`, `totalRealizedPnl` — сумма `realizedPnl`.
`referenceOnly = true`, `admissionBasis = false` — жёсткие константы контракта;
сводка не меняет отчёты и не читает ledger/config счетов.

### 5. JSON-контракт

`report/adapter/outbound/json/AccountReportJson.kt`:
- `encode(report): String`, `decode(json): AccountReport`,
  `encodeSummary(summary): String`, `decodeSummary(json): AccountReportsSummary`;
- `design/account-report.schema.json` (контракт `account-report-v1`) и
  `design/account-report-summary.schema.json` (контракт `account-report-summary-v1`);
- стиль как `ValidationReportJson`: собственный минимальный JSON-tree/рендер,
  `BigDecimal` — plain-строка, `null` явный, канонический порядок массивов,
  `schema_version` const, `additionalProperties: false`, `required` перечисляет все
  поля; `certificate_admission` — `ADMITTED`/`CERTIFICATE_MISSING`/
  `CERTIFICATE_STALE`/`null`; `status` — `NOT_EVALUATED`/`GRANTED`/`REFUSED`;
  деньги/доли — `DecimalString` (`^-?[0-9]+(\.[0-9]+)?$`).
- Тесты соответствия схеме — по образцу `ValidationReportJsonTest` (сверка ключей
  с `$defs`/`properties`/`required` схемы из `openspec/changes/add-report/design/`
  или архивного пути после архивации; путь в тесте фиксируется при архивации).

### 6. Сборка и конфигурация Spring

`ReportConfiguration` дополняется бинами `BuildAccountReport` (LedgerPort,
ControlStore, TrackRecordStore, ClockPort) и `BuildAccountReportSummary`; JDBC-адаптер
`JdbcTrackRecordStore` — `@Component`. `BuildAccountReport` не зависит от
`validate`; `AccountM1Evidence` передаётся вызывающим (в тестах/следующем срезе —
из `GateM1.decide` и `AccountAdmissionService.check` для того же счёта).

## Risks / Trade-offs

- Реализованный P&L не видит открытые позиции → их стоимость видна в
  `closing_bankroll`; иначе отчёт смешал бы движение денег и нереализованное.
- Fill rate объёмный: одно частичное исполнение большого ордера весит больше
  множества мелких; `placed_volume`/`filled_volume`/`orders_placed` раскрыты в
  контракте для интерпретации.
- Track record пуст в MVP-0 без intake; контракт и агрегация тестируются на
  синтетических записях, источник записей — будущий `CAP-INTAKE`/стратегия.
- `Q-0007`/`Q-0008` открыты: значения `null`/paper-единицы, контракт не ломается
  при их закрытии; Gate M1 не меняется.
- `AccountReport` расширяется — существующие потребители (тест `AccountReportTest`,
  `BuildAccountReport`) адаптируются в change, не в этом планировочном срезе.

## Migration Plan

1. `ADR-0028`, дельта `report`, `design.md`, `design/account-report.schema.json`,
   `design/account-report-summary.schema.json` (сессия 29 — Gate 1);
   `openspec validate add-report --strict`.
2. `shared/Model.kt`: `SourceId`; `report` типы отчёта/метрик/track record/M4/M1.
3. `TrackRecordStore` + `JdbcTrackRecordStore` + миграция `report/2026-12-26-track-record.sql`
   (чистый Postgres через Testcontainers); in-memory store в тестах.
4. `BuildAccountReport`: метрики по событиям счёта, M4 по полным месяцам, M1 из
   `AccountM1Evidence`, сохранение строки открытия/касаний; юнит-тесты на сценарии
   `REQ-REPORT-001…004` (включая изоляцию счетов и отсутствие побочных эффектов).
5. `BuildAccountReportSummary`; `AccountReportJson` + round-trip/схема;
   `ReportConfiguration`.
6. `mvn verify` (unit + Testcontainers IT), `openspec validate --specs --strict`,
   синхронизация основной спеки `report`, обновление `STATE.md`, архивация change,
   сессия, коммит — отдельными сессиями/задачами по `tasks.md`.

Откат: миграция аддитивна (новая таблица); новый код `report` изолирован в
модуле; ledger/control/risk/validate не меняются.

## Open Questions

- `Q-0007` — доля авто-разрешения/TTL (`CAP-INTAKE`): `null` без intake, порог не
  задаётся.
- `Q-0008` — валюта учёта: paper-единицы до решения.
- `Q-0005` — план M4/ROI: числа не выдумываются; цель 50 000 — из `00-vision.md`.

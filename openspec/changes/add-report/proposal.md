# add-report

## Why
Спека `report` (`REQ-REPORT-001…003`) остаётся `L2`: требования называют состав
отчёта, track record и целей на счёт, но не фиксируют контракт метрик, форму
track record `Source`/`Strategy`, машиночитаемый отчёт и правила изоляции счетов.
`REQ-REPORT-004` уже реализован (строка открытия отдельно от касаний), но денежные
метрики, атрибуция и цели M4/M1 на счёт не реализованы. Без этого нельзя закрыть
Gate 1 `CAP-REPORT` и наблюдать счета по `J-08` без смешения счетов.

## What Changes
- `AccountReport` — per-account отчёт за окно `[from, to)`: абсолютный реализованный
  P&L, оборот и ROI на оборот, максимальная просадка, fill rate, доля
  авто-разрешения (`null` без `CAP-INTAKE`), счётчик касаний рабочего цикла; отчёт
  читает только Ledger, ордера и конфигурацию своего счёта и не меняет состояние
  (окно наблюдения, `ADR-0005`).
- Track record `Source` и `Strategy` в разрезе счёта: `SourceId`, append-only записи
  атрибуции с версией стратегии счёта, раздельные сводки источника и стратегии;
  отказ композиции не портит статистику источника, смена версии не переписывает
  прошлую историю, счета не смешиваются.
- Цель M4 (50 000 paper-единиц/мес в среднем на горизонте 12+ полных месяцев) и
  критерии M1 по собственной истории каждого счёта; справочная сводка по счетам
  помечена как не являющаяся целью счёта или основанием допуска.
- Строка открытия (`REQ-REPORT-004`) сохраняется отдельно от счётчика касаний.
- Машиночитаемый контракт `account-report-v1` и справочной сводки (JSON Schema),
  детерминированная сериализация; append-only хранилище track record.

## Capabilities
### New Capabilities
- нет.

### Modified Capabilities
- `report`: `REQ-REPORT-001`, `REQ-REPORT-002`, `REQ-REPORT-003` — контракт метрик,
  track record `Source`/`Strategy` и целей M4/M1 на счёт; `REQ-REPORT-004`
  сохраняется без изменения поведения.

## Impact
- Спецификации: дельта `report` в этом change.
- Документы: `ADR-0028`, `docs/02-glossary.md` (`SourceId`, `TrackRecord`,
  категории), `docs/03-domain-model.md`, `docs/04-capability-map.md`,
  `docs/05-nfr.md` (метрика отчёта), `docs/STATE.md`, сессия 29.
- Код: `report` (`AccountReport`/метрики/track record/M4/M1, `BuildAccountReport`,
  `BuildAccountReportSummary`, `AccountReportJson`, `TrackRecordStore` + JDBC,
  миграция `report/2026-12-26-track-record.sql`), `shared` (`SourceId`).
- Вне среза: `CAP-INTAKE`/`CAP-CATALOG` (MVP-2) — доля авто-разрешения `null`
  без intake, условия/порог `Q-0007`; валюта `Q-0008` — paper-единицы;
  `CAP-EXEC` live (`ADR-0013`); Gate M1 не меняется.
